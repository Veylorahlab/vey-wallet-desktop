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

import org.veylorah.wallet.mining.NodeManager;
import org.veylorah.wallet.rpc.RpcException;
import org.veylorah.wallet.rpc.WalletRpcClient;
import org.veylorah.wallet.rpc.WalletRpcProcess;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The wallet, through a veylorah-wallet-rpc process this app starts (the way Cairnport's built-in wallet works). One
 * wallet is open at a time, account 0 only.
 */
public final class WalletService implements WalletBackend {

    private static final Duration LONG = Duration.ofMinutes(30);

    private final Settings settings;
    private final NodeManager ownNode;
    private WalletRpcProcess process;
    private String openName;
    private byte[] passwordSalt;
    private byte[] passwordHash;

    public WalletService(Settings settings) {
        this(settings, null);
    }

    /** {@code ownNode}: the node this app runs itself, or null when the node is managed outside the app (tests). */
    public WalletService(Settings settings, NodeManager ownNode) {
        this.settings = settings;
        this.ownNode = ownNode;
    }

    /**
     * Makes sure a node is there for the wallet: starts the app's own node when that is the choice, or when the remote
     * node cannot be reached. A problem here is not fatal: the wallet then shows "not connected".
     */
    private void prepareNode() {
        if (ownNode == null) return;
        settings.usingOwnNodeAsFallback = false;
        boolean own = settings.nodeMode == Settings.NodeMode.LOCAL || settings.remoteHost.isBlank();
        if (!own && !settings.nodeIsLocal() && settings.proxyAddress() == null
                && !NodeManager.canConnect(settings.remoteHost, settings.remotePort, Defaults.REMOTE_NODE_PROBE_SECONDS)) {
            settings.usingOwnNodeAsFallback = true;
            ownNode.log().note("The remote node " + settings.remoteHost + ":" + settings.remotePort
                    + " did not answer. Using your own node on this computer instead.");
            own = true;
        }
        if (own) {
            try {
                ownNode.ensureRunning();
            } catch (IOException e) {
                ownNode.log().note("Your own node could not be started: " + e.getMessage());
            }
        }
    }

    private synchronized WalletRpcClient rpc() {
        try {
            if (process == null || !process.isAlive()) {
                openName = null;
                prepareNode();
                process = WalletRpcProcess.start(settings);
            }
            return process.client();
        } catch (IOException e) {
            throw new RpcException(e.getMessage(), e);
        }
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Wallet files
    ///////////////////////////////////////////////////////////////////////////////////////////

    @Override
    public List<String> walletNames() {
        List<String> names = new ArrayList<>();
        Path dir = AppDirs.walletDir(settings.network());
        if (Files.isDirectory(dir)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.keys")) {
                for (Path p : stream) {
                    String file = p.getFileName().toString();
                    names.add(file.substring(0, file.length() - ".keys".length()));
                }
            } catch (IOException ignored) {
                // an unreadable folder shows as no wallets
            }
        }
        Collections.sort(names);
        return names;
    }

    public static String checkName(String name) {
        if (name == null || !name.matches("[A-Za-z0-9_\\-]{1,32}")) {
            throw new IllegalArgumentException("The wallet name may use letters, digits, - and _ (at most 32).");
        }
        return name;
    }

    public static void checkNewPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("The password needs at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
    }

    @Override
    public synchronized String create(String name, String password) {
        checkName(name);
        checkNewPassword(password);
        if (walletNames().contains(name)) throw new IllegalArgumentException("A wallet with this name already exists.");
        closeIfOpen();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("filename", name);
        params.put("password", password);
        params.put("language", "English");
        rpc().call("create_wallet", params);
        opened(name, password);
        return seed();
    }

    @Override
    public synchronized void restore(String name, String password, String seed, long restoreHeight) {
        checkName(name);
        checkNewPassword(password);
        if (walletNames().contains(name)) throw new IllegalArgumentException("A wallet with this name already exists.");
        closeIfOpen();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("filename", name);
        params.put("password", password);
        params.put("seed", seed.trim().replaceAll("\\s+", " "));
        params.put("restore_height", Math.max(0, restoreHeight));
        params.put("language", "English");
        rpc().call("restore_deterministic_wallet", params, LONG);
        opened(name, password);
    }

    @Override
    public synchronized void open(String name, String password) {
        checkName(name);
        closeIfOpen();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("filename", name);
        params.put("password", password);
        rpc().call("open_wallet", params, LONG);
        opened(name, password);
    }

    private void opened(String name, String password) {
        openName = name;
        passwordSalt = new byte[16];
        new SecureRandom().nextBytes(passwordSalt);
        passwordHash = hash(password, passwordSalt);
        settings.lastWallet = name;
        try {
            settings.save();
        } catch (IOException ignored) {
            // only the "last wallet" hint is lost
        }
    }

    private void closeIfOpen() {
        if (openName != null) lock();
    }

    @Override
    public synchronized void lock() {
        if (openName == null) return;
        try {
            rpc().call("close_wallet", Map.of(), LONG);
        } finally {
            openName = null;
            passwordHash = null;
            passwordSalt = null;
        }
    }

    @Override
    public synchronized boolean isOpen() {
        return openName != null && process != null && process.isAlive();
    }

    @Override
    public synchronized String walletName() {
        return openName == null ? "" : openName;
    }

    /** Compares with a salted hash kept in memory while the wallet is open; the password itself is not kept. */
    @Override
    public synchronized boolean checkPassword(String password) {
        return passwordHash != null && password != null && MessageDigest.isEqual(passwordHash, hash(password, passwordSalt));
    }

    @Override
    public synchronized void changePassword(String oldPassword, String newPassword) {
        checkNewPassword(newPassword);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("old_password", oldPassword);
        params.put("new_password", newPassword);
        rpc().call("change_wallet_password", params);
        passwordHash = hash(newPassword, passwordSalt);
    }

    @Override
    public synchronized String seed() {
        return Json.string(rpc().call("query_key", Map.of("key_type", "mnemonic")), "key");
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Balance and addresses
    ///////////////////////////////////////////////////////////////////////////////////////////

    @Override
    public synchronized Status refresh() {
        if (!isOpen()) return new Status(false, 0, BigInteger.ZERO, BigInteger.ZERO, 0, "Wallet is locked");
        boolean connected = true;
        String message = "";
        try {
            rpc().call("refresh", Map.of(), LONG);
        } catch (RpcException e) {
            connected = false;
            message = "Not connected to a node";
        }
        try {
            Map<String, Object> balance = rpc().call("get_balance", Map.of("account_index", 0));
            long height = Json.longValue(rpc().call("get_height"), "height");
            return new Status(connected, height, Json.bigInteger(balance, "balance"),
                    Json.bigInteger(balance, "unlocked_balance"), Json.longValue(balance, "blocks_to_unlock"), message);
        } catch (RpcException e) {
            return new Status(false, 0, BigInteger.ZERO, BigInteger.ZERO, 0, e.getMessage());
        }
    }

    @Override
    public synchronized List<AddressEntry> addresses() {
        List<AddressEntry> list = new ArrayList<>();
        Map<String, Object> result = rpc().call("get_address", Map.of("account_index", 0));
        for (Object o : Json.list(result.get("addresses"))) {
            Map<String, Object> a = Json.object(o);
            list.add(new AddressEntry((int) Json.longValue(a, "address_index"), Json.string(a, "address"),
                    Json.string(a, "label"), Json.bool(a, "used")));
        }
        return list;
    }

    @Override
    public synchronized AddressEntry newAddress(String label) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("account_index", 0);
        params.put("label", label == null ? "" : label.trim());
        Map<String, Object> result = rpc().call("create_address", params);
        return new AddressEntry((int) Json.longValue(result, "address_index"), Json.string(result, "address"),
                label == null ? "" : label.trim(), false);
    }

    @Override
    public synchronized void labelAddress(int index, String label) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("index", Map.of("major", 0, "minor", index));
        params.put("label", label == null ? "" : label.trim());
        rpc().call("label_address", params);
    }

    @Override
    public synchronized boolean isValidAddress(String address) {
        if (address == null || address.isBlank()) return false;
        Map<String, Object> result = rpc().call("validate_address", Map.of("address", address.trim()));
        return Json.bool(result, "valid")
                && settings.network().name().equalsIgnoreCase(Json.string(result, "nettype"));
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Sending
    ///////////////////////////////////////////////////////////////////////////////////////////

    @Override
    public synchronized PendingSend prepareSend(String address, BigInteger amount, int priority) {
        String to = address.trim();
        if (!isValidAddress(to)) throw new IllegalArgumentException("This is not a valid VEY address for this network.");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("account_index", 0);
        params.put("priority", priority);
        params.put("do_not_relay", true);
        params.put("get_tx_metadata", true);
        Map<String, Object> result;
        if (amount == null) {
            params.put("address", to);
            result = rpc().call("sweep_all", params, LONG);
        } else {
            params.put("destinations", List.of(Map.of("amount", amount, "address", to)));
            result = rpc().call("transfer_split", params, LONG);
        }
        List<String> txids = strings(result.get("tx_hash_list"));
        List<String> metadata = strings(result.get("tx_metadata_list"));
        if (txids.isEmpty() || metadata.size() != txids.size()) {
            throw new RpcException(0, "The wallet service returned no transaction.");
        }
        BigInteger fee = sum(result.get("fee_list"));
        BigInteger sent = sum(result.get("amount_list"));
        return new PendingSend(to, sent, fee, txids, metadata);
    }

    @Override
    public synchronized List<String> confirmSend(PendingSend pending, String note) {
        List<String> sent = new ArrayList<>();
        for (String hex : pending.metadata()) {
            sent.add(Json.string(rpc().call("relay_tx", Map.of("hex", hex), LONG), "tx_hash"));
        }
        if (note != null && !note.isBlank()) {
            List<String> notes = new ArrayList<>();
            for (int i = 0; i < sent.size(); i++) notes.add(note.trim());
            try {
                rpc().call("set_tx_notes", Map.of("txids", sent, "notes", notes));
            } catch (RpcException ignored) {
                // the payment is sent; only the note is missing
            }
        }
        return sent;
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // History and address book
    ///////////////////////////////////////////////////////////////////////////////////////////

    @Override
    public synchronized List<TxRecord> history() {
        Map<String, Object> params = new LinkedHashMap<>();
        for (String kind : new String[]{"in", "out", "pending", "pool", "failed"}) params.put(kind, true);
        params.put("account_index", 0);
        Map<String, Object> result = rpc().call("get_transfers", params, LONG);
        List<TxRecord> list = new ArrayList<>();
        for (String kind : new String[]{"in", "out", "pending", "pool", "failed"}) {
            for (Object o : Json.list(result.get(kind))) {
                Map<String, Object> t = Json.object(o);
                String address = Json.string(t, "address");
                List<Object> destinations = Json.list(t.get("destinations"));
                if (!destinations.isEmpty()) address = Json.string(Json.object(destinations.get(0)), "address");
                list.add(new TxRecord(Json.string(t, "txid"), Json.string(t, "type"), Json.bigInteger(t, "amount"),
                        Json.bigInteger(t, "fee"), Json.longValue(t, "height"), Json.longValue(t, "timestamp"),
                        Json.longValue(t, "confirmations"), address, Json.string(t, "note"), Json.bool(t, "locked")));
            }
        }
        list.sort(Comparator.comparingLong((TxRecord t) -> t.confirmed() ? t.height() : Long.MAX_VALUE)
                .thenComparingLong(TxRecord::timestamp).reversed());
        return list;
    }

    @Override
    public synchronized List<Contact> contacts() {
        List<Contact> list = new ArrayList<>();
        Map<String, Object> result = rpc().call("get_address_book", Map.of("entries", List.of()));
        for (Object o : Json.list(result.get("entries"))) {
            Map<String, Object> e = Json.object(o);
            list.add(new Contact((int) Json.longValue(e, "index"), Json.string(e, "address"), Json.string(e, "description")));
        }
        return list;
    }

    @Override
    public synchronized void addContact(String address, String name) {
        if (!isValidAddress(address)) throw new IllegalArgumentException("This is not a valid VEY address for this network.");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Enter a name for this address.");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("address", address.trim());
        params.put("description", name.trim());
        rpc().call("add_address_book", params);
    }

    @Override
    public synchronized void deleteContact(int index) {
        rpc().call("delete_address_book", Map.of("index", index));
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Service
    ///////////////////////////////////////////////////////////////////////////////////////////

    @Override
    public synchronized void restart() {
        shutdown();
        rpc();
    }

    @Override
    public synchronized void shutdown() {
        openName = null;
        passwordHash = null;
        if (process != null) {
            process.close();
            process = null;
        }
    }

    private static List<String> strings(Object value) {
        List<String> list = new ArrayList<>();
        for (Object o : Json.list(value)) list.add(String.valueOf(o));
        return list;
    }

    private static BigInteger sum(Object value) {
        BigInteger total = BigInteger.ZERO;
        for (Object o : Json.list(value)) total = total.add(Json.toBigInteger(o));
        return total;
    }

    private static byte[] hash(String password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 120_000, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
