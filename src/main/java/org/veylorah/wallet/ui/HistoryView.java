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
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.veylorah.wallet.core.Amounts;
import org.veylorah.wallet.core.WalletBackend.TxRecord;

import java.util.Locale;

/** History: every payment in and out with its fee and confirmations. */
final class HistoryView {

    private final AppContext ctx;
    private final ObservableList<TxRecord> items = FXCollections.observableArrayList();
    private final FilteredList<TxRecord> filtered = new FilteredList<>(items);
    private final TableView<TxRecord> table = new TableView<>(filtered);
    private final VBox root;

    HistoryView(AppContext ctx) {
        this.ctx = ctx;
        table.getColumns().add(column("Date", 150, t -> t.timestamp() > 0 ? Ui.date(t.timestamp()) : ""));
        table.getColumns().add(column("Type", 110, HistoryView::typeText));
        TableColumn<TxRecord, String> amount = column("Amount", 190, t -> (t.incoming() ? "+" : "−") + Amounts.formatWithTicker(t.amount()));
        amount.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String text, boolean empty) {
                super.updateItem(text, empty);
                setText(empty ? null : text);
                getStyleClass().removeAll("wallet-amount-in", "wallet-amount-out");
                if (!empty && text != null) getStyleClass().add(text.startsWith("+") ? "wallet-amount-in" : "wallet-amount-out");
            }
        });
        table.getColumns().add(amount);
        table.getColumns().add(column("Fee", 130, t -> t.incoming() || t.fee().signum() == 0 ? "" : Amounts.format(t.fee())));
        table.getColumns().add(column("Confirmations", 110, HistoryView::confirmationText));
        table.getColumns().add(column("Address", 170, t -> Ui.shortAddress(t.address())));
        table.getColumns().add(column("Note", 150, TxRecord::note));
        table.getColumns().add(column("Transaction ID", 150, t -> Ui.shortAddress(t.txid())));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(Ui.label("Loading history…"));
        table.setRowFactory(tv -> {
            TableRow<TxRecord> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) details(row.getItem());
            });
            return row;
        });
        VBox.setVgrow(table, Priority.ALWAYS);

        TextField filter = Ui.field("Filter by address, note, ID or type");
        filter.setPrefWidth(320);
        filter.textProperty().addListener((o, old, text) -> {
            String needle = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            filtered.setPredicate(t -> needle.isEmpty()
                    || (t.txid() + " " + t.address() + " " + t.note() + " " + typeText(t)).toLowerCase(Locale.ROOT).contains(needle));
        });
        Button detailsButton = Ui.smallButton("Details", () -> {
            TxRecord selected = table.getSelectionModel().getSelectedItem();
            if (selected != null) details(selected);
        });
        root = Ui.card(null, Ui.hbox(12, Ui.label("History", "wallet-card-title"), Ui.spacer(), filter, detailsButton), table);
        VBox.setMargin(root, new Insets(20, 24, 20, 24));
        ctx.dataChanged.addListener((o, a, b) -> load());
        load();
    }

    Node node() {
        VBox wrapper = new VBox(root);
        VBox.setVgrow(root, Priority.ALWAYS);
        return wrapper;
    }

    private void load() {
        ctx.run(ctx.wallet::history, list -> {
            TxRecord selected = table.getSelectionModel().getSelectedItem();
            items.setAll(list);
            table.setPlaceholder(Ui.label("No payments yet. Use Receive to get your first VEY."));
            if (selected != null) {
                for (TxRecord t : filtered) {
                    if (t.txid().equals(selected.txid())) {
                        table.getSelectionModel().select(t);
                        break;
                    }
                }
            }
        }, e -> table.setPlaceholder(Ui.label(Ui.message(e))));
    }

    private static TableColumn<TxRecord, String> column(String title, double width, java.util.function.Function<TxRecord, String> value) {
        TableColumn<TxRecord, String> column = new TableColumn<>(title);
        column.setCellValueFactory(c -> new ReadOnlyStringWrapper(value.apply(c.getValue())));
        column.setPrefWidth(width);
        column.setSortable(false);
        return column;
    }

    static String typeText(TxRecord t) {
        return switch (t.type()) {
            case "in" -> "Received";
            case "out" -> "Sent";
            case "pending" -> "Sending";
            case "pool" -> "Receiving";
            case "block" -> "Mined";
            case "failed" -> "Failed";
            default -> t.type();
        };
    }

    static String confirmationText(TxRecord t) {
        if (t.type().equals("failed")) return "—";
        if (!t.confirmed()) return "Waiting";
        return t.confirmations() >= 10 && !t.locked() ? t.confirmations() + " ✓" : Long.toString(t.confirmations());
    }

    private void details(TxRecord t) {
        GridPane grid = new GridPane();
        grid.setHgap(18);
        grid.setVgap(8);
        int row = 0;
        grid.addRow(row++, Ui.fieldLabel("Type"), Ui.label(typeText(t)));
        grid.addRow(row++, Ui.fieldLabel("Date"), Ui.label(Ui.date(t.timestamp())));
        grid.addRow(row++, Ui.fieldLabel("Amount"), Ui.label(Amounts.formatWithTicker(t.amount()), "wallet-amount"));
        if (!t.incoming()) grid.addRow(row++, Ui.fieldLabel("Network fee"), Ui.label(Amounts.formatWithTicker(t.fee()), "wallet-amount"));
        grid.addRow(row++, Ui.fieldLabel("Block"), Ui.label(t.confirmed() ? Long.toString(t.height()) : "not in a block yet"));
        grid.addRow(row++, Ui.fieldLabel("Confirmations"), Ui.label(t.confirmed() ? Long.toString(t.confirmations()) : "0"));
        if (!t.note().isEmpty()) grid.addRow(row++, Ui.fieldLabel("Note"), Ui.label(t.note()));
        Label address = Ui.label(t.address().isEmpty() ? "" : Ui.grouped(t.address()), "wallet-address");
        TextField id = Ui.readOnly(t.txid());
        VBox body = new VBox(12, grid);
        if (!t.address().isEmpty()) body.getChildren().add(Ui.row(t.incoming() ? "Received on" : "Paid to", address));
        body.getChildren().add(Ui.row("Transaction ID", id));
        Runnable[] close = new Runnable[1];
        Button copy = Ui.button("Copy ID", () -> Ui.copy(t.txid()));
        Button ok = Ui.primaryButton("Close", () -> close[0].run());
        close[0] = ctx.showDialog("Payment details", null, body, copy, ok);
    }
}
