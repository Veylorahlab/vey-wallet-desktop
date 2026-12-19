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

import java.time.Duration;
import java.util.Locale;

/** Text for the numbers on the Mining screen. */
public final class Format {

    private Format() {
    }

    /** "812 H/s", "12.4 kH/s", "1.20 MH/s". */
    public static String hashrate(double hashesPerSecond) {
        if (hashesPerSecond < 0 || Double.isNaN(hashesPerSecond)) return "—";
        if (hashesPerSecond < 1000) return String.format(Locale.ROOT, "%.0f H/s", hashesPerSecond);
        if (hashesPerSecond < 1_000_000) return String.format(Locale.ROOT, "%.2f kH/s", hashesPerSecond / 1000);
        return String.format(Locale.ROOT, "%.2f MH/s", hashesPerSecond / 1_000_000);
    }

    /** "00:05:12", or "2 d 03:10:00" for long runs. */
    public static String uptime(Duration d) {
        long s = Math.max(0, d.getSeconds());
        long days = s / 86400;
        String clock = String.format(Locale.ROOT, "%02d:%02d:%02d", (s % 86400) / 3600, (s % 3600) / 60, s % 60);
        return days > 0 ? days + " d " + clock : clock;
    }

    /** A rough span in words for an average waiting time: "about 3 hours", "about 12 days", "more than a year". */
    public static String roughSpan(double seconds) {
        if (seconds < 0 || Double.isNaN(seconds) || Double.isInfinite(seconds)) return "unknown";
        if (seconds < 90) return "about " + Math.max(1, Math.round(seconds)) + " seconds";
        double minutes = seconds / 60;
        if (minutes < 90) return "about " + Math.round(minutes) + " minutes";
        double hours = minutes / 60;
        if (hours < 36) return "about " + Math.round(hours) + " hours";
        double days = hours / 24;
        if (days < 60) return "about " + Math.round(days) + " days";
        double months = days / 30.4;
        if (months < 24) return "about " + Math.round(months) + " months";
        return "more than " + (long) (days / 365) + " years";
    }

    /** "1.23 M" for large numbers such as difficulty. */
    public static String compact(long n) {
        if (n < 10_000) return Long.toString(n);
        if (n < 1_000_000) return String.format(Locale.ROOT, "%.1f k", n / 1000.0);
        if (n < 1_000_000_000L) return String.format(Locale.ROOT, "%.2f M", n / 1_000_000.0);
        return String.format(Locale.ROOT, "%.2f G", n / 1_000_000_000.0);
    }
}
