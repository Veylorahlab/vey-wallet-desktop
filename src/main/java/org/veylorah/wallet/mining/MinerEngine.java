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
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One way of mining: the node's own miner (solo) or XMRig on a pool. */
public interface MinerEngine {

    /** Short name for the interface: "Solo, own node" or the pool name. */
    String describe(MiningRequest request);

    /**
     * Starts mining and returns when it is running. May take long (solo waits for the node to catch up): it reports
     * what it is doing through {@code progress} and returns early, without error, once {@code cancelled} is true.
     */
    void start(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) throws IOException;

    /** Changes the thread count of a running engine with the least interruption. */
    default void applyThreads(MiningRequest request, BooleanSupplier cancelled, Consumer<EngineStats> progress) throws IOException {
        stop();
        start(request, cancelled, progress);
    }

    EngineStats poll();

    /** Stops mining and the helper program that does it. Safe to call when not running. */
    void stop();

    ProcessLog log();
}
