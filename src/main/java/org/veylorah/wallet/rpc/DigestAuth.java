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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTTP digest authentication (RFC 2617, MD5 with qop=auth) as veylorah-wallet-rpc asks for it. The JDK's HTTP client
 * has no digest support of its own.
 */
final class DigestAuth {

    private static final Pattern PARAM = Pattern.compile("(\\w+)=(?:\"([^\"]*)\"|([^,\\s]*))");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String user;
    private final String password;
    private String realm;
    private String nonce;
    private String opaque;
    private int nonceCount;

    DigestAuth(String user, String password) {
        this.user = user;
        this.password = password;
    }

    /** Takes the server's challenge from the WWW-Authenticate headers of a 401 answer. False if none is usable. */
    synchronized boolean acceptChallenge(List<String> headers) {
        for (String header : headers) {
            if (!header.regionMatches(true, 0, "Digest", 0, 6)) continue;
            Map<String, String> params = new HashMap<>();
            Matcher m = PARAM.matcher(header.substring(6));
            while (m.find()) params.put(m.group(1).toLowerCase(Locale.ROOT), m.group(2) != null ? m.group(2) : m.group(3));
            String algorithm = params.getOrDefault("algorithm", "MD5");
            if (!"MD5".equalsIgnoreCase(algorithm)) continue;
            if (!params.containsKey("nonce") || !params.containsKey("realm")) continue;
            realm = params.get("realm");
            nonce = params.get("nonce");
            opaque = params.get("opaque");
            nonceCount = 0;
            return true;
        }
        return false;
    }

    /** The Authorization header for one request, or null before a challenge was seen. */
    synchronized String authorization(String method, String uri) {
        if (nonce == null) return null;
        nonceCount++;
        String nc = String.format("%08x", nonceCount);
        byte[] random = new byte[12];
        RANDOM.nextBytes(random);
        String cnonce = hex(random);
        String ha1 = md5(user + ":" + realm + ":" + password);
        String ha2 = md5(method + ":" + uri);
        String response = md5(ha1 + ":" + nonce + ":" + nc + ":" + cnonce + ":auth:" + ha2);
        StringBuilder sb = new StringBuilder("Digest ");
        sb.append("username=\"").append(user).append("\", realm=\"").append(realm).append("\", nonce=\"").append(nonce)
                .append("\", uri=\"").append(uri).append("\", algorithm=MD5, qop=auth, nc=").append(nc)
                .append(", cnonce=\"").append(cnonce).append("\", response=\"").append(response).append('"');
        if (opaque != null) sb.append(", opaque=\"").append(opaque).append('"');
        return sb.toString();
    }

    static String md5(String text) {
        try {
            return hex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
