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

package org.veylorah.wallet;

import org.veylorah.wallet.core.AppDirs;
import org.veylorah.wallet.core.Defaults;
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.core.WalletService;
import org.veylorah.wallet.mining.MiningController;
import org.veylorah.wallet.mining.MiningSnapshot;
import org.veylorah.wallet.mining.MiningState;
import org.veylorah.wallet.mining.NodeManager;
import org.veylorah.wallet.mining.PoolEngine;
import org.veylorah.wallet.mining.SoloEngine;
import org.veylorah.wallet.mining.SystemConditions;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.veylorah.wallet.Checks.equal;
import static org.veylorah.wallet.Checks.isTrue;
import static org.veylorah.wallet.Checks.test;

/**
 * Mining end to end.
 * Solo (needs VEY_BIN_DIR with veylorahd and veylorah-wallet-rpc): the app's own node on a private testnet with fixed
 * difficulty 1, the controller starts the node's miner for a new wallet's address, a hash rate and found blocks appear,
 * the thread count is changed while mining, and the blocks are credited to the wallet.
 * Pool (needs VEY_XMRIG, the path of an XMRig program): the real XMRig mines against a local stand-in pool.
 */
public final class MiningE2ETest {

    public static void main(String[] args) {
        Checks.main(MiningE2ETest::runAll);
    }

