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

import org.veylorah.wallet.core.Settings;

import java.time.Duration;

/** Everything the Mining screen shows, at one moment. */
public record MiningSnapshot(MiningState state, String message, Settings.MiningMode mode, String target,
                             double hashrate, double hashrateAverage, long accepted, long rejected, int blocks,
                             Duration uptime, int threads, double syncProgress, long height, long difficulty) {

    public static MiningSnapshot idle(Settings.MiningMode mode, int threads) {
        return new MiningSnapshot(MiningState.STOPPED, "", mode, "", 0, 0, 0, 0, 0, Duration.ZERO, threads, 0, 0, 0);
    }

    /**
     * Average time to find one block alone at the current speed, in seconds (network difficulty divided by hash rate),
     * or -1 when it cannot be worked out. It is an average over many blocks: the real wait can be far shorter or far
     * longer, and a pool is not a block-finding estimate at all.
     */
    public double expectedSecondsPerBlock() {
        if (mode != Settings.MiningMode.SOLO || hashrateAverage <= 0 || difficulty <= 0) return -1;
        return difficulty / hashrateAverage;
    }
}
