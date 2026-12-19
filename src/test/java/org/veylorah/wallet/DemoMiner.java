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

import org.veylorah.wallet.mining.EngineStats;
import org.veylorah.wallet.mining.MinerEngine;
import org.veylorah.wallet.mining.MiningRequest;
import org.veylorah.wallet.mining.ProcessLog;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** A stand-in miner with made-up numbers for the screenshots: a wavering hash rate, shares, and a node that syncs first. */
final class DemoMiner implements MinerEngine {

    private final boolean solo;
    private final ProcessLog log = new ProcessLog(200);
    volatile boolean released;
    private long startedAt;
    private int threads = 1;

    DemoMiner(boolean solo) {
        this.solo = solo;
    }

    @Override
    public String describe(MiningRequest request) {
        return solo ? "solo mining on your own node" : "pool " + request.poolLabel();
    }

    @Override
    public void start(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) {
        threads = request.threads();
        if (solo) {
            log.add("Node started, height 18214 of 40131");
            while (!released && !cancelled.getAsBoolean()) {
                progress.accept(new EngineStats(true, false, 0, 0, 0, 0, 8_400_000, 18_214, 18_214 / 40_131.0, "Syncing your node: block 18214 of 40131"));
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        } else {
            log.add("net      use pool demo-pool:4242 (stand-in)");
            log.add("net      new job from demo-pool:4242 diff 120000 algo rx/2 height 40131");
        }
        log.add("cpu      READY threads " + threads);
        startedAt = System.currentTimeMillis();
    }

    @Override
    public EngineStats poll() {
        double t = (System.currentTimeMillis() - startedAt) / 1000.0;
        double rate = threads * 410 * (1 + 0.06 * Math.sin(t * 2.1) + 0.03 * Math.sin(t * 7.3));
        long accepted = solo ? 0 : (long) (4 + t * 3);
        long rejected = solo ? 0 : (long) (t / 3);
        return new EngineStats(true, true, rate, accepted, rejected, 0, solo ? 8_400_000 : 120_000, solo ? 40_131 : 0, 1.0, "Mining");
    }

    @Override
    public void applyThreads(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) {
        threads = request.threads();
        log.add("cpu      restarted with " + threads + " threads");
    }

    @Override
    public void stop() {
        log.add("signal   stopped");
    }

    @Override
    public ProcessLog log() {
        return log;
    }
}
