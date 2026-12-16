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

package org.veylorah.wallet.core;

/** The Veylorah network the wallet is on. Testnet is for development and the end-to-end tests. */
public enum Network {
    MAINNET("Mainnet", 58081, null),
    TESTNET("Testnet", 48081, "--testnet");

    public final String displayName;
    public final int defaultNodePort;
    /** Flag for veylorah-wallet-rpc, or null. */
    public final String rpcFlag;

    Network(String displayName, int defaultNodePort, String rpcFlag) {
        this.displayName = displayName;
        this.defaultNodePort = defaultNodePort;
        this.rpcFlag = rpcFlag;
    }
}
