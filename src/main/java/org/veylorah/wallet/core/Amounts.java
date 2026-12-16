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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** VEY amounts. One VEY is 10^12 atomic units; the wallet RPC speaks atomic units. */
public final class Amounts {

    public static final int DECIMALS = 12;
    public static final String TICKER = "VEY";
    private static final BigDecimal UNIT = BigDecimal.TEN.pow(DECIMALS);
    private static final BigInteger MAX = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);

    private Amounts() {
    }

    /** Parses what a person typed ("1.5", "0,25"). Throws if it is not a positive amount with at most 12 decimals. */
    public static BigInteger parse(String text) {
        if (text == null) throw new IllegalArgumentException("Enter an amount.");
        String cleaned = text.trim().replace(" ", "");
        if (cleaned.indexOf(',') >= 0 && cleaned.indexOf('.') < 0) cleaned = cleaned.replace(',', '.');
        if (!cleaned.matches("[0-9]*\\.?[0-9]*") || cleaned.isEmpty() || cleaned.equals(".")) {
            throw new IllegalArgumentException("Enter the amount as a number, for example 1.5");
        }
        BigDecimal value = new BigDecimal(cleaned);
        if (value.scale() > DECIMALS && value.stripTrailingZeros().scale() > DECIMALS) {
            throw new IllegalArgumentException("VEY has at most " + DECIMALS + " decimal places.");
        }
        BigInteger atomic = value.multiply(UNIT).setScale(0, RoundingMode.UNNECESSARY).toBigIntegerExact();
        if (atomic.signum() <= 0) throw new IllegalArgumentException("The amount must be more than zero.");
        if (atomic.compareTo(MAX) > 0) throw new IllegalArgumentException("The amount is too large.");
        return atomic;
    }

    /** Full precision without trailing zeros, at least two decimals: "1.50", "0.000000000001". */
    public static String format(BigInteger atomic) {
        BigDecimal value = new BigDecimal(atomic).divide(UNIT);
        String plain = value.stripTrailingZeros().toPlainString();
        int dot = plain.indexOf('.');
        if (dot < 0) return plain + ".00";
        if (plain.length() - dot - 1 < 2) return plain + "0";
        return plain;
    }

    public static String formatWithTicker(BigInteger atomic) {
        return format(atomic) + " " + TICKER;
    }

    /** Fixed 12 decimals, as the payment URI carries it. */
    public static String formatFixed(BigInteger atomic) {
        return new BigDecimal(atomic).divide(UNIT).setScale(DECIMALS, RoundingMode.UNNECESSARY).toPlainString();
    }
}
