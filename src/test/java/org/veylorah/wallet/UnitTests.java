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

package org.veylorah.wallet;

import io.nayuki.qrcodegen.QrCode;
import org.veylorah.wallet.core.Amounts;
import org.veylorah.wallet.core.Json;
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.core.PaymentUri;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.core.WalletService;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.veylorah.wallet.Checks.equal;
import static org.veylorah.wallet.Checks.fails;
import static org.veylorah.wallet.Checks.isTrue;
import static org.veylorah.wallet.Checks.test;

public final class UnitTests {

    private static final String ADDRESS = "MKBPkZoTeM7URoHaqW4fEzTptWK9tnS7KJbmwWJXVYzE2t1s5dJuRQAbusDrf5gCFk9Jr1ijEshGF6Gk51Xr8SdxGGn8X6S";

    public static void main(String[] args) {
        Checks.main(UnitTests::run);
    }

    private static void run() {
        System.out.println("Unit tests");
        MiningTests.run();

        test("amounts: parse", () -> {
            equal(new BigInteger("1500000000000"), Amounts.parse("1.5"));
            equal(BigInteger.ONE, Amounts.parse("0.000000000001"));
            equal(new BigInteger("250000000000"), Amounts.parse("0,25"));
            equal(new BigInteger("3000000000000"), Amounts.parse(" 3 "));
            equal(new BigInteger("1000000000000"), Amounts.parse("1.0000000000000"));
        });
        test("amounts: refuse bad input", () -> {
            for (String bad : new String[]{"", ".", "abc", "-1", "1e3", "0", "0.0000000000001", "1.2.3", "99999999999999999999"}) {
                fails(IllegalArgumentException.class, () -> Amounts.parse(bad));
            }
        });
        test("amounts: format", () -> {
            equal("1.50", Amounts.format(new BigInteger("1500000000000")));
            equal("0.000000000001", Amounts.format(BigInteger.ONE));
            equal("28.007882693717", Amounts.format(new BigInteger("28007882693717")));
            equal("0.00", Amounts.format(BigInteger.ZERO));
            equal("18446744.073709551615", Amounts.format(new BigInteger("18446744073709551615")));
            equal("1.500000000000", Amounts.formatFixed(new BigInteger("1500000000000")));
        });

        test("json: round trip", () -> {
            Map<String, Object> parsed = Json.parseObject("{\"a\":[1,2.5,\"x\\n\\u0041\"],\"b\":{\"c\":true,\"d\":null},\"big\":18446744073709551615}");
            equal(List.of(1L, 2.5, "x\nA"), parsed.get("a"));
            equal(Boolean.TRUE, Json.object(parsed.get("b")).get("c"));
            equal(new BigInteger("18446744073709551615"), Json.bigInteger(parsed, "big"));
            equal(parsed, Json.parseObject(Json.write(parsed)));
            equal("{\"q\":\"\\\"\\\\\"}", Json.write(Map.of("q", "\"\\")));
        });
        test("json: refuse malformed", () -> {
            for (String bad : new String[]{"", "{", "{\"a\":}", "[1,]", "{\"a\":1}x", "\"abc", "{a:1}", "tru"}) {
                fails(IllegalArgumentException.class, () -> Json.parse(bad));
            }
        });

        test("payment link: format and parse", () -> {
            PaymentUri uri = new PaymentUri(ADDRESS, new BigInteger("1500000000000"), "Bob", "test note");
            String text = uri.format();
            equal("veylorah:" + ADDRESS + "?tx_amount=1.500000000000&recipient_name=Bob&tx_description=test%20note", text);
            PaymentUri back = PaymentUri.parse(text);
            equal(ADDRESS, back.address);
            equal(uri.amount, back.amount);
            equal("Bob", back.recipientName);
            equal("test note", back.description);
            equal("veylorah:" + ADDRESS, new PaymentUri(ADDRESS, null, "", "").format());
            equal(null, PaymentUri.parse("veylorah:" + ADDRESS).amount);
        });
        test("payment link: refuse others", () -> {
            fails(IllegalArgumentException.class, () -> PaymentUri.parse("bitcoin:" + ADDRESS));
            fails(IllegalArgumentException.class, () -> PaymentUri.parse("veylorah:short"));
            fails(IllegalArgumentException.class, () -> PaymentUri.parse("veylorah:" + ADDRESS + "?tx_amount=abc"));
            isTrue(!PaymentUri.looksLikeUri(ADDRESS), "a bare address is not a link");
        });

        test("settings: validation and node address", () -> {
            Path dir = Files.createTempDirectory("vey-settings");
            Settings s = new Settings(dir.resolve("settings.properties"), Network.MAINNET);
            equal("127.0.0.1:58081", s.nodeAddress());
            equal(null, s.validate());
            equal(null, s.proxyAddress());
            s.nodeMode = Settings.NodeMode.REMOTE;
            isTrue(s.validate() != null, "a remote node needs an address");
            s.remoteHost = "http://node.example";
            isTrue(s.validate() != null, "no URL as host");
            s.remoteHost = "abcdefghijklmnop.onion";
            isTrue(s.validate() != null, "onion needs Tor");
            s.useTor = true;
            equal(null, s.validate());
            equal("127.0.0.1:9050", s.proxyAddress());
            equal("abcdefghijklmnop.onion:58081", s.nodeAddress());
            s.torHost = "10.0.0.5";
            isTrue(s.validate() != null, "Tor proxy must be local");
            s.torHost = "127.0.0.1";
            s.remoteHost = "127.0.0.1";
            equal(null, s.proxyAddress());
            s.save();
            isTrue(Files.readString(dir.resolve("settings.properties")).contains("tor.enabled=true"), "saved");
            equal(48081, new Settings(dir.resolve("x"), Network.TESTNET).remotePort);
        });

        test("wallet names and passwords", () -> {
            equal("my-wallet_1", WalletService.checkName("my-wallet_1"));
            for (String bad : new String[]{"", "a b", "../x", "a/b", "x".repeat(33), "a.keys"}) {
                fails(IllegalArgumentException.class, () -> WalletService.checkName(bad));
            }
            fails(IllegalArgumentException.class, () -> WalletService.checkNewPassword("short"));
            WalletService.checkNewPassword("twelve chars");
        });

        test("qr code: encodes a payment link", () -> {
            QrCode qr = QrCode.encodeText("veylorah:" + ADDRESS + "?tx_amount=1.500000000000", QrCode.Ecc.MEDIUM);
            isTrue(qr.size >= 41, "a long link needs a larger code");
            isTrue(qr.getModule(0, 0) && !qr.getModule(7, 7), "finder pattern in the corner");
        });

    }
}
