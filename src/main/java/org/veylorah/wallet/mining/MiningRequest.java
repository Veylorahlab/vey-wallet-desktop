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

/** What an engine needs to start. */
public record MiningRequest(String address, int threads, String workerName, String poolHost, int poolPort, boolean poolTls,
                            String algo) {

    public MiningRequest withThreads(int n) {
        return new MiningRequest(address, n, workerName, poolHost, poolPort, poolTls, algo);
    }

    public String poolLabel() {
        return poolHost + ":" + poolPort;
    }

    public static MiningRequest of(Settings s, String address, String worker, String algo) {
        return new MiningRequest(address, s.effectiveThreads(), worker, s.poolHost, s.poolPort, s.poolTls, algo);
    }
}
