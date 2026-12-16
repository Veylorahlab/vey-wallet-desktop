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

import java.math.BigInteger;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * The {@code veylorah:} payment URI: {@code veylorah:<address>?tx_amount=<VEY>&recipient_name=..&tx_description=..}.
 * Same form the wallet RPC's make_uri produces.
 */
public final class PaymentUri {

    public static final String SCHEME = "veylorah:";

    public final String address;
    public final BigInteger amount; // null when the URI carries none
    public final String recipientName;
    public final String description;

    public PaymentUri(String address, BigInteger amount, String recipientName, String description) {
        this.address = address;
        this.amount = amount;
        this.recipientName = recipientName == null ? "" : recipientName;
        this.description = description == null ? "" : description;
    }

    public static boolean looksLikeUri(String text) {
        return text != null && text.trim().regionMatches(true, 0, SCHEME, 0, SCHEME.length());
    }

    public String format() {
        StringBuilder sb = new StringBuilder(SCHEME).append(address);
        char separator = '?';
        if (amount != null && amount.signum() > 0) {
            sb.append(separator).append("tx_amount=").append(Amounts.formatFixed(amount));
            separator = '&';
        }
        if (!recipientName.isEmpty()) {
            sb.append(separator).append("recipient_name=").append(encode(recipientName));
            separator = '&';
        }
        if (!description.isEmpty()) {
            sb.append(separator).append("tx_description=").append(encode(description));
        }
        return sb.toString();
    }

    public static PaymentUri parse(String text) {
        if (!looksLikeUri(text)) throw new IllegalArgumentException("Not a veylorah: payment link.");
        String rest = text.trim().substring(SCHEME.length());
        while (rest.startsWith("/")) rest = rest.substring(1);
        String address = rest;
        String query = "";
        int q = rest.indexOf('?');
        if (q >= 0) {
            address = rest.substring(0, q);
            query = rest.substring(q + 1);
        }
        if (!address.matches("[1-9A-HJ-NP-Za-km-z]{90,200}")) {
            throw new IllegalArgumentException("The payment link does not contain a valid address.");
        }
        BigInteger amount = null;
        String name = "";
        String description = "";
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String key = pair.substring(0, eq);
            String value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            switch (key) {
                case "tx_amount":
                    amount = Amounts.parse(value);
                    break;
                case "recipient_name":
                    name = value;
                    break;
                case "tx_description":
                    description = value;
                    break;
                default:
                    break;
            }
        }
        return new PaymentUri(address, amount, name, description);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
