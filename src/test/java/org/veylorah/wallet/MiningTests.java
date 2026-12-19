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

import org.veylorah.wallet.core.Defaults;
import org.veylorah.wallet.core.Json;
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.mining.EngineStats;
import org.veylorah.wallet.mining.Format;
import org.veylorah.wallet.mining.MinerEngine;
import org.veylorah.wallet.mining.MiningController;
import org.veylorah.wallet.mining.MiningRequest;
import org.veylorah.wallet.mining.MiningSnapshot;
import org.veylorah.wallet.mining.MiningState;
import org.veylorah.wallet.mining.PoolEngine;
import org.veylorah.wallet.mining.ProcessLog;
import org.veylorah.wallet.mining.SystemConditions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static org.veylorah.wallet.Checks.equal;
import static org.veylorah.wallet.Checks.fails;
import static org.veylorah.wallet.Checks.isTrue;
import static org.veylorah.wallet.Checks.test;

/** Unit tests of the mining controller and its helpers, with a stand-in engine (no programs are started). */
final class MiningTests {

    private static final String ADDRESS = "MKBPkZoTeM7URoHaqW4fEzTptWK9tnS7KJbmwWJXVYzE2t1s5dJuRQAbusDrf5gCFk9Jr1ijEshGF6Gk51Xr8SdxGGn8X6S";

    private MiningTests() {
    }

    /** A scriptable engine. */
    static final class FakeEngine implements MinerEngine {
        final ProcessLog log = new ProcessLog(100);
        final List<String> calls = new CopyOnWriteArrayList<>();
        final List<Integer> threadsSeen = new CopyOnWriteArrayList<>();
        volatile boolean alive = true;
        volatile double rate = 1000;
        volatile IOException startFails;
        volatile CountDownLatch holdStart;

        @Override
        public String describe(MiningRequest request) {
            return "fake";
        }

        @Override
        public void start(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) throws IOException {
            calls.add("start");
            threadsSeen.add(request.threads());
            if (startFails != null) throw startFails;
            CountDownLatch hold = holdStart;
            if (hold != null) {
                progress.accept(new EngineStats(true, false, 0, 0, 0, 0, 0, 5, 0.25, "Syncing"));
                while (!cancelled.getAsBoolean()) {
                    try {
                        if (hold.await(20, TimeUnit.MILLISECONDS)) break;
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (cancelled.getAsBoolean()) return;
            }
            alive = true;
        }

        @Override
        public void applyThreads(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) {
            calls.add("apply");
            threadsSeen.add(request.threads());
        }

        @Override
        public EngineStats poll() {
            return alive ? new EngineStats(true, true, rate, 3, 1, 2, 100_000, 42, 1, "Mining") : EngineStats.dead("it died");
        }

        @Override
        public void stop() {
            calls.add("stop");
        }

        @Override
        public ProcessLog log() {
            return log;
        }

        long count(String what) {
            return calls.stream().filter(what::equals).count();
        }
    }

    static final class FakeConditions implements SystemConditions {
        volatile Boolean mains = Boolean.TRUE;
        volatile long idle = 1000;

        @Override
        public Boolean onMainsPower() {
            return mains;
        }

        @Override
        public long idleSeconds() {
            return idle;
        }
    }

    private static boolean waitFor(Supplier<Boolean> condition, long millis) throws InterruptedException {
        long end = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < end) {
            if (condition.get()) return true;
            Thread.sleep(10);
        }
        return condition.get();
    }

    private static MiningController controller(Settings s, FakeEngine engine, FakeConditions c, String address) {
        return new MiningController(s, mode -> engine, () -> address, "test-pc", Defaults.POOL_ALGO, c, () -> { }, 20, 60, 20);
    }

