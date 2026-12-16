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

/**
 * One reading from a running engine. {@code alive} false means the helper program is gone. Fields an engine cannot know
 * are zero.
 */
public record EngineStats(boolean alive, boolean mining, double hashrate, long accepted, long rejected, int blocks,
                          long difficulty, long height, double syncProgress, String message) {

    public static EngineStats dead(String message) {
        return new EngineStats(false, false, 0, 0, 0, 0, 0, 0, 0, message);
    }
}
