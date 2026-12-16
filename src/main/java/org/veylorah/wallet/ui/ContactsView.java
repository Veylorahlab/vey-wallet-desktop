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

package org.veylorah.wallet.ui;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.veylorah.wallet.core.WalletBackend.Contact;

/** Address book: names for the addresses you pay. Kept inside the wallet file, encrypted with it. */
final class ContactsView {

    private final AppContext ctx;
    private final MainView main;
    private final TableView<Contact> table = new TableView<>();
    private final VBox root;

    ContactsView(AppContext ctx, MainView main) {
        this.ctx = ctx;
        this.main = main;
        TableColumn<Contact, String> name = new TableColumn<>("Name");
        name.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().name()));
        name.setPrefWidth(240);
        TableColumn<Contact, String> address = new TableColumn<>("Address");
        address.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().address()));
        table.getColumns().add(name);
        table.getColumns().add(address);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(Ui.label("Loading…"));
        VBox.setVgrow(table, Priority.ALWAYS);

        Button add = Ui.primaryButton("Add address", this::add);
        Button send = Ui.button("Send to", () -> {
            Contact c = table.getSelectionModel().getSelectedItem();
            if (c != null) main.sendTo(c.address());
        });
        Button copy = Ui.button("Copy address", () -> {
            Contact c = table.getSelectionModel().getSelectedItem();
            if (c != null) Ui.copy(c.address());
        });
        Button delete = Ui.button("Delete", () -> {
            Contact c = table.getSelectionModel().getSelectedItem();
            if (c == null) return;
            ctx.confirm("Delete this address?", "\"" + c.name() + "\" is removed from the address book. Payments already made stay in History.",
                    "Delete", () -> ctx.runBusy("Deleting…", () -> {
                        ctx.wallet.deleteContact(c.index());
                        return true;
                    }, ok -> load()));
        });
        for (Button b : new Button[]{send, copy, delete}) {
            b.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        }
        root = Ui.card(null, Ui.hbox(12, Ui.label("Address book", "wallet-card-title"), Ui.spacer(), send, copy, delete, add), table);
        VBox.setMargin(root, new Insets(20, 24, 20, 24));
        load();
    }

    Node node() {
        VBox wrapper = new VBox(root);
        VBox.setVgrow(root, Priority.ALWAYS);
        return wrapper;
    }

    private void load() {
        ctx.run(ctx.wallet::contacts, list -> {
            table.getItems().setAll(list);
            table.setPlaceholder(Ui.label("No saved addresses yet."));
        }, e -> table.setPlaceholder(Ui.label(Ui.message(e))));
    }

    private void add() {
        TextField name = Ui.field("Name");
        TextArea address = new TextArea();
        address.setPromptText("VEY address");
        address.setWrapText(true);
        address.setPrefRowCount(3);
        address.getStyleClass().addAll("wallet-input", "wallet-address-input");
        Label error = Ui.label("", "error-text");
        VBox body = new VBox(12, Ui.row("Name", name), Ui.row("Address", address), error);
        body.setPrefWidth(520);
        Runnable[] close = new Runnable[1];
        Button cancel = Ui.button("Cancel", () -> close[0].run());
        Button save = Ui.primaryButton("Save", () -> {
            String n = name.getText().trim();
            String a = address.getText().trim().replaceAll("\\s+", "");
            ctx.run(() -> {
                ctx.wallet.addContact(a, n);
                return true;
            }, ok -> {
                close[0].run();
                load();
            }, e -> error.setText(Ui.message(e)));
        });
        close[0] = ctx.showDialog("Add an address", null, body, cancel, save);
    }
}
