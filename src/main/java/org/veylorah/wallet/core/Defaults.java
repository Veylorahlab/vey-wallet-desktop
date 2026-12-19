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

/**
 * Network addresses and mining defaults, all in one place. Change a value here (and the matching entry in
 * packaging/sources.properties for downloads) and nothing else needs to follow.
 */
public final class Defaults {

    private Defaults() {
    }

    /**
     * TODO(owner): placeholder. Replace with the public Veylorah node once it is running. Until that host answers, the
     * wallet falls back to the node it runs itself on this computer.
     */
    public static final String REMOTE_NODE_HOST = "node.veylorah.co.uk";
    public static final int REMOTE_NODE_PORT = 58089;

    /** The pool shown as "VEY pool". Users can type any other pool in the Mining screen. */
    public static final String POOL_NAME = "VEY pool";
    public static final String POOL_HOST = "85.190.124.73";
    public static final int POOL_PORT = 4242;
    /** The RandomX variant the VEY pool uses, as XMRig names it. */
    public static final String POOL_ALGO = "rx/2";

    /** Seconds the wallet waits for the remote node before it uses its own. */
    public static final int REMOTE_NODE_PROBE_SECONDS = 5;
}
