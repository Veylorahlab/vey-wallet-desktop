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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** User settings, kept as a properties file in the data folder. Holds no secrets. */
public final class Settings {

    public enum NodeMode { LOCAL, REMOTE }

    public NodeMode nodeMode = NodeMode.LOCAL;
    public String remoteHost = "";
    public int remotePort;
    public boolean useTor;
    public String torHost = "127.0.0.1";
    public int torPort = 9050;
    public int lockMinutes = 10;
    public String lastWallet = "";

    public enum MiningMode { POOL, SOLO }

    public MiningMode miningMode = MiningMode.POOL;
    /** CPU threads used for mining; 0 means "not chosen yet", which is half of the logical cores. */
    public int miningThreads;
    public String poolHost = Defaults.POOL_HOST;
    public int poolPort = Defaults.POOL_PORT;
    public boolean poolTls;
    /** Mine only while the computer has not been used for a while. */
    public boolean mineOnlyWhenIdle;
    /** Mine only while the computer is on mains power. Gentle default for laptops. */
    public boolean mineOnlyOnPower = true;
    /** False until the first-run mining step has been shown or skipped. */
    public boolean miningWizardDone;
    /** Set while the remote node could not be reached and the app's own node is used instead (not saved). */
    public transient boolean usingOwnNodeAsFallback;

    private final Path file;
    private final Network network;

    public Settings(Path file, Network network) {
        this.file = file;
        this.network = network;
        this.remotePort = network.defaultNodePort;
    }

