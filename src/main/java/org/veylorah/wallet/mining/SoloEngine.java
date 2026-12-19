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

import java.io.IOException;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Solo mining on the app's own node: starts the node, waits until it has caught up with the network, then switches on
 * the node's built-in miner for the wallet's address. A block found this way pays the whole reward to the wallet.
 */
public final class SoloEngine implements MinerEngine {

    private final NodeManager node;
    private final BooleanSupplier keepNodeRunning;
    private final boolean requirePeers;
    private int blocksBefore;
    private volatile boolean mining;
    /** Answers missed in a row. The node can be slow to answer while it prepares its mining memory. */
    private int missed;

    /**
     * @param keepNodeRunning true when the wallet itself uses this node, so stopping the miner must not stop the node
     * @param requirePeers    false only on a private test chain, which has no peers to compare with
     */
    public SoloEngine(NodeManager node, BooleanSupplier keepNodeRunning, boolean requirePeers) {
        this.node = node;
        this.keepNodeRunning = keepNodeRunning;
        this.requirePeers = requirePeers;
    }

    @Override
    public String describe(MiningRequest request) {
        return "solo mining on your own node";
    }

    @Override
    public void start(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) throws IOException {
        progress.accept(new EngineStats(true, false, 0, 0, 0, 0, 0, 0, 0, "Starting your node…"));
        NodeRpc rpc = node.ensureRunning();
        if (cancelled.getAsBoolean()) return;
        while (!cancelled.getAsBoolean()) {
            NodeRpc.Info info;
            try {
                info = rpc.info();
            } catch (IOException e) {
                if (!node.isOwned() && !node.isReachable()) throw new IOException("The node stopped. See the log below.", e);
                sleep(1000);
                continue;
            }
            boolean ready = info.caughtUp() && (!requirePeers || info.peers() > 0);
            if (ready) break;
            String text = info.peers() == 0 && requirePeers ? "Looking for other nodes…"
                    : String.format(Locale.ROOT, "Syncing your node: block %d of %d", info.height(), Math.max(info.targetHeight(), info.height()));
            progress.accept(new EngineStats(true, false, 0, 0, 0, 0, info.difficulty(), info.height(), info.progress(), text));
            sleep(1000);
        }
        if (cancelled.getAsBoolean()) return;
        blocksBefore = node.blocksFound();
        rpc.startMining(request.address(), request.threads());
        mining = true;
        node.log().note("The node's miner is running with " + request.threads() + " thread(s).");
    }

    @Override
    public void applyThreads(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) throws IOException {
        NodeRpc rpc = node.rpc();
        mining = false;
        rpc.stopMining();
        rpc.startMining(request.address(), request.threads());
        mining = true;
    }

    @Override
    public EngineStats poll() {
        try {
            NodeRpc rpc = node.rpc();
            NodeRpc.Status status = rpc.miningStatus();
            NodeRpc.Info info = rpc.info();
            int blocks = Math.max(0, node.blocksFound() - blocksBefore);
            missed = 0;
            String text = !status.active() ? "The node's miner is not running"
                    : status.speed() <= 0 ? "Mining: preparing memory, the hash rate appears in a moment" : "Mining";
            return new EngineStats(true, status.active(), status.active() ? status.speed() : 0, 0, 0, blocks,
                    info.difficulty(), info.height(), info.progress(), text);
        } catch (IOException e) {
            // an owned node whose process is gone is dead at once; otherwise allow about a minute of slow answers
            boolean gone = node.hasExited();
            if (gone || ++missed > 40) return EngineStats.dead("The node stopped. See the log below.");
            return new EngineStats(true, false, 0, 0, 0, 0, 0, 0, 0, "The node is busy…");
        }
    }

    @Override
    public void stop() {
        if (mining || node.isReachable()) {
            try {
                node.rpc().stopMining();
            } catch (IOException ignored) {
                // the node is already gone
            }
        }
        mining = false;
        if (!keepNodeRunning.getAsBoolean()) node.stop();
    }

    @Override
    public ProcessLog log() {
        return node.log();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