    private static boolean waitFor(Supplier<Boolean> condition, long seconds) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < end) {
            if (condition.get()) return true;
            Thread.sleep(250);
        }
        return condition.get();
    }

    private static boolean dumped;

    private static int nodeThreads(NodeManager node) {
        try {
            return node.rpc().miningStatus().threads();
        } catch (IOException e) {
            if (!dumped) {
                dumped = true;
                System.out.println("        (mining_status failed: " + e + ") node log:");
                List<String> lines = node.log().snapshot();
                for (String l : lines.subList(Math.max(0, lines.size() - 25), lines.size())) System.out.println("          | " + l);
            }
            return -1;
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static void runAll() throws Exception {
        String binDir = System.getenv("VEY_BIN_DIR");
        String xmrig = System.getenv("VEY_XMRIG");
        if ((binDir == null || binDir.isBlank()) && (xmrig == null || xmrig.isBlank())) {
            System.out.println("Neither VEY_BIN_DIR nor VEY_XMRIG is set: mining end-to-end test skipped.");
            return;
        }
        Path work = Files.createTempDirectory("vey-mining-e2e");
        System.setProperty("vey.dataDir", work.resolve("data").toString());
        try {
            if (binDir != null && !binDir.isBlank()) solo(Paths.get(binDir), work);
            if (xmrig != null && !xmrig.isBlank()) pool(Paths.get(xmrig), work);
        } finally {
            try (Stream<Path> files = Files.walk(work)) {
                files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static void solo(Path binDir, Path work) throws Exception {
        String exe = AppDirs.isWindows() ? ".exe" : "";
        System.setProperty("vey.node", binDir.resolve("veylorahd" + exe).toString());
        System.setProperty("vey.walletRpc", binDir.resolve("veylorah-wallet-rpc" + exe).toString());
        int rpcPort = freePort();
        System.setProperty("vey.localNodePort", Integer.toString(rpcPort));
        System.out.println("Solo mining test: node RPC port " + rpcPort + ", work folder " + work);
        // a private chain: no peers, no checkpoints, every hash is a valid block
        NodeManager.Config config = new NodeManager.Config(Network.TESTNET, rpcPort, freePort(), work.resolve("node"),
                List.of("--offline", "--disable-dns-checkpoints", "--fixed-difficulty", "1"));
        try (NodeManager node = new NodeManager(config)) {
            Settings settings = Settings.load(Network.TESTNET);
            settings.miningMode = Settings.MiningMode.SOLO;
            settings.miningThreads = 1;
            WalletService wallet = new WalletService(settings, node);
            String[] address = new String[1];
            MiningSnapshot[] best = new MiningSnapshot[1];
            try (MiningController mining = new MiningController(settings, mode -> new SoloEngine(node, () -> true, false),
                    () -> address[0], MiningController.workerName(), Defaults.POOL_ALGO, SystemConditions.system(), () -> { },
                    500, 500, 15_000)) {
                mining.addListener(s -> {
                    if (s.hashrate() > 0 || best[0] == null) best[0] = s;
                });
                test("own node starts under the app's control (the wallet needs it)", () -> {
                    wallet.create("miner", "test-password-mining");
                    address[0] = wallet.addresses().get(0).address();
                    isTrue(node.isOwned(), "the app started the node");
                    isTrue(node.isReachable(), "the node answers");
                    long before = node.rpc().info().height();
                    equal(1L, before);
                });

                test("one click: the node's miner starts and a hash rate appears", () -> {
                    mining.start();
                    isTrue(waitFor(() -> mining.state() == MiningState.RUNNING, 180), "running, state " + mining.state() + " " + mining.snapshot().message());
                    isTrue(node.rpc().miningStatus().active(), "the node reports its miner active");
                    equal(address[0], node.rpc().miningStatus().address());
                    isTrue(waitFor(() -> mining.snapshot().hashrate() > 0, 120), "hash rate shown: " + mining.snapshot());
                    System.out.println("        hash rate: " + mining.snapshot().hashrate() + " H/s, state " + mining.state());
                });

                test("blocks are found and counted", () -> {
                    isTrue(waitFor(() -> mining.snapshot().blocks() >= 3, 180), "blocks found: " + mining.snapshot().blocks());
                    isTrue(node.rpc().info().height() > 3, "the chain grew");
                    System.out.println("        blocks found: " + mining.snapshot().blocks() + ", height " + node.rpc().info().height());
                });

                test("changing the thread count while mining restarts the miner cleanly", () -> {
                    int target = Math.min(Settings.logicalCores(), 2);
                    mining.setThreads(target);
                    isTrue(waitFor(() -> nodeThreads(node) == target && mining.state() == MiningState.RUNNING, 60),
                            "threads " + nodeThreads(node));
                    equal(target, mining.snapshot().threads());
                    mining.setThreads(1);
                    isTrue(waitFor(() -> nodeThreads(node) == 1 && mining.state() == MiningState.RUNNING, 60), "back to one thread");
                });

                test("found blocks are credited to the wallet", () -> {
                    isTrue(waitFor(() -> {
                        WalletBackend.Status st = wallet.refresh();
                        return st.connected() && st.balance().signum() > 0;
                    }, 90), "wallet balance after mining");
                    WalletBackend.Status st = wallet.refresh();
                    List<WalletBackend.TxRecord> history = wallet.history();
                    isTrue(!history.isEmpty() && history.get(0).type().equals("block"), "history shows mining rewards");
                    System.out.println("        wallet balance (including locked rewards): " + st.balance() + ", block rewards in history: " + history.size());
                });

                test("stop: the miner ends and the node is left running when the wallet uses it", () -> {
                    mining.stop();
                    isTrue(waitFor(() -> mining.state() == MiningState.STOPPED, 30), "stopped");
                    isTrue(!node.rpc().miningStatus().active(), "the node's miner is off");
                    isTrue(node.isReachable(), "the node still runs");
                });

                test("stop with no wallet use of the node: the app stops the node it started", () -> {
                    new SoloEngine(node, () -> false, false).stop();
                    isTrue(!node.isOwned() && !node.isReachable(), "the node is gone");
                });
            } finally {
                wallet.shutdown();
            }
        }
        System.out.println("        node stopped by the app");
    }

    private static void pool(Path xmrig, Path work) throws Exception {
        System.setProperty("vey.miner", xmrig.toString());
        System.out.println("Pool mining test with " + xmrig);
        try (StratumStandIn pool = new StratumStandIn()) {
            Settings settings = Settings.load(Network.TESTNET);
            settings.miningMode = Settings.MiningMode.POOL;
            settings.poolHost = "127.0.0.1";
            settings.poolPort = pool.port;
            settings.miningThreads = 1;
            String address = "MKBPkZoTeM7URoHaqW4fEzTptWK9tnS7KJbmwWJXVYzE2t1s5dJuRQAbusDrf5gCFk9Jr1ijEshGF6Gk51Xr8SdxGGn8X6S";
            PoolEngine engine = new PoolEngine(Network.TESTNET, config -> {
                // small memory mode so that the test runs on any machine; no huge pages
                Map<String, Object> randomx = new java.util.LinkedHashMap<>(org.veylorah.wallet.core.Json.object(config.get("randomx")));
                randomx.put("mode", "light");
                config.put("randomx", randomx);
                Map<String, Object> cpu = new java.util.LinkedHashMap<>(org.veylorah.wallet.core.Json.object(config.get("cpu")));
                cpu.put("huge-pages", false);
                config.put("cpu", cpu);
                return config;
            });
            try (MiningController mining = new MiningController(settings, mode -> engine, () -> address, "e2e-pc",
                    Defaults.POOL_ALGO, SystemConditions.system(), () -> { }, 500, 500, 15_000)) {
                test("one click: XMRig connects to the pool with the wallet address and worker name", () -> {
                    mining.start();
                    isTrue(waitFor(() -> mining.state() == MiningState.RUNNING, 90), "running: " + mining.state() + " " + mining.snapshot().message());
                    isTrue(waitFor(() -> !pool.logins.isEmpty(), 30), "the pool saw a login");
                    Map<String, Object> login = pool.logins.get(0);
                    equal(address, login.get("login"));
                    equal("e2e-pc", login.get("pass"));
                    isTrue(String.valueOf(login.get("algo")).contains("rx/2"), "rx/2 announced: " + login.get("algo"));
                });
                test("hash rate and accepted / rejected shares come from XMRig's local interface", () -> {
                    isTrue(waitFor(() -> mining.snapshot().hashrate() > 0, 120), "hash rate " + mining.snapshot());
                    isTrue(waitFor(() -> mining.snapshot().accepted() >= 2 && mining.snapshot().rejected() >= 1, 180),
                            "shares: " + mining.snapshot().accepted() + " accepted, " + mining.snapshot().rejected() + " rejected, pool saw " + pool.submits.get());
                    System.out.println("        " + mining.snapshot().hashrate() + " H/s, accepted " + mining.snapshot().accepted()
                            + ", rejected " + mining.snapshot().rejected());
                });
                test("threads can be changed while mining", () -> {
                    int target = Math.min(Settings.logicalCores(), 2);
                    mining.setThreads(target);
                    isTrue(waitFor(() -> mining.state() == MiningState.RUNNING && mining.snapshot().threads() == target
                            && engine.log().snapshot().stream().anyMatch(l -> l.contains("Changing to " + target)), 60), "restarted with " + target);
                    isTrue(waitFor(() -> mining.snapshot().hashrate() > 0, 120), "hash rate after the restart");
                });
                test("stop ends XMRig", () -> {
                    mining.stop();
                    isTrue(waitFor(() -> mining.state() == MiningState.STOPPED, 30), "stopped");
                    isTrue(!engine.poll().alive(), "the miner process is gone");
                });
            }
        }
    }
}
