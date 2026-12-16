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

package org.veylorah.wallet.rpc;

import org.veylorah.wallet.core.AppDirs;
import org.veylorah.wallet.core.Settings;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Runs one veylorah-wallet-rpc process for this app: bound to 127.0.0.1 on a free port, with a random login that is
 * handed over in a file only this user can read, never on the command line.
 */
public final class WalletRpcProcess implements AutoCloseable {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Process process;
    private final WalletRpcClient client;
    private final Path pidFile;

    private WalletRpcProcess(Process process, WalletRpcClient client, Path pidFile) {
        this.process = process;
        this.client = client;
        this.pidFile = pidFile;
    }

    public WalletRpcClient client() {
        return client;
    }

    public boolean isAlive() {
        return process.isAlive();
    }

    public static WalletRpcProcess start(Settings settings) throws IOException {
        Path program = WalletBinary.locate();
        program.toFile().setExecutable(true);
        Path networkDir = AppDirs.createPrivateDir(AppDirs.networkDir(settings.network()));
        Path walletDir = AppDirs.createPrivateDir(AppDirs.walletDir(settings.network()));
        Path pidFile = networkDir.resolve("wallet-service.pid");
        stopLeftover(pidFile);

        int port = freePort();
        String user = "vey";
        String password = randomToken();
        Path loginFile = networkDir.resolve("wallet-service.login");
        Files.deleteIfExists(loginFile);
        try {
            Files.createFile(loginFile, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        } catch (UnsupportedOperationException e) {
            Files.createFile(loginFile);
        }
        Files.write(loginFile, (user + ":" + password).getBytes(StandardCharsets.UTF_8));

        List<String> cmd = new ArrayList<>(List.of(
                program.toAbsolutePath().toString(),
                "--rpc-bind-ip", "127.0.0.1",
                "--rpc-bind-port", Integer.toString(port),
                "--rpc-login-file", loginFile.toAbsolutePath().toString(),
                "--wallet-dir", walletDir.toAbsolutePath().toString(),
                "--shared-ringdb-dir", networkDir.resolve("ringdb").toAbsolutePath().toString(),
                "--log-file", networkDir.resolve("wallet-service.log").toAbsolutePath().toString(),
                "--log-level", "0",
                "--max-log-file-size", "2000000",
                "--max-log-files", "2",
                "--non-interactive",
                "--daemon-address", settings.nodeAddress()));
        if (settings.network().rpcFlag != null) cmd.add(settings.network().rpcFlag);
        cmd.add(settings.nodeIsLocal() ? "--trusted-daemon" : "--untrusted-daemon");
        String proxy = settings.proxyAddress();
        if (proxy != null) {
            cmd.add("--proxy");
            cmd.add(proxy);
        }

        ProcessBuilder builder = new ProcessBuilder(cmd);
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process = builder.start();
        Files.write(pidFile, Long.toString(process.pid()).getBytes(StandardCharsets.UTF_8));
        WalletRpcClient client = new WalletRpcClient(port, user, password);
        WalletRpcProcess running = new WalletRpcProcess(process, client, pidFile);
        try {
            running.waitUntilReady();
        } catch (IOException e) {
            running.close();
            throw e;
        } finally {
            Files.deleteIfExists(loginFile);
        }
        return running;
    }

    private void waitUntilReady() throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (System.nanoTime() < deadline) {
            if (!process.isAlive()) {
                throw new IOException("The wallet service stopped while starting (exit code " + process.exitValue()
                        + "). See wallet-service.log in the data folder.");
            }
            try {
                client.call("get_version", java.util.Map.of(), Duration.ofSeconds(3));
                return;
            } catch (RpcException e) {
                sleep(250);
            }
        }
        throw new IOException("The wallet service did not start within a minute.");
    }

    /** Asks the service to save and stop, then makes sure the process is gone. */
    @Override
    public void close() {
        if (process.isAlive()) {
            try {
                client.call("stop_wallet", java.util.Map.of(), Duration.ofSeconds(60));
            } catch (RpcException ignored) {
                // stopped below
            }
            try {
                if (!process.waitFor(15, TimeUnit.SECONDS)) {
                    process.destroy();
                    if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
        try {
            Files.deleteIfExists(pidFile);
        } catch (IOException ignored) {
            // nothing to do
        }
    }

    /** Stops a wallet service left over from a run of this app that did not end cleanly. */
    private static void stopLeftover(Path pidFile) {
        if (!Files.isRegularFile(pidFile)) return;
        try {
            long pid = Long.parseLong(new String(Files.readAllBytes(pidFile), StandardCharsets.UTF_8).trim());
            Optional<ProcessHandle> handle = ProcessHandle.of(pid);
            if (handle.isPresent() && handle.get().isAlive()) {
                String command = handle.get().info().commandLine().orElse(handle.get().info().command().orElse(""));
                if (command.contains(WalletBinary.PROGRAM)) {
                    handle.get().destroy();
                    handle.get().onExit().get(10, TimeUnit.SECONDS);
                }
            }
            Files.deleteIfExists(pidFile);
        } catch (Exception ignored) {
            // an unreadable pid file is not a reason to refuse to start
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static String randomToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
