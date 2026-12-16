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

import org.veylorah.wallet.core.Defaults;
import org.veylorah.wallet.core.Settings;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Runs the mining: starts and stops an engine, reads its numbers once a second, keeps the hash rate history, pauses for
 * the "idle" and "mains power" options and applies a new thread count by restarting the miner cleanly. It never
 * touches the screen: listeners get a {@link MiningSnapshot} on the controller's own thread.
 */
public final class MiningController implements AutoCloseable {

    /** Samples kept for the chart: ten minutes at one a second. */
    public static final int HISTORY = 600;
    /** A user who has not touched the computer for this long counts as away; mining resumes then. */
    public static final long IDLE_RESUME_SECONDS = 60;
    /** Input within this many seconds pauses mining while "only when idle" is on. */
    public static final long IDLE_PAUSE_SECONDS = 5;

    private final Settings settings;
    private final Function<Settings.MiningMode, MinerEngine> engines;
    private final Supplier<String> address;
    private final String worker;
    private final String algo;
    private final SystemConditions conditions;
    private final Runnable saveSettings;
    private final long pollMillis;
    private final long threadChangeDelayMillis;
    private final long conditionsEveryMillis;

    private final ExecutorService worker1 = Executors.newSingleThreadExecutor(r -> daemon(r, "mining-control"));
    private final ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "mining-poll"));
    private final List<Consumer<MiningSnapshot>> listeners = new CopyOnWriteArrayList<>();
    private final ArrayDeque<Double> history = new ArrayDeque<>();

    private MinerEngine engine;
    private MiningRequest request;
    private volatile MiningState state = MiningState.STOPPED;
    private volatile String message = "";
    private volatile int generation;
    private volatile boolean wanted;
    private volatile MiningSnapshot last;
    private ScheduledFuture<?> pending;
    private long runningSince;
    private long accumulatedMillis;
    private double sum;
    private long samples;
    private long lastConditionCheck;
    private boolean pausedByUs;

    public MiningController(Settings settings, Function<Settings.MiningMode, MinerEngine> engines, Supplier<String> address,
                            String workerName, String algo, SystemConditions conditions, Runnable saveSettings) {
        this(settings, engines, address, workerName, algo, conditions, saveSettings, 1000, 800, 15_000);
    }

    /** Timings are parameters so that tests need not wait. */
    public MiningController(Settings settings, Function<Settings.MiningMode, MinerEngine> engines, Supplier<String> address,
                            String workerName, String algo, SystemConditions conditions, Runnable saveSettings,
                            long pollMillis, long threadChangeDelayMillis, long conditionsEveryMillis) {
        this.settings = settings;
        this.engines = engines;
        this.address = address;
        this.worker = workerName;
        this.algo = algo;
        this.conditions = conditions;
        this.saveSettings = saveSettings;
        this.pollMillis = pollMillis;
        this.threadChangeDelayMillis = threadChangeDelayMillis;
        this.conditionsEveryMillis = conditionsEveryMillis;
        this.last = MiningSnapshot.idle(settings.miningMode, settings.effectiveThreads());
        poller.scheduleWithFixedDelay(this::tick, pollMillis, pollMillis, TimeUnit.MILLISECONDS);
    }

    /** The computer's name, cleaned to letters, digits, - and _ (what pools accept as a worker name). */
    public static String workerName() {
        String name = null;
        try {
            name = java.net.InetAddress.getLocalHost().getHostName();
        } catch (java.io.IOException | RuntimeException ignored) {
            // try the environment below
        }
        if (name == null || name.isBlank()) name = System.getenv().getOrDefault("COMPUTERNAME", System.getenv().getOrDefault("HOSTNAME", ""));
        return cleanWorkerName(name);
    }

    public static String cleanWorkerName(String name) {
        String clean = name == null ? "" : name.trim().replaceAll("\\..*$", "").replaceAll("[^A-Za-z0-9_-]", "-");
        if (clean.length() > 32) clean = clean.substring(0, 32);
        return clean.isEmpty() ? "vey-pc" : clean;
    }

    private static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    public void addListener(Consumer<MiningSnapshot> listener) {
        listeners.add(listener);
    }

    public void removeListener(Consumer<MiningSnapshot> listener) {
        listeners.remove(listener);
    }

    public MiningSnapshot snapshot() {
        return last;
    }

    public MiningState state() {
        return state;
    }

    public synchronized List<Double> history() {
        return new ArrayList<>(history);
    }

    /** The log of the engine in use (or the last one). */
    public ProcessLog log() {
        MinerEngine e = engine;
        return e == null ? null : e.log();
    }

    public SystemConditions conditions() {
        return conditions;
    }

    public Settings settings() {
        return settings;
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Commands
    ///////////////////////////////////////////////////////////////////////////////////////////

    /** The one-click start. Does nothing while already running. */
    public synchronized void start() {
        if (state.active() || state == MiningState.STOPPING) return;
        wanted = true;
        pausedByUs = false;
        int gen = ++generation;
        setState(MiningState.STARTING, "Starting…");
        worker1.submit(() -> doStart(gen, true));
    }

    public synchronized void stop() {
        wanted = false;
        pausedByUs = false;
        generation++;
        if (pending != null) pending.cancel(false);
        if (state == MiningState.STOPPED) return;
        setState(MiningState.STOPPING, "Stopping…");
        worker1.submit(this::doStop);
    }

    /** Solo or pool. Only while stopped. */
    public synchronized boolean setMode(Settings.MiningMode mode) {
        if (state.active() || state == MiningState.STOPPING) return false;
        settings.miningMode = mode;
        saveSettings.run();
        publish();
        return true;
    }

    /**
     * Chooses how many threads to use (1 to the number of logical cores), remembers it and, when mining, applies it
     * after a short pause so a dragged slider does not restart the miner at every step.
     */
    public synchronized void setThreads(int threads) {
        int n = Math.max(1, Math.min(Settings.logicalCores(), threads));
        if (n == settings.effectiveThreads() && settings.miningThreads == n) return;
        settings.miningThreads = n;
        saveSettings.run();
        publish();
        if (!(state == MiningState.RUNNING || state == MiningState.SYNCING)) return;
        if (pending != null) pending.cancel(false);
        pending = poller.schedule(() -> worker1.submit(() -> doApplyThreads(generation)), threadChangeDelayMillis, TimeUnit.MILLISECONDS);
    }

    public int threads() {
        return settings.effectiveThreads();
    }

    @Override
    public void close() {
        wanted = false;
        generation++;
        poller.shutdownNow();
        worker1.shutdownNow();
        try {
            worker1.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        MinerEngine e = engine;
        if (e != null) e.stop();
        setState(MiningState.STOPPED, "");
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Worker thread
    ///////////////////////////////////////////////////////////////////////////////////////////

    private MiningRequest newRequest() {
        return MiningRequest.of(settings, address.get(), worker, algo);
    }

    private void doStart(int gen, boolean fresh) {
        try {
            if (fresh) {
                synchronized (this) {
                    history.clear();
                    sum = 0;
                    samples = 0;
                    accumulatedMillis = 0;
                }
            }
            String addr = address.get();
            if (addr == null || addr.isBlank()) throw new IOException("Open a wallet first: mining pays to the wallet's address.");
            request = newRequest();
            engine = engines.apply(settings.miningMode);
            engine.log().note("Mining to this wallet's main address with " + request.threads() + " thread(s): " + engine.describe(request));
            engine.start(request, () -> gen != generation, stats -> {
                if (gen != generation) return;
                setState(stats.syncProgress() < 1 && !stats.mining() && settings.miningMode == Settings.MiningMode.SOLO
                        ? MiningState.SYNCING : MiningState.STARTING, stats.message());
                lastStats = stats;
                publish();
            });
            if (gen != generation) {
                engine.stop();
                return;
            }
            runningSince = System.currentTimeMillis();
            pausedByUs = false;
            setState(MiningState.RUNNING, "Mining");
        } catch (IOException | RuntimeException e) {
            if (engine != null) engine.stop();
            if (gen == generation) {
                wanted = false;
                setState(MiningState.ERROR, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        }
    }

    private volatile EngineStats lastStats;

    private void doStop() {
        MinerEngine e = engine;
        accumulate();
        if (e != null) e.stop();
        lastStats = null;
        setState(MiningState.STOPPED, "");
    }

    private void doApplyThreads(int gen) {
        MinerEngine e = engine;
        if (e == null || gen != generation || !(state == MiningState.RUNNING || state == MiningState.SYNCING)) return;
        try {
            accumulate();
            setState(MiningState.STARTING, "Applying " + settings.effectiveThreads() + " threads…");
            request = newRequest();
            e.log().note("Changing to " + request.threads() + " thread(s).");
            e.applyThreads(request, () -> gen != generation, stats -> {
                if (gen == generation) {
                    lastStats = stats;
                    publish();
                }
            });
            if (gen != generation) return;
            runningSince = System.currentTimeMillis();
            setState(MiningState.RUNNING, "Mining");
        } catch (IOException | RuntimeException ex) {
            e.stop();
            if (gen == generation) {
                wanted = false;
                setState(MiningState.ERROR, ex.getMessage() == null ? "The miner could not restart." : ex.getMessage());
            }
        }
    }

    private void doPause(String why) {
        MinerEngine e = engine;
        if (e == null || state != MiningState.RUNNING) return;
        accumulate();
        e.log().note("Paused: " + why);
        pausedByUs = true;
        setState(MiningState.PAUSED, why);
        e.stop();
    }

    private void doResume(int gen) {
        if (state != MiningState.PAUSED || gen != generation) return;
        setState(MiningState.STARTING, "Resuming…");
        doStart(gen, false);
    }

    private void accumulate() {
        if (runningSince > 0) accumulatedMillis += System.currentTimeMillis() - runningSince;
        runningSince = 0;
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Polling
    ///////////////////////////////////////////////////////////////////////////////////////////

    private void tick() {
        try {
            MiningState s = state;
            if (s == MiningState.RUNNING) readEngine();
            if (wanted && (s == MiningState.RUNNING || s == MiningState.PAUSED)) checkConditions(s);
            if (s == MiningState.RUNNING || s == MiningState.PAUSED) publish();
        } catch (RuntimeException e) {
            // a failed reading must not stop the polling
        }
    }

    private void readEngine() {
        MinerEngine e = engine;
        if (e == null) return;
        EngineStats stats = e.poll();
        if (!stats.alive()) {
            if (wanted && !pausedByUs) {
                wanted = false;
                generation++;
                runningSince = 0;
                e.stop();
                setState(MiningState.ERROR, stats.message().isEmpty() ? "The miner stopped unexpectedly." : stats.message());
            }
            return;
        }
        lastStats = stats;
        synchronized (this) {
            history.addLast(stats.hashrate());
            while (history.size() > HISTORY) history.removeFirst();
            if (stats.hashrate() > 0) {
                sum += stats.hashrate();
                samples++;
            }
        }
    }

    private void checkConditions(MiningState s) {
        long now = System.currentTimeMillis();
        if (now - lastConditionCheck < conditionsEveryMillis) return;
        lastConditionCheck = now;
        String why = null;
        if (settings.mineOnlyOnPower) {
            Boolean mains = conditions.onMainsPower();
            if (Boolean.FALSE.equals(mains)) why = "on battery power (the option 'only on mains power' is on)";
        }
        if (why == null && settings.mineOnlyWhenIdle) {
            long idle = conditions.idleSeconds();
            if (idle >= 0) {
                if (s == MiningState.RUNNING && idle < IDLE_PAUSE_SECONDS) why = "you are using the computer (the option 'only when idle' is on)";
                if (s == MiningState.PAUSED && idle < IDLE_RESUME_SECONDS && pausedForIdle) why = "waiting until the computer has been idle for a minute";
            }
        }
        int gen = generation;
        if (why != null && s == MiningState.RUNNING) {
            pausedForIdle = why.contains("idle");
            String reason = why;
            worker1.submit(() -> doPause(reason));
        } else if (why == null && s == MiningState.PAUSED && pausedByUs) {
            pausedForIdle = false;
            worker1.submit(() -> doResume(gen));
        }
    }

    private boolean pausedForIdle;

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Snapshot
    ///////////////////////////////////////////////////////////////////////////////////////////

    private void setState(MiningState s, String text) {
        state = s;
        message = text;
        publish();
    }

    private synchronized MiningSnapshot build() {
        EngineStats st = lastStats;
        MiningState s = state;
        long ms = accumulatedMillis + (runningSince > 0 ? System.currentTimeMillis() - runningSince : 0);
        double current = s == MiningState.RUNNING && st != null ? st.hashrate() : 0;
        double avg = samples == 0 ? 0 : sum / samples;
        String target = request == null ? "" : settings.miningMode == Settings.MiningMode.SOLO ? "your own node"
                : request.poolHost().equals(Defaults.POOL_HOST) && request.poolPort() == Defaults.POOL_PORT ? "the " + Defaults.POOL_NAME
                : request.poolLabel();
        return new MiningSnapshot(s, message, settings.miningMode, target, current, avg,
                st == null ? 0 : st.accepted(), st == null ? 0 : st.rejected(), st == null ? 0 : st.blocks(),
                Duration.ofMillis(ms), settings.effectiveThreads(), st == null ? 0 : st.syncProgress(),
                st == null ? 0 : st.height(), st == null ? 0 : st.difficulty());
    }

    private void publish() {
        MiningSnapshot snapshot = build();
        last = snapshot;
        for (Consumer<MiningSnapshot> l : listeners) {
            try {
                l.accept(snapshot);
            } catch (RuntimeException ignored) {
                // one broken listener must not silence the others
            }
        }
    }
}