    public static Settings load(Network network) {
        Settings s = new Settings(AppDirs.networkDir(network).resolve("settings.properties"), network);
        if (Files.isRegularFile(s.file)) {
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(s.file)) {
                p.load(in);
            } catch (IOException e) {
                return s;
            }
            s.nodeMode = "remote".equals(p.getProperty("node.mode")) ? NodeMode.REMOTE : NodeMode.LOCAL;
            s.remoteHost = p.getProperty("node.remote.host", "").trim();
            s.remotePort = intValue(p, "node.remote.port", network.defaultNodePort);
            s.useTor = Boolean.parseBoolean(p.getProperty("tor.enabled", "false"));
            s.torHost = p.getProperty("tor.host", "127.0.0.1").trim();
            s.torPort = intValue(p, "tor.port", 9050);
            s.lockMinutes = Math.max(0, intValue(p, "lock.minutes", 10));
            s.lastWallet = p.getProperty("wallet.last", "");
            s.miningMode = "solo".equals(p.getProperty("mining.mode")) ? MiningMode.SOLO : MiningMode.POOL;
            s.miningThreads = Math.max(0, intValue(p, "mining.threads", 0));
            s.poolHost = p.getProperty("mining.pool.host", Defaults.POOL_HOST).trim();
            s.poolPort = intValue(p, "mining.pool.port", Defaults.POOL_PORT);
            s.poolTls = Boolean.parseBoolean(p.getProperty("mining.pool.tls", "false"));
            s.mineOnlyWhenIdle = Boolean.parseBoolean(p.getProperty("mining.idle.only", "false"));
            s.mineOnlyOnPower = Boolean.parseBoolean(p.getProperty("mining.power.only", "true"));
            s.miningWizardDone = Boolean.parseBoolean(p.getProperty("mining.wizard.done", "false"));
        } else if (network == Network.MAINNET) {
            // first run: the public node, with the app's own node as the fallback
            s.nodeMode = NodeMode.REMOTE;
            s.remoteHost = Defaults.REMOTE_NODE_HOST;
            s.remotePort = Defaults.REMOTE_NODE_PORT;
        }
        return s;
    }

    public void save() throws IOException {
        Properties p = new Properties();
        p.setProperty("node.mode", nodeMode == NodeMode.REMOTE ? "remote" : "local");
        p.setProperty("node.remote.host", remoteHost);
        p.setProperty("node.remote.port", Integer.toString(remotePort));
        p.setProperty("tor.enabled", Boolean.toString(useTor));
        p.setProperty("tor.host", torHost);
        p.setProperty("tor.port", Integer.toString(torPort));
        p.setProperty("lock.minutes", Integer.toString(lockMinutes));
        p.setProperty("wallet.last", lastWallet);
        p.setProperty("mining.mode", miningMode == MiningMode.SOLO ? "solo" : "pool");
        p.setProperty("mining.threads", Integer.toString(miningThreads));
        p.setProperty("mining.pool.host", poolHost);
        p.setProperty("mining.pool.port", Integer.toString(poolPort));
        p.setProperty("mining.pool.tls", Boolean.toString(poolTls));
        p.setProperty("mining.idle.only", Boolean.toString(mineOnlyWhenIdle));
        p.setProperty("mining.power.only", Boolean.toString(mineOnlyOnPower));
        p.setProperty("mining.wizard.done", Boolean.toString(miningWizardDone));
        AppDirs.createPrivateDir(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) {
            p.store(out, "VEY Wallet settings");
        }
    }

    public Network network() {
        return network;
    }

    /** host:port of the node the wallet service connects to. */
    public String nodeAddress() {
        if (usingOwnNodeAsFallback) return "127.0.0.1:" + localPort();
        if (nodeMode == NodeMode.REMOTE && !remoteHost.isBlank()) return remoteHost + ":" + remotePort;
        return "127.0.0.1:" + localPort();
    }

    public int localPort() {
        String override = System.getProperty("vey.localNodePort");
        return override != null ? Integer.parseInt(override) : network.defaultNodePort;
    }

    public boolean nodeIsLocal() {
        return usingOwnNodeAsFallback || nodeMode == NodeMode.LOCAL || remoteHost.isBlank() || isLoopback(remoteHost);
    }

    /** The SOCKS proxy for the node connection, or null. A node on this computer is never reached through Tor. */
    public String proxyAddress() {
        return useTor && !nodeIsLocal() ? torHost + ":" + torPort : null;
    }

    /** Checks what the user typed. Returns a message for the first problem, or null. */
    public String validate() {
        if (nodeMode == NodeMode.REMOTE) {
            if (remoteHost.isBlank()) return "Enter the address of the node.";
            if (!remoteHost.matches("[A-Za-z0-9.\\-]{1,253}")) return "The node address must be a host name or IP address, without http:// or a port.";
            if (remotePort < 1 || remotePort > 65535) return "The node port must be between 1 and 65535.";
            if (remoteHost.endsWith(".onion") && !useTor) return "An .onion node needs the Tor option switched on.";
        }
        if (useTor) {
            if (!isLoopback(torHost)) return "The Tor SOCKS address must be on this computer (127.0.0.1).";
            if (torPort < 1 || torPort > 65535) return "The Tor SOCKS port must be between 1 and 65535.";
        }
        if (poolHost.isBlank() || !poolHost.matches("[A-Za-z0-9.\\-]{1,253}")) return "The pool address must be a host name or IP address, without stratum+tcp:// or a port.";
        if (poolPort < 1 || poolPort > 65535) return "The pool port must be between 1 and 65535.";
        if (lockMinutes < 0 || lockMinutes > 1440) return "The lock time must be between 0 and 1440 minutes.";
        return null;
    }

    /** Logical processors on this computer: the most mining threads that make sense. */
    public static int logicalCores() {
        return Math.max(1, Runtime.getRuntime().availableProcessors());
    }

    /** Half of the logical cores (at least 1): fast enough to matter, gentle enough to keep the PC cool and usable. */
    public static int defaultThreads() {
        return Math.max(1, logicalCores() / 2);
    }

    /** The thread count to use: the saved choice, or the default, never above the number of logical cores. */
    public int effectiveThreads() {
        int n = miningThreads > 0 ? miningThreads : defaultThreads();
        return Math.min(Math.max(1, n), logicalCores());
    }

    public static boolean isLoopback(String host) {
        return host.equals("localhost") || host.equals("127.0.0.1") || host.equals("::1") || host.startsWith("127.");
    }

    private static int intValue(Properties p, String key, int fallback) {
        try {
            return Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
