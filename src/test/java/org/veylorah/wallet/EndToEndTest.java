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

import org.veylorah.wallet.core.Amounts;
import org.veylorah.wallet.core.AppDirs;
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.core.PaymentUri;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.core.WalletService;
import org.veylorah.wallet.rpc.RpcException;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.veylorah.wallet.Checks.equal;
import static org.veylorah.wallet.Checks.fails;
import static org.veylorah.wallet.Checks.isTrue;
import static org.veylorah.wallet.Checks.test;

/**
 * Wallet test on a private testnet: create, mine, receive, send, history, address book, lock, restore.
 *
 * VEY_BIN_DIR must hold veylorahd and veylorah-wallet-rpc of the release under test. On testnet FCMP++ (v17) starts
 * at block 2100 and is the only transaction type from 2120 (v18); the chain is mined past that before any payment,
 * so every payment here is an FCMP++ transaction. Set VEY_E2E_HEIGHT to mine to another height.
 */
public final class EndToEndTest {

    private static final String PASSWORD_A = "test-password-alpha";
    private static final String PASSWORD_B = "test-password-bravo";

    public static void main(String[] args) {
        Checks.main(EndToEndTest::runAll);
    }

    private static void runAll() throws Exception {
        String binDir = System.getenv("VEY_BIN_DIR");
        if (binDir == null || binDir.isBlank()) {
            System.out.println("VEY_BIN_DIR is not set: end-to-end test skipped.");
            return;
        }
        String exe = AppDirs.isWindows() ? ".exe" : "";
        Path node = Paths.get(binDir, "veylorahd" + exe);
        Path walletRpc = Paths.get(binDir, "veylorah-wallet-rpc" + exe);
        long forkHeight = Long.parseLong(System.getenv().getOrDefault("VEY_E2E_HEIGHT", "2200"));
        Path work = Files.createTempDirectory("vey-e2e");
        System.setProperty("vey.dataDir", work.resolve("data").toString());
        System.setProperty("vey.walletRpc", walletRpc.toString());
        System.out.println("End-to-end test, node " + node + ", work folder " + work);

        Files.createDirectories(work.resolve("node"));
        try (TestNode testNode = new TestNode(node, work.resolve("node"))) {
            System.setProperty("vey.localNodePort", Integer.toString(testNode.rpcPort));
            Settings settings = Settings.load(Network.TESTNET);
            WalletService wallet = new WalletService(settings);
            try {
                run(wallet, testNode, forkHeight);
            } finally {
                wallet.shutdown();
            }
        }
        try (Stream<Path> files = Files.walk(work)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private static void run(WalletService wallet, TestNode node, long forkHeight) {
        String[] seedA = new String[1];
        String[] seedB = new String[1];
        String[] addressA = new String[1];
        String[] addressB = new String[1];
        String[] subaddressB = new String[1];
        BigInteger five = Amounts.parse("5");
        BigInteger two = Amounts.parse("2.25");

        test("create wallet A, seed of 25 words", () -> {
            seedA[0] = wallet.create("alpha", PASSWORD_A);
            equal(25, seedA[0].trim().split("\\s+").length);
            equal(seedA[0], wallet.seed());
            addressA[0] = wallet.addresses().get(0).address();
            isTrue(wallet.isValidAddress(addressA[0]), "own address is valid");
            isTrue(!wallet.isValidAddress("not-an-address"), "nonsense is not an address");
            equal(List.of("alpha"), wallet.walletNames());
        });

        test("mine to wallet A past the FCMP++ switch (block " + forkHeight + ")", () -> {
            node.mineTo(forkHeight, addressA[0]);
            WalletBackend.Status status = wallet.refresh();
            isTrue(status.connected(), "connected: " + status.message());
            isTrue(status.height() >= forkHeight, "wallet height " + status.height());
            isTrue(status.unlocked().compareTo(Amounts.parse("100")) > 0, "mined coins are spendable: " + status.unlocked());
            isTrue(status.pending().signum() > 0, "the newest rewards are still locked");
            List<WalletBackend.TxRecord> history = wallet.history();
            isTrue(history.size() >= forkHeight - 5, "one mining reward per block: " + history.size());
            equal("block", history.get(0).type());
        });

        test("create wallet B with a receive subaddress and payment link", () -> {
            seedB[0] = wallet.create("bravo", PASSWORD_B);
            isTrue(!seedB[0].equals(seedA[0]), "each wallet has its own seed");
            addressB[0] = wallet.addresses().get(0).address();
            WalletBackend.AddressEntry sub = wallet.newAddress("shop");
            subaddressB[0] = sub.address();
            equal(1, sub.index());
            equal(2, wallet.addresses().size());
            equal("shop", wallet.addresses().get(1).label());
            isTrue(wallet.isValidAddress(subaddressB[0]), "subaddress is valid");
            PaymentUri uri = PaymentUri.parse(new PaymentUri(subaddressB[0], two, "Bravo", "invoice 7").format());
            equal(subaddressB[0], uri.address);
            equal(two, uri.amount);
            equal(BigInteger.ZERO, wallet.refresh().balance());
        });

        test("lock: a wrong password does not open wallet A", () -> {
            wallet.lock();
            isTrue(!wallet.isOpen(), "locked");
            fails(RpcException.class, () -> wallet.open("alpha", "wrong-password-1"));
            isTrue(!wallet.isOpen(), "still locked");
            wallet.open("alpha", PASSWORD_A);
            isTrue(wallet.checkPassword(PASSWORD_A) && !wallet.checkPassword(PASSWORD_B), "password check");
        });

        test("send 5 VEY from A to B: fee shown first, nothing sent before confirming", () -> {
            wallet.refresh();
            WalletBackend.PendingSend pending = wallet.prepareSend(addressB[0], five, 0);
            equal(five, pending.amount());
            isTrue(pending.fee().signum() > 0 && pending.fee().compareTo(Amounts.parse("1")) < 0, "fee " + pending.fee());
            isTrue(wallet.history().stream().noneMatch(t -> t.txid().equals(pending.txids().get(0))), "not sent yet");
            List<String> sent = wallet.confirmSend(pending, "first payment");
            equal(pending.txids(), sent);
            WalletBackend.TxRecord out = wallet.history().stream().filter(t -> t.txid().equals(sent.get(0))).findFirst().orElseThrow();
            equal("pending", out.type());
            equal(five, out.amount());
            equal(pending.fee(), out.fee());
            equal("first payment", out.note());
        });

        test("send 2.25 VEY to B's subaddress from its payment link", () -> {
            PaymentUri uri = PaymentUri.parse(new PaymentUri(subaddressB[0], two, "Bravo", "invoice 7").format());
            WalletBackend.PendingSend pending = wallet.prepareSend(uri.address, uri.amount, 0);
            wallet.confirmSend(pending, uri.description);
        });

        test("refuse a bad address and an amount above the balance", () -> {
            fails(IllegalArgumentException.class, () -> wallet.prepareSend("abc", five, 0));
            fails(RpcException.class, () -> wallet.prepareSend(addressB[0], Amounts.parse("9000000"), 0));
        });

        test("address book: add, list, delete", () -> {
            wallet.addContact(addressB[0], "Bravo");
            List<WalletBackend.Contact> contacts = wallet.contacts();
            equal(1, contacts.size());
            equal("Bravo", contacts.get(0).name());
            equal(addressB[0], contacts.get(0).address());
            fails(IllegalArgumentException.class, () -> wallet.addContact("abc", "nobody"));
            wallet.deleteContact(contacts.get(0).index());
            equal(0, wallet.contacts().size());
            wallet.addContact(addressB[0], "Bravo");
        });

        test("payments confirm: A's history shows both as sent with fee and note", () -> {
            node.mineTo(node.height() + 12, addressA[0]);
            wallet.refresh();
            List<WalletBackend.TxRecord> outs = wallet.history().stream().filter(t -> t.type().equals("out")).toList();
            equal(2, outs.size());
            isTrue(outs.stream().allMatch(t -> t.confirmations() >= 10 && t.fee().signum() > 0), "confirmed with fee");
            isTrue(outs.stream().anyMatch(t -> t.note().equals("first payment")), "note kept");
            wallet.lock();
            wallet.open("alpha", PASSWORD_A);
            equal(1, wallet.contacts().size());
        });

        test("wallet B received 7.25 VEY, spendable after 10 confirmations", () -> {
            wallet.open("bravo", PASSWORD_B);
            WalletBackend.Status status = wallet.refresh();
            equal(five.add(two), status.balance());
            equal(five.add(two), status.unlocked());
            List<WalletBackend.TxRecord> history = wallet.history();
            equal(2, history.size());
            isTrue(history.stream().allMatch(t -> t.type().equals("in") && t.incoming()), "both incoming");
            isTrue(wallet.addresses().get(1).used(), "the subaddress is marked used");
        });

        test("wallet B sends 1 VEY back to A", () -> {
            WalletBackend.PendingSend pending = wallet.prepareSend(addressA[0], Amounts.parse("1"), 0);
            wallet.confirmSend(pending, "");
            node.mineTo(node.height() + 3, addressA[0]);
            WalletBackend.Status status = wallet.refresh();
            equal(five.add(two).subtract(Amounts.parse("1")).subtract(pending.fee()), status.balance());
            equal(3, wallet.history().size());
        });

        test("change password, then only the new one opens the wallet", () -> {
            fails(RpcException.class, () -> wallet.changePassword("wrong-password-1", "new-password-charlie"));
            wallet.changePassword(PASSWORD_B, "new-password-charlie");
            wallet.lock();
            fails(RpcException.class, () -> wallet.open("bravo", PASSWORD_B));
            wallet.open("bravo", "new-password-charlie");
        });

        test("restore wallet B from its seed: same address, balance and history", () -> {
            BigInteger balance = wallet.refresh().balance();
            wallet.restore("bravo-restored", "restored-password-1", seedB[0], 0);
            equal(addressB[0], wallet.addresses().get(0).address());
            WalletBackend.Status status = wallet.refresh();
            equal(balance, status.balance());
            isTrue(wallet.history().size() >= 2, "history found again from the chain");
            equal(List.of("alpha", "bravo", "bravo-restored"), wallet.walletNames());
        });

        test("the wallet service restarts and reopens the wallet", () -> {
            wallet.restart();
            isTrue(!wallet.isOpen(), "closed by the restart");
            wallet.open("alpha", PASSWORD_A);
            isTrue(wallet.refresh().connected(), "connected again");
        });
    }
}