    static void run() {
        test("mining: formatting of rates, times and waits", () -> {
            equal("0 H/s", Format.hashrate(0));
            equal("812 H/s", Format.hashrate(812));
            equal("12.40 kH/s", Format.hashrate(12400));
            equal("1.20 MH/s", Format.hashrate(1_200_000));
            equal("00:05:12", Format.uptime(Duration.ofSeconds(312)));
            equal("2 d 03:10:00", Format.uptime(Duration.ofSeconds(2 * 86400 + 3 * 3600 + 600)));
            equal("about 3 hours", Format.roughSpan(3 * 3600));
            equal("about 12 days", Format.roughSpan(12 * 86400));
            equal("more than 2 years", Format.roughSpan(800.0 * 86400));
            equal("unknown", Format.roughSpan(-1));
        });

        test("mining: worker name is the computer name, cleaned", () -> {
            equal("my-laptop", MiningController.cleanWorkerName("My-Laptop.local".toLowerCase()));
            equal("Desk_1", MiningController.cleanWorkerName("Desk_1"));
            equal("a-b-c", MiningController.cleanWorkerName("a b!c"));
            equal("vey-pc", MiningController.cleanWorkerName(""));
            equal(32, MiningController.cleanWorkerName("x".repeat(80)).length());
        });

        test("mining: thread choice defaults to half the cores and stays between 1 and the core count", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            int cores = Settings.logicalCores();
            equal(Math.max(1, cores / 2), s.effectiveThreads());
            s.miningThreads = 1000;
            equal(cores, s.effectiveThreads());
            s.miningThreads = 1;
            equal(1, s.effectiveThreads());
        });

        test("mining: choices are saved and read back", () -> {
            Path dir = Files.createTempDirectory("vey-mining-settings");
            System.setProperty("vey.dataDir", dir.toString());
            Settings s = Settings.load(Network.MAINNET);
            equal(Settings.NodeMode.REMOTE, s.nodeMode);
            equal(Defaults.REMOTE_NODE_HOST, s.remoteHost);
            equal(Defaults.REMOTE_NODE_PORT, s.remotePort);
            equal(Defaults.POOL_HOST, s.poolHost);
            s.miningMode = Settings.MiningMode.SOLO;
            s.miningThreads = 1;
            s.poolHost = "pool.example";
            s.poolPort = 3333;
            s.mineOnlyWhenIdle = true;
            s.mineOnlyOnPower = false;
            s.miningWizardDone = true;
            s.save();
            Settings t = Settings.load(Network.MAINNET);
            equal(Settings.MiningMode.SOLO, t.miningMode);
            equal(1, t.miningThreads);
            equal("pool.example", t.poolHost);
            equal(3333, t.poolPort);
            isTrue(t.mineOnlyWhenIdle && !t.mineOnlyOnPower && t.miningWizardDone, "flags");
            equal(Settings.NodeMode.LOCAL, Settings.load(Network.TESTNET).nodeMode);
        });

        test("mining: pool address is checked", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            s.poolHost = "stratum+tcp://pool.example";
            isTrue(s.validate() != null, "no URL as pool host");
            s.poolHost = "pool.example";
            s.poolPort = 0;
            isTrue(s.validate() != null, "port range");
            s.poolPort = 3333;
            equal(null, s.validate());
        });

