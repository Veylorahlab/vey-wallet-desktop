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

import org.veylorah.wallet.core.AppDirs;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

/** What the "only when idle" and "only on mains power" options look at. Both answers can be "cannot tell". */
public interface SystemConditions {

    /** TRUE on mains power (or no battery), FALSE on battery, null when this computer cannot tell. */
    Boolean onMainsPower();

    /** Seconds since the last keyboard or mouse use, or -1 when this computer cannot tell. */
    long idleSeconds();

    /** The real thing for this computer. */
    static SystemConditions system() {
        return new Detector();
    }

    /** Best-effort detection with each system's own tools. Anything that fails reads as "cannot tell". */
    final class Detector implements SystemConditions {

        private static final String WIN_IDLE = "Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; "
                + "public static class VeyIdle { [StructLayout(LayoutKind.Sequential)] struct LII { public uint cbSize; public uint dwTime; } "
                + "[DllImport(\"user32.dll\")] static extern bool GetLastInputInfo(ref LII p); "
                + "public static uint Seconds() { LII l = new LII(); l.cbSize = (uint)Marshal.SizeOf(l); GetLastInputInfo(ref l); "
                + "return ((uint)Environment.TickCount - l.dwTime) / 1000; } }'; [VeyIdle]::Seconds()";
        private static final String WIN_POWER = "$b = Get-CimInstance Win32_Battery -ErrorAction SilentlyContinue; "
                + "if ($b -and $b.BatteryStatus -eq 1) { 'battery' } else { 'mains' }";

        @Override
        public Boolean onMainsPower() {
            try {
                if (AppDirs.isWindows()) {
                    String out = run("powershell", "-NoProfile", "-NonInteractive", "-Command", WIN_POWER);
                    return out == null ? null : !out.contains("battery");
                }
                if (AppDirs.isMac()) {
                    String out = run("pmset", "-g", "batt");
                    if (out == null) return null;
                    return !out.contains("Battery Power");
                }
                return linuxMains();
            } catch (RuntimeException e) {
                return null;
            }
        }

        @Override
        public long idleSeconds() {
            try {
                if (AppDirs.isWindows()) {
                    String out = run("powershell", "-NoProfile", "-NonInteractive", "-Command", WIN_IDLE);
                    return out == null ? -1 : Long.parseLong(out.trim());
                }
                if (AppDirs.isMac()) {
                    String out = run("ioreg", "-c", "IOHIDSystem");
                    if (out == null) return -1;
                    for (String line : out.split("\n")) {
                        int i = line.indexOf("\"HIDIdleTime\" = ");
                        if (i >= 0) return Long.parseLong(line.substring(i + 16).trim()) / 1_000_000_000L;
                    }
                    return -1;
                }
                String ms = run("xprintidle");
                if (ms != null && !ms.isBlank()) return Long.parseLong(ms.trim()) / 1000;
                return -1;
            } catch (RuntimeException e) {
                return -1;
            }
        }

        private static Boolean linuxMains() {
            Path root = Paths.get("/sys/class/power_supply");
            if (!Files.isDirectory(root)) return null;
            boolean battery = false;
            boolean discharging = false;
            boolean mainsOnline = false;
            try (DirectoryStream<Path> supplies = Files.newDirectoryStream(root)) {
                for (Path p : supplies) {
                    String type = read(p.resolve("type"));
                    if ("Battery".equals(type)) {
                        battery = true;
                        if ("Discharging".equals(read(p.resolve("status")))) discharging = true;
                    } else if ("Mains".equals(type) && "1".equals(read(p.resolve("online")))) {
                        mainsOnline = true;
                    }
                }
            } catch (IOException e) {
                return null;
            }
            if (!battery) return Boolean.TRUE;
            return mainsOnline || !discharging;
        }

        private static String read(Path file) {
            try {
                return Files.readString(file).trim();
            } catch (IOException e) {
                return "";
            }
        }

        private static String run(String... command) {
            try {
                Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
                String out;
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line).append('\n');
                    out = sb.toString();
                }
                if (!p.waitFor(20, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    return null;
                }
                return p.exitValue() == 0 ? out : null;
            } catch (IOException e) {
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
    }
}
