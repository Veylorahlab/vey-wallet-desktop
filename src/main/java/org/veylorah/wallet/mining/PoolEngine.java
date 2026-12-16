/*
 * This file is part of VEY Wallet.
 *
 * Copyright (C) 2026 The Veylorah Project
 *
 * VEY Wallet is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at
 * your option) any later version.
 *
 * VEY Wallet is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with VEY Wallet. If not, see <http://www.gnu.org/licenses/>.
 */

package org.veylorah.wallet.mining;

import org.veylorah.wallet.core.AppDirs;
import org.veylorah.wallet.core.Json;
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.rpc.WalletBinary;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Pool mining with XMRig, started as a separate program (it keeps its own licence, GPL-3.0). The app writes its
 * configuration, listens to its local HTTP interface (127.0.0.1 only, with a random access token) and shows what it
 * reports. The wallet address is the pool login and the worker name is the computer's name.
 */
public final class PoolEngine implements MinerEngine {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Network network;
    private final UnaryOperator<Map<String, Object>> configHook;
    private final ProcessLog log = new ProcessLog(600);
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofSeconds(3)).build();
    private Process process;
    private int port;
    private String token;
    private Path configFile;

    public PoolEngine(Network network) {
        this(network, c -> c);
    }

    /** {@code configHook} can change the generated XMRig configuration (tests use a small RandomX memory mode). */
    public PoolEngine(Network network, UnaryOperator<Map<String, Object>> configHook) {
        this.network = network;
        this.configHook = configHook;
    }

    @Override
    public String describe(MiningRequest request) {
        return "pool " + request.poolLabel() + ", algorithm " + request.algo();
    }

    /** The XMRig configuration for a request. Public so that it can be tested without running XMRig. */
    public static Map<String, Object> configFor(MiningRequest request, int httpPort, String token) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("autosave", false);
        config.put("background", false);
        config.put("colors", false);
        config.put("donate-level", 0);
        config.put("print-time", 30);
        config.put("health-print-time", 0);
        Map<String, Object> http = new LinkedHashMap<>();
        http.put("enabled", true);
        http.put("host", "127.0.0.1");
        http.put("port", httpPort);
        http.put("access-token", token);
        http.put("restricted", true);
        config.put("http", http);
        Map<String, Object> cpu = new LinkedHashMap<>();
        cpu.put("enabled", true);
        cpu.put("huge-pages", true);
        // 1 = low scheduling priority, so the rest of the computer stays responsive
        cpu.put("priority", 1);
        List<Object> threads = new ArrayList<>();
        for (int i = 0; i < request.threads(); i++) threads.add(-1);
        cpu.put("rx", threads);
        config.put("cpu", cpu);
        // no model-specific register tweaks: they need a driver on Windows, which security software flags
        Map<String, Object> randomx = new LinkedHashMap<>();
        randomx.put("mode", "auto");
        randomx.put("1gb-pages", false);
        randomx.put("rdmsr", false);
        randomx.put("wrmsr", false);
        config.put("randomx", randomx);
        config.put("opencl", false);
        config.put("cuda", false);
        Map<String, Object> pool = new LinkedHashMap<>();
        pool.put("algo", request.algo());
        pool.put("url", request.poolLabel());
        pool.put("user", request.address());
        pool.put("pass", request.workerName());
        pool.put("rig-id", request.workerName());
        pool.put("tls", request.poolTls());
        pool.put("keepalive", true);
        pool.put("enabled", true);
        config.put("pools", List.of(pool));
        return config;
    }

    @Override
    public void start(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) throws IOException {
        Path program = WalletBinary.locateMiner();
        program.toFile().setExecutable(true);
        Path dir = AppDirs.createPrivateDir(AppDirs.networkDir(network).resolve("miner"));
        port = freePort();
        token = randomToken();
        configFile = dir.resolve("config.json");
        Files.deleteIfExists(configFile);
        try {
            Files.createFile(configFile, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException e) {
            Files.createFile(configFile);
        }
        Files.write(configFile, Json.write(configHook.apply(configFor(request, port, token))).getBytes(StandardCharsets.UTF_8));
        progress.accept(new EngineStats(true, false, 0, 0, 0, 0, 0, 0, 1, "Starting the miner…"));
        ProcessBuilder builder = new ProcessBuilder(program.toAbsolutePath().toString(), "--config", configFile.toAbsolutePath().toString())
                .directory(dir.toFile()).redirectErrorStream(true);
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new IOException("The miner (XMRig) could not be started: " + e.getMessage()
                    + ". Security software often blocks miners: see docs/mining.md for how to allow it.", e);
        }
        log.pump(process.getInputStream(), "miner-output");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!cancelled.getAsBoolean()) {
            if (!process.isAlive()) {
                throw new IOException("The miner stopped right after starting (exit code " + process.exitValue()
                        + "). If your security software removed or blocked XMRig, allow it and try again (see docs/mining.md).");
            }
            try {
                summary();
                return;
            } catch (IOException e) {
                if (System.nanoTime() > deadline) throw new IOException("The miner did not answer within a minute.", e);
                sleep(300);
            }
        }
    }

    private Map<String, Object> summary() throws IOException {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/2/summary"))
                    .timeout(Duration.ofSeconds(5)).header("Authorization", "Bearer " + token).GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
            return Json.parseObject(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } catch (IllegalArgumentException e) {
            throw new IOException("Unreadable answer", e);
        }
    }

    /** Reads the numbers out of XMRig's {@code /2/summary} answer. Public for tests. */
    public static EngineStats parseSummary(Map<String, Object> summary) {
        List<Object> total = Json.list(Json.object(summary.get("hashrate")).get("total"));
        double rate = 0;
        for (Object o : total) {
            if (o instanceof Number) {
                rate = ((Number) o).doubleValue();
                break;
            }
        }
        Map<String, Object> results = Json.object(summary.get("results"));
        long good = Json.longValue(results, "shares_good");
        long all = Json.longValue(results, "shares_total");
        Map<String, Object> connection = Json.object(summary.get("connection"));
        boolean connected = Json.longValue(connection, "uptime") > 0;
        String pool = Json.string(connection, "pool");
        String text;
        if (connected) text = rate > 0 ? "Mining on " + pool : "Connected to " + pool + ", warming up";
        else text = Json.longValue(connection, "failures") > 0 ? "Cannot reach the pool " + pool + ", trying again…" : "Connecting to the pool…";
        return new EngineStats(true, connected, rate, good, Math.max(0, all - good), 0, Json.longValue(results, "diff_current"), 0, 1, text);
    }

    @Override
    public EngineStats poll() {
        if (process == null || !process.isAlive()) {
            return EngineStats.dead("The miner stopped" + (process != null ? " (exit code " + process.exitValue() + ")" : "")
                    + ". If your security software removed or blocked XMRig, allow it and try again (see docs/mining.md).");
        }
        try {
            return parseSummary(summary());
        } catch (IOException e) {
            return new EngineStats(true, false, 0, 0, 0, 0, 0, 0, 1, "The miner is not answering…");
        }
    }

    @Override
    public void stop() {
        Process p = process;
        process = null;
        if (p != null && p.isAlive()) {
            p.destroy();
            try {
                if (!p.waitFor(10, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    p.waitFor(5, TimeUnit.SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                p.destroyForcibly();
            }
        }
        try {
            if (configFile != null) Files.deleteIfExists(configFile);
        } catch (IOException ignored) {
            // nothing to do
        }
    }

    @Override
    public ProcessLog log() {
        return log;
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static String randomToken() {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
