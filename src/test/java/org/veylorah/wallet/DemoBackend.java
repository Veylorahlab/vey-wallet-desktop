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
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.core.WalletService;
import org.veylorah.wallet.rpc.RpcException;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A wallet with fixed, made-up data for the user interface test and the screenshots. No keys, no network. */
final class DemoBackend implements WalletBackend {

    static final String SEED = "this is only an example seed shown for the screenshot it does not belong to any wallet "
            + "and holds no coins at all ever okay";

    private final Map<String, String> passwords = new HashMap<>();
    private final List<AddressEntry> addresses = new ArrayList<>();
    private final List<TxRecord> history = new ArrayList<>();
    private final List<Contact> contacts = new ArrayList<>();
    private String open;
    private BigInteger balance = Amounts.parse("1284.5");
    private final long height = 24310;

    /** Looks like an address (length and alphabet) but is not one. */
    static String fakeAddress(int n) {
        String alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
        StringBuilder sb = new StringBuilder("VEYexamp1e");
        long state = 7919L * (n + 3);
        while (sb.length() < 95) {
            state = (state * 6364136223846793005L + 1442695040888963407L);
            sb.append(alphabet.charAt((int) ((state >>> 33) % alphabet.length())));
        }
        return sb.toString();
    }

    private void fill() {
        addresses.clear();
        history.clear();
        contacts.clear();
        addresses.add(new AddressEntry(0, fakeAddress(0), "", true));
        addresses.add(new AddressEntry(1, fakeAddress(1), "Shop", true));
        addresses.add(new AddressEntry(2, fakeAddress(2), "Savings", false));
        long now = 1797400000L;
        history.add(new TxRecord("7c1e".repeat(16), "pool", Amounts.parse("12.5"), BigInteger.ZERO, 0, now, 0, fakeAddress(1), "", true));
        history.add(new TxRecord("a94f".repeat(16), "out", Amounts.parse("40"), Amounts.parse("0.037485"), height - 6, now - 700, 6, fakeAddress(11), "Hosting invoice", false));
        history.add(new TxRecord("31bd".repeat(16), "in", Amounts.parse("250"), BigInteger.ZERO, height - 180, now - 21000, 180, fakeAddress(1), "", false));
        history.add(new TxRecord("e07a".repeat(16), "out", Amounts.parse("15.75"), Amounts.parse("0.03696"), height - 900, now - 108000, 900, fakeAddress(12), "Lunch", false));
        history.add(new TxRecord("5d22".repeat(16), "block", Amounts.parse("28.007882693717"), BigInteger.ZERO, height - 2100, now - 250000, 2100, fakeAddress(0), "", false));
        history.add(new TxRecord("c6b0".repeat(16), "in", Amounts.parse("1050"), BigInteger.ZERO, height - 4000, now - 480000, 4000, fakeAddress(0), "", false));
        contacts.add(new Contact(0, fakeAddress(11), "Hosting company"));
        contacts.add(new Contact(1, fakeAddress(12), "Sara"));
        contacts.add(new Contact(2, fakeAddress(13), "Hardware shop"));
    }

    @Override
    public List<String> walletNames() {
        return passwords.keySet().stream().sorted().toList();
    }

    @Override
    public String create(String name, String password) {
        WalletService.checkName(name);
        WalletService.checkNewPassword(password);
        passwords.put(name, password);
        open = name;
        fill();
        return SEED;
    }

    @Override
    public void restore(String name, String password, String seed, long restoreHeight) {
        create(name, password);
    }

    @Override
    public void open(String name, String password) {
        if (!password.equals(passwords.get(name))) throw new RpcException(-1, "Failed to open wallet: Invalid password.");
        open = name;
        fill();
    }

    @Override
    public void lock() {
        open = null;
    }

    @Override
    public boolean isOpen() {
        return open != null;
    }

    @Override
    public String walletName() {
        return open == null ? "" : open;
    }

    @Override
    public boolean checkPassword(String password) {
        return open != null && password.equals(passwords.get(open));
    }

    @Override
    public void changePassword(String oldPassword, String newPassword) {
        if (!checkPassword(oldPassword)) throw new RpcException(-22, "Invalid original password.");
        passwords.put(open, newPassword);
    }

    @Override
    public String seed() {
        return SEED;
    }

    @Override
    public Status refresh() {
        return new Status(true, height, balance, balance.subtract(Amounts.parse("12.5")), 8, "");
    }

    @Override
    public List<AddressEntry> addresses() {
        return List.copyOf(addresses);
    }

    @Override
    public AddressEntry newAddress(String label) {
        AddressEntry entry = new AddressEntry(addresses.size(), fakeAddress(addresses.size()), label, false);
        addresses.add(entry);
        return entry;
    }

    @Override
    public void labelAddress(int index, String label) {
        AddressEntry old = addresses.get(index);
        addresses.set(index, new AddressEntry(index, old.address(), label, old.used()));
    }

    @Override
    public boolean isValidAddress(String address) {
        return address != null && address.matches("[1-9A-HJ-NP-Za-km-z]{95}");
    }

    @Override
    public PendingSend prepareSend(String address, BigInteger amount, int priority) {
        if (!isValidAddress(address)) throw new IllegalArgumentException("This is not a valid VEY address for this network.");
        BigInteger fee = Amounts.parse("0.037485");
        BigInteger value = amount == null ? balance.subtract(fee) : amount;
        if (value.add(fee).compareTo(balance) > 0) throw new RpcException(-17, "not enough money");
        return new PendingSend(address, value, fee, List.of("f00d".repeat(16)), List.of("00"));
    }

    @Override
    public List<String> confirmSend(PendingSend pending, String note) {
        balance = balance.subtract(pending.total());
        history.add(0, new TxRecord(pending.txids().get(0), "pending", pending.amount(), pending.fee(), 0, 1797400600L, 0,
                pending.address(), note == null ? "" : note, true));
        return pending.txids();
    }

    @Override
    public List<TxRecord> history() {
        return List.copyOf(history);
    }

    @Override
    public List<Contact> contacts() {
        return List.copyOf(contacts);
    }

    @Override
    public void addContact(String address, String name) {
        if (!isValidAddress(address)) throw new IllegalArgumentException("This is not a valid VEY address for this network.");
        if (name.isBlank()) throw new IllegalArgumentException("Enter a name for this address.");
        contacts.add(new Contact(contacts.size(), address, name));
    }

    @Override
    public void deleteContact(int index) {
        contacts.removeIf(c -> c.index() == index);
    }

    @Override
    public void restart() {
        open = null;
    }

    @Override
    public void shutdown() {
        open = null;
    }
}
