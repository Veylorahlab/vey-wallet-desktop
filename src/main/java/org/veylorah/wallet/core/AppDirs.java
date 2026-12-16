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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Locale;

/** Where the wallet keeps its files. */
public final class AppDirs {

    public static final String APP_NAME = "VEY Wallet";

    private AppDirs() {
    }

    public static boolean isWindows() {
        return osName().contains("win");
    }

    public static boolean isMac() {
        return osName().contains("mac");
    }

    private static String osName() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    }

    /** Base data folder: the {@code vey.dataDir} property or VEY_WALLET_DATA if set, else the usual per-user place. */
    public static Path baseDir() {
        String override = System.getProperty("vey.dataDir", System.getenv("VEY_WALLET_DATA"));
        if (override != null && !override.isBlank()) return Paths.get(override).toAbsolutePath();
        String home = System.getProperty("user.home");
        if (isWindows()) {
            String appData = System.getenv("APPDATA");
            return appData != null ? Paths.get(appData, APP_NAME) : Paths.get(home, "AppData", "Roaming", APP_NAME);
        }
        if (isMac()) return Paths.get(home, "Library", "Application Support", APP_NAME);
        String xdg = System.getenv("XDG_DATA_HOME");
        return xdg != null && !xdg.isBlank() ? Paths.get(xdg, "vey-wallet") : Paths.get(home, ".local", "share", "vey-wallet");
    }

    public static Path networkDir(Network network) {
        return baseDir().resolve(network.name().toLowerCase(Locale.ROOT));
    }

    public static Path walletDir(Network network) {
        return networkDir(network).resolve("wallets");
    }

    /** Creates a folder only its owner can read (where the file system has POSIX permissions). */
    public static Path createPrivateDir(Path dir) throws IOException {
        Files.createDirectories(dir);
        try {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        } catch (UnsupportedOperationException ignored) {
            // Windows: the profile folder is already per user
        }
        return dir;
    }
}