        test("mining: falls back to the own node when told so", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            s.nodeMode = Settings.NodeMode.REMOTE;
            s.remoteHost = "node.example";
            s.remotePort = 58089;
            equal("node.example:58089", s.nodeAddress());
            s.usingOwnNodeAsFallback = true;
            equal("127.0.0.1:58081", s.nodeAddress());
            isTrue(s.nodeIsLocal(), "fallback uses the local node");
        });

        test("pool: miner configuration has the wallet as login, the computer as worker, rx/2 and the chosen threads", () -> {
            MiningRequest r = new MiningRequest(ADDRESS, 3, "test-pc", "pool.example", 4242, false, "rx/2");
            Map<String, Object> c = PoolEngine.configFor(r, 18080, "tok");
            Map<String, Object> pool = Json.object(Json.list(c.get("pools")).get(0));
            equal(ADDRESS, pool.get("user"));
            equal("test-pc", pool.get("pass"));
            equal("test-pc", pool.get("rig-id"));
            equal("rx/2", pool.get("algo"));
            equal("pool.example:4242", pool.get("url"));
            equal(3, Json.list(Json.object(c.get("cpu")).get("rx")).size());
            Map<String, Object> http = Json.object(c.get("http"));
            equal("127.0.0.1", http.get("host"));
            equal("tok", http.get("access-token"));
            isTrue(Json.bool(http, "restricted"), "the miner's web interface is read-only");
            Json.parseObject(Json.write(c));
        });

        test("pool: reads hash rate and shares from the miner's summary", () -> {
            Map<String, Object> summary = Json.parseObject("{\"hashrate\":{\"total\":[null,812.5,790.1]},"
                    + "\"results\":{\"shares_good\":7,\"shares_total\":9,\"diff_current\":120000},"
                    + "\"connection\":{\"pool\":\"p:4242\",\"uptime\":30,\"failures\":0}}");
            EngineStats st = PoolEngine.parseSummary(summary);
            equal(812.5, st.hashrate());
            equal(7L, st.accepted());
            equal(2L, st.rejected());
            isTrue(st.mining(), "connected");
            EngineStats waiting = PoolEngine.parseSummary(Json.parseObject("{\"hashrate\":{\"total\":[null,null,null]},"
                    + "\"results\":{},\"connection\":{\"pool\":\"p:4242\",\"uptime\":0,\"failures\":2}}"));
            isTrue(!waiting.mining() && waiting.message().contains("Cannot reach"), "not connected: " + waiting.message());
        });

        test("controller: one click starts, numbers flow, stop ends", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            List<MiningSnapshot> seen = new CopyOnWriteArrayList<>();
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                c.addListener(seen::add);
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                isTrue(waitFor(() -> c.history().size() >= 5, 3000), "history fills");
                MiningSnapshot snap = c.snapshot();
                equal(1000.0, snap.hashrateAverage());
                equal(3L, snap.accepted());
                equal(1L, snap.rejected());
                equal(2, snap.blocks());
                equal(s.effectiveThreads(), e.threadsSeen.get(0));
                isTrue(seen.stream().anyMatch(x -> x.state() == MiningState.STARTING), "starting was reported");
                c.stop();
                isTrue(waitFor(() -> c.state() == MiningState.STOPPED, 3000), "stopped");
                equal(1L, e.count("stop"));
                int size = c.history().size();
                Thread.sleep(120);
                equal(size, c.history().size());
            }
        });

        test("controller: starting twice does not start two miners", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                c.start();
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                c.start();
                equal(1L, e.count("start"));
            }
        });

        test("controller: thread changes while mining are applied once, remembered, and kept within 1..cores", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            int cores = Settings.logicalCores();
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                c.setThreads(cores);
                c.setThreads(1);
                c.setThreads(cores + 50);
                equal(cores, c.threads());
                c.setThreads(0);
                equal(1, c.threads());
                equal(1, s.miningThreads);
                isTrue(waitFor(() -> e.count("apply") >= 1, 3000), "applied");
                Thread.sleep(250);
                equal(1L, e.count("apply"));
                equal(1, e.threadsSeen.get(e.threadsSeen.size() - 1));
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running again");
                equal(1, c.snapshot().threads());
            }
        });

        test("controller: a thread change while stopped is only remembered", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                c.setThreads(1);
                equal(1, s.miningThreads);
                Thread.sleep(150);
                equal(0, e.calls.size());
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                equal(1, e.threadsSeen.get(0));
            }
        });

        test("controller: mode can only be changed while stopped", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                isTrue(c.setMode(Settings.MiningMode.SOLO), "stopped: allowed");
                equal(Settings.MiningMode.SOLO, s.miningMode);
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                isTrue(!c.setMode(Settings.MiningMode.POOL), "running: refused");
                equal(Settings.MiningMode.SOLO, s.miningMode);
            }
        });

        test("controller: a failing start is shown as a problem, and can be retried", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            e.startFails = new IOException("no miner program");
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.ERROR, 3000), "error");
                equal("no miner program", c.snapshot().message());
                e.startFails = null;
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "retry works");
            }
        });

        test("controller: no wallet address means no mining", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            try (MiningController c = controller(s, e, new FakeConditions(), null)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.ERROR, 3000), "error");
                isTrue(c.snapshot().message().contains("wallet"), c.snapshot().message());
                equal(0, e.calls.size());
            }
        });

        test("controller: a miner that dies is reported", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            FakeEngine e = new FakeEngine();
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                e.alive = false;
                isTrue(waitFor(() -> c.state() == MiningState.ERROR, 3000), "error");
                equal("it died", c.snapshot().message());
            }
        });

        test("controller: stopping while the node is still syncing cancels the start", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            s.miningMode = Settings.MiningMode.SOLO;
            FakeEngine e = new FakeEngine();
            e.holdStart = new CountDownLatch(1);
            try (MiningController c = controller(s, e, new FakeConditions(), ADDRESS)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.SYNCING, 3000), "syncing is shown: " + c.state());
                equal(0.25, c.snapshot().syncProgress());
                c.stop();
                isTrue(waitFor(() -> c.state() == MiningState.STOPPED, 3000), "stopped");
                Thread.sleep(100);
                equal(MiningState.STOPPED, c.state());
            }
        });

        test("controller: pauses on battery and resumes on mains power", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            s.mineOnlyOnPower = true;
            FakeEngine e = new FakeEngine();
            FakeConditions cond = new FakeConditions();
            try (MiningController c = controller(s, e, cond, ADDRESS)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                cond.mains = Boolean.FALSE;
                isTrue(waitFor(() -> c.state() == MiningState.PAUSED, 3000), "paused on battery");
                isTrue(c.snapshot().message().contains("battery"), c.snapshot().message());
                cond.mains = Boolean.TRUE;
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "resumed");
                equal(2L, e.count("start"));
            }
        });

        test("controller: with 'only when idle', input pauses mining and a minute of quiet resumes it", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            s.mineOnlyOnPower = false;
            s.mineOnlyWhenIdle = true;
            FakeEngine e = new FakeEngine();
            FakeConditions cond = new FakeConditions();
            cond.idle = 600;
            try (MiningController c = controller(s, e, cond, ADDRESS)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running while idle");
                cond.idle = 1;
                isTrue(waitFor(() -> c.state() == MiningState.PAUSED, 3000), "paused on input");
                cond.idle = 30;
                Thread.sleep(200);
                equal(MiningState.PAUSED, c.state());
                cond.idle = 90;
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "resumed after a minute of quiet");
            }
        });

        test("controller: unknown power or idle state never blocks mining", () -> {
            Settings s = new Settings(null, Network.MAINNET);
            s.mineOnlyOnPower = true;
            s.mineOnlyWhenIdle = true;
            FakeEngine e = new FakeEngine();
            FakeConditions cond = new FakeConditions();
            cond.mains = null;
            cond.idle = -1;
            try (MiningController c = controller(s, e, cond, ADDRESS)) {
                c.start();
                isTrue(waitFor(() -> c.state() == MiningState.RUNNING, 3000), "running");
                Thread.sleep(200);
                equal(MiningState.RUNNING, c.state());
            }
        });

        test("controller: the estimated wait is honest (solo only, needs a hash rate)", () -> {
            MiningSnapshot solo = new MiningSnapshot(MiningState.RUNNING, "", Settings.MiningMode.SOLO, "", 100, 100, 0, 0, 0,
                    Duration.ZERO, 1, 1, 10, 36_000);
            equal(360.0, solo.expectedSecondsPerBlock());
            MiningSnapshot pool = new MiningSnapshot(MiningState.RUNNING, "", Settings.MiningMode.POOL, "", 100, 100, 0, 0, 0,
                    Duration.ZERO, 1, 1, 10, 36_000);
            equal(-1.0, pool.expectedSecondsPerBlock());
            equal(-1.0, MiningSnapshot.idle(Settings.MiningMode.SOLO, 1).expectedSecondsPerBlock());
        });

        test("log: keeps the latest lines and strips colour codes", () -> {
            ProcessLog log = new ProcessLog(3);
            for (int i = 0; i < 5; i++) log.add("\u001B[32mline " + i + "\u001B[0m");
            List<String> lines = new ArrayList<>(log.snapshot());
            equal(List.of("line 2", "line 3", "line 4"), lines);
        });

        // keep the unused-import checker quiet about fails
        fails(AssertionError.class, () -> equal(1, 2));
    }
}
