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

package org.veylorah.wallet.rpc;

import org.veylorah.wallet.core.AppDirs;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Finds the veylorah-wallet-rpc program. A packaged app carries it in a {@code walletbin} folder next to the app's
 * jar, and the SHA-256 of every file in that folder is compiled into the app (resource {@code walletbin.sha256}), so a
 * replaced program is refused. Developers and tests point at their own build with the {@code vey.walletRpc} property
 * or the VEY_WALLET_RPC environment variable; that one is not checked.
 */
public final class WalletBinary {

    public static final String PROGRAM = "veylorah-wallet-rpc";
    private static final String PIN_RESOURCE = "/org/veylorah/wallet/walletbin.sha256";

    private WalletBinary() {
    }

    public static final String NODE_PROGRAM = "veylorahd";
    public static final String MINER_PROGRAM = "xmrig";

    private static volatile boolean pinsVerified;

    public static Path locate() throws IOException {
        return locateProgram(PROGRAM, "vey.walletRpc", "VEY_WALLET_RPC", "wallet service", "");
    }

    /** The node, veylorahd. Override: {@code vey.node} property or VEY_NODE. */
    public static Path locateNode() throws IOException {
        return locateProgram(NODE_PROGRAM, "vey.node", "VEY_NODE", "node", "");
    }

    /** XMRig, kept as a separate program in the {@code miner} folder. Override: {@code vey.miner} or VEY_MINER. */
    public static Path locateMiner() throws IOException {
        return locateProgram(MINER_PROGRAM, "vey.miner", "VEY_MINER", "miner", "miner/");
    }

    /** The licence and source notice that travel with the miner, or null. */
    public static Path minerNotice(Path miner) {
        Path dir = miner.getParent();
        Path licence = dir == null ? null : dir.resolve("LICENSE");
        return licence != null && Files.isRegularFile(licence) ? licence : null;
    }

    private static Path locateProgram(String name, String property, String envName, String what, String subDir) throws IOException {
        String override = System.getProperty(property, System.getenv(envName));
        if (override != null && !override.isBlank()) {
            Path path = Paths.get(override);
            if (!Files.isRegularFile(path)) throw new IOException("No " + what + " program at " + path);
            return path;
        }
        Path dir = bundledDir();
        if (dir == null || !Files.isDirectory(dir)) {
            throw new IOException("This build has no " + what + " program (" + name + "). "
                    + "Install a packaged release, or set " + envName + " to the program's path.");
        }
        String exe = AppDirs.isWindows() ? name + ".exe" : name;
        Path program = null;
        for (String candidate : new String[]{subDir + "bin/" + exe, subDir + exe}) {
            if (Files.isRegularFile(dir.resolve(candidate))) {
                program = dir.resolve(candidate);
                break;
            }
        }
        if (program == null) throw new IOException("The " + what + " program is missing from " + dir);
        if (!pinsVerified) {
            verifyPins(dir);
            pinsVerified = true;
        }
        return program;
    }

    /** The {@code walletbin} folder beside the jar this class was loaded from, or null when run from class files. */
    static Path bundledDir() {
        try {
            Path location = Paths.get(WalletBinary.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path base = Files.isRegularFile(location) ? location.getParent() : location;
            return base == null ? null : base.resolve("walletbin");
        } catch (URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    static Map<String, String> readPins() throws IOException {
        Map<String, String> pins = new LinkedHashMap<>();
        try (InputStream in = WalletBinary.class.getResourceAsStream(PIN_RESOURCE)) {
            if (in == null) return pins;
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\\s+", 2);
                if (parts.length == 2 && parts[0].matches("[0-9a-f]{64}")) pins.put(parts[1].replace("*", ""), parts[0]);
            }
        }
        return pins;
    }

    static void verifyPins(Path dir) throws IOException {
        Map<String, String> pins = readPins();
        if (pins.isEmpty()) throw new IOException("This build carries no checksums for its wallet service program.");
        for (Map.Entry<String, String> pin : pins.entrySet()) {
            Path file = dir.resolve(pin.getKey()).normalize();
            if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
                throw new IOException("A file of the wallet service is missing: " + pin.getKey());
            }
            if (!sha256(file).equals(pin.getValue())) {
                throw new IOException("A file of the wallet service was changed and is refused: " + pin.getKey());
            }
        }
    }

    public static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) > 0) digest.update(buffer, 0, n);
            return DigestAuth.hex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
