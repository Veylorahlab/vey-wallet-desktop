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
import java.util.List;

/**
 * Everything the screens need from a wallet. {@link WalletService} is the real one (veylorah-wallet-rpc); the user
 * interface tests use a stand-in with fixed data. Calls can take long and must not run on the JavaFX thread.
 */
public interface WalletBackend {

    int MIN_PASSWORD_LENGTH = 12;

    record Status(boolean connected, long height, BigInteger balance, BigInteger unlocked, long blocksToUnlock,
                  String message) {
        public BigInteger pending() {
            return balance.subtract(unlocked).max(BigInteger.ZERO);
        }
    }

    record AddressEntry(int index, String address, String label, boolean used) {
    }

    record TxRecord(String txid, String type, BigInteger amount, BigInteger fee, long height, long timestamp,
                    long confirmations, String address, String note, boolean locked) {
        public boolean incoming() {
            return type.equals("in") || type.equals("pool") || type.equals("block");
        }

        public boolean confirmed() {
            return type.equals("in") || type.equals("out") || type.equals("block");
        }
    }

    record Contact(int index, String address, String name) {
    }

    /** A signed payment that has not been sent yet: what the confirmation window shows. */
    record PendingSend(String address, BigInteger amount, BigInteger fee, List<String> txids, List<String> metadata) {
        public BigInteger total() {
            return amount.add(fee);
        }
    }

    List<String> walletNames();

    /** Creates a wallet and returns its seed words. */
    String create(String name, String password);

    void restore(String name, String password, String seed, long restoreHeight);

    void open(String name, String password);

    /** Saves and closes the open wallet; the password is needed to open it again. */
    void lock();

    boolean isOpen();

    String walletName();

    boolean checkPassword(String password);

    void changePassword(String oldPassword, String newPassword);

    String seed();

    /** Synchronises with the node and returns balance and height. Never throws: a failure is in the status. */
    Status refresh();

    List<AddressEntry> addresses();

    AddressEntry newAddress(String label);

    void labelAddress(int index, String label);

    boolean isValidAddress(String address);

    /** Builds and signs a payment without sending it. {@code amount} null means the whole available balance. */
    PendingSend prepareSend(String address, BigInteger amount, int priority);

    /** Sends a prepared payment and returns the transaction ids. */
    List<String> confirmSend(PendingSend pending, String note);

    List<TxRecord> history();

    List<Contact> contacts();

    void addContact(String address, String name);

    void deleteContact(int index);

    /** Restarts the wallet service with the saved settings. The wallet is closed by this. */
    void restart();

    void shutdown();
}
