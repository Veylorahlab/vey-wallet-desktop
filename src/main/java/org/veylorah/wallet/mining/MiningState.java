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

/** Where the miner is. */
public enum MiningState {
    STOPPED("Stopped"),
    /** Starting the node or the miner. */
    STARTING("Starting"),
    /** Solo mining: waiting for the node to catch up with the network. */
    SYNCING("Syncing the node"),
    RUNNING("Mining"),
    /** Waiting because of the "only when idle" or "only on mains power" option. */
    PAUSED("Paused"),
    STOPPING("Stopping"),
    ERROR("Problem");

    public final String label;

    MiningState(String label) {
        this.label = label;
    }

    public boolean active() {
        return this == STARTING || this == SYNCING || this == RUNNING || this == PAUSED;
    }
}
