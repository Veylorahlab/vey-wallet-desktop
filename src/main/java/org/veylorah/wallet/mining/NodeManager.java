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
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.rpc.WalletBinary;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Starts, watches and stops the node (veylorahd) that belongs to this app. If a node already answers on the port the
 * app adopts it and leaves it running when the app ends. Blocks the node's own miner finds are counted from its output.
 */
public class NodeManager implements AutoCloseable {

    /** Everything that varies between the real app and the tests. */
    public record Config(Network network, int rpcPort, int p2pPort, Path dataDir, List<String> extraArgs) {
        public static Config forApp(Network network, int rpcPort) {
            return new Config(network, rpcPort, 0, AppDirs.networkDir(network).resolve("node"), List.of());
        }
    }

    private final Config config;
    private final NodeRpc rpc;
    private final ProcessLog log = new ProcessLog(600);
    private final AtomicInteger blocksFound = new AtomicInteger();
    private Process process;
    private boolean owned;

    public NodeManager(Config config) {
        this.config = config;
        this.rpc = new NodeRpc(config.rpcPort());
        log.addListener(line -> {
            if (line.contains("Found block")) blocksFound.incrementAndGet();
        });
    }

    public NodeRpc rpc() {
        return rpc;
    }

    public ProcessLog log() {
        return log;
    }

    /** Blocks the node's miner has found since this app started it. */
    public int blocksFound() {
        return blocksFound.get();
    }

    public synchronized boolean isOwned() {
        return owned && process != null && process.isAlive();
    }

    /** True when this app started the node and its process has ended. */
    public synchronized boolean hasExited() {
        return owned && process != null && !process.isAlive();
    }

    public boolean isReachable() {
        try {
            rpc.info();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Starts the node unless one already answers on the port, and waits until it answers. */
    public synchronized NodeRpc ensureRunning() throws IOException {
        if (process != null && process.isAlive() && isReachable()) return rpc;
        if (process == null || !process.isAlive()) {
            if (isReachable()) {
                log.note("A node is already running on this computer (port " + config.rpcPort() + "); using it.");
                return rpc;
            }
            start();
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
        while (System.nanoTime() < deadline) {
            if (!process.isAlive()) {
                throw new IOException("The node stopped while starting (exit code " + process.exitValue() + "). See the log in the Mining screen.");
            }
            if (isReachable()) return rpc;
            sleep(400);
        }
        throw new IOException("The node did not answer within two minutes.");
    }

    private void start() throws IOException {
        Path program = WalletBinary.locateNode();
        program.toFile().setExecutable(true);
        Path dir = AppDirs.createPrivateDir(config.dataDir());
        Path pidFile = dir.resolve("node.pid");
        stopLeftover(pidFile);
        List<String> cmd = new ArrayList<>(List.of(program.toAbsolutePath().toString()));
        if (config.network().rpcFlag != null) cmd.add(config.network().rpcFlag);
        cmd.addAll(List.of("--data-dir", dir.toAbsolutePath().toString(),
                "--rpc-bind-ip", "127.0.0.1", "--rpc-bind-port", Integer.toString(config.rpcPort()),
                "--no-zmq", "--non-interactive", "--no-igd",
                "--log-file", dir.resolve("node.log").toAbsolutePath().toString(),
                "--max-log-file-size", "5000000", "--max-log-files", "2", "--log-level", "0"));
        if (config.p2pPort() > 0) cmd.addAll(List.of("--p2p-bind-ip", "127.0.0.1", "--p2p-bind-port", Integer.toString(config.p2pPort())));
        cmd.addAll(config.extraArgs());
        log.note("Starting the node: " + program.getFileName());
        ProcessBuilder builder = new ProcessBuilder(cmd).redirectErrorStream(true);
        process = builder.start();
        owned = true;
        Files.write(pidFile, Long.toString(process.pid()).getBytes(StandardCharsets.UTF_8));
        log.pump(process.getInputStream(), "node-output");
    }

    /** Ends a node left over from an app run that did not end cleanly. */
    private static void stopLeftover(Path pidFile) {
        if (!Files.isRegularFile(pidFile)) return;
        try {
            long pid = Long.parseLong(new String(Files.readAllBytes(pidFile), StandardCharsets.UTF_8).trim());
            Optional<ProcessHandle> handle = ProcessHandle.of(pid);
            if (handle.isPresent() && handle.get().isAlive()) {
                String command = handle.get().info().command().orElse("") + handle.get().info().commandLine().orElse("");
                if (command.contains(WalletBinary.NODE_PROGRAM) || command.contains("ld-linux")) {
                    handle.get().destroy();
                    handle.get().onExit().get(30, TimeUnit.SECONDS);
                }
            }
            Files.deleteIfExists(pidFile);
        } catch (Exception ignored) {
            // an unreadable pid file is no reason to refuse to start
        }
    }

    /** Stops the node if this app started it. The node saves its database on the way out. */
    public synchronized void stop() {
        if (process == null || !owned) return;
        if (process.isAlive()) {
            try {
                rpc.stopDaemon();
            } catch (IOException ignored) {
                process.destroy();
            }
            try {
                if (!process.waitFor(60, TimeUnit.SECONDS)) {
                    process.destroy();
                    if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
        try {
            Files.deleteIfExists(config.dataDir().resolve("node.pid"));
        } catch (IOException ignored) {
            // nothing to do
        }
        process = null;
        owned = false;
    }

    @Override
    public void close() {
        stop();
    }

    /** True when something accepts connections at host:port within the time. */
    public static boolean canConnect(String host, int port, int timeoutSeconds) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutSeconds * 1000);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
