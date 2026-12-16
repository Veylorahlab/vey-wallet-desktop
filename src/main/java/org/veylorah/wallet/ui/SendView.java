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

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.veylorah.wallet.core.Amounts;
import org.veylorah.wallet.core.PaymentUri;
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.core.WalletBackend.PendingSend;

import java.math.BigInteger;
import java.util.List;

/** Send: address, amount, speed; then a confirmation window with the fee before anything leaves the wallet. */
final class SendView {

    private static final List<String> SPEEDS = List.of("Automatic", "Slow (lowest fee)", "Normal", "Fast", "Fastest (highest fee)");

    private final AppContext ctx;
    private final TextArea address = new TextArea();
    private final TextField amount = Ui.field("0.00");
    private final CheckBox all = new CheckBox("Send everything available");
    private final ComboBox<String> speed = new ComboBox<>();
    private final TextField note = Ui.field("Only you see this note (optional)");
    private final Label available = Ui.label("", "wallet-hint");
    private final Label error = Ui.label("", "error-text");
    private final ScrollPane root;

    SendView(AppContext ctx) {
        this.ctx = ctx;
        address.setPromptText("VEY address or veylorah: payment link");
        address.setWrapText(true);
        address.setPrefRowCount(3);
        address.getStyleClass().addAll("wallet-input", "wallet-address-input");
        address.textProperty().addListener((o, old, text) -> {
            if (PaymentUri.looksLikeUri(text)) javafx.application.Platform.runLater(() -> applyLink(text));
        });
        all.getStyleClass().add("wallet-check");
        all.selectedProperty().addListener((o, old, on) -> {
            amount.setDisable(on);
            if (on) amount.clear();
        });
        speed.getItems().setAll(SPEEDS);
        speed.setValue(SPEEDS.get(0));
        speed.getStyleClass().add("wallet-input");
        speed.setMaxWidth(Double.MAX_VALUE);

        Button paste = Ui.smallButton("Paste", () -> {
            String text = Clipboard.getSystemClipboard().getString();
            if (text != null) address.setText(text.trim());
        });
        Button review = Ui.primaryButton("Review payment", this::review);
        Button clear = Ui.button("Clear", this::clear);

        VBox card = Ui.card("Send VEY",
                Ui.row("Pay to", address, Ui.hbox(10, paste,
                        Ui.label("Check the address after pasting: some malware swaps copied addresses.", "wallet-hint"))),
                Ui.row("Amount (VEY)", Ui.hbox(14, Ui.grow(amount), all), available),
                Ui.row("Speed", speed),
                Ui.row("Note", note),
                error,
                Ui.hbox(10, clear, Ui.spacer(), review));
        card.setMaxWidth(640);
        StackPane pane = new StackPane(card);
        pane.setAlignment(Pos.TOP_CENTER);
        pane.setPadding(new Insets(20, 24, 20, 24));
        root = new ScrollPane(pane);
        root.setFitToWidth(true);
        root.getStyleClass().add("wallet-scroll");

        ctx.status.addListener((o, old, s) -> showAvailable(s));
        showAvailable(ctx.status.get());
    }

    Node node() {
        return root;
    }

    void setAddress(String text) {
        address.setText(text);
    }

    private void showAvailable(WalletBackend.Status status) {
        if (status != null) available.setText("Available: " + Amounts.formatWithTicker(status.unlocked()));
    }

    private void applyLink(String text) {
        try {
            PaymentUri uri = PaymentUri.parse(text);
            address.setText(uri.address);
            if (uri.amount != null) {
                all.setSelected(false);
                amount.setText(Amounts.format(uri.amount));
            }
            if (!uri.description.isEmpty()) note.setText(uri.description);
            error.setText("");
        } catch (IllegalArgumentException e) {
            error.setText(e.getMessage());
        }
    }

    private void clear() {
        address.clear();
        amount.clear();
        note.clear();
        all.setSelected(false);
        error.setText("");
    }

    private void review() {
        String to = address.getText().trim().replaceAll("\\s+", "");
        BigInteger value = null;
        error.setText("");
        if (to.isEmpty()) {
            error.setText("Enter the address to pay.");
            return;
        }
        if (!all.isSelected()) {
            try {
                value = Amounts.parse(amount.getText());
            } catch (IllegalArgumentException e) {
                error.setText(e.getMessage());
                return;
            }
        }
        BigInteger sendAmount = value;
        int priority = Math.max(0, SPEEDS.indexOf(speed.getValue()));
        ctx.runBusy("Preparing the payment…", () -> ctx.wallet.prepareSend(to, sendAmount, priority), this::confirm);
    }

    /** Amount, fee, total and the full address; nothing is sent until "Send now". */
    private void confirm(PendingSend pending) {
        GridPane grid = new GridPane();
        grid.setHgap(18);
        grid.setVgap(8);
        int row = 0;
        grid.addRow(row++, Ui.fieldLabel("Amount"), Ui.label(Amounts.formatWithTicker(pending.amount()), "wallet-amount"));
        grid.addRow(row++, Ui.fieldLabel("Network fee"), Ui.label(Amounts.formatWithTicker(pending.fee()), "wallet-amount"));
        grid.addRow(row++, Ui.fieldLabel("Total"), Ui.label(Amounts.formatWithTicker(pending.total()), "wallet-amount", "wallet-amount-total"));
        String a = pending.address();
        grid.addRow(row++, Ui.fieldLabel("To"), Ui.label(a.substring(0, 6) + " … " + a.substring(a.length() - 6), "wallet-amount"));
        Label full = Ui.label(Ui.grouped(a), "wallet-address");
        VBox body = new VBox(14, grid, full);
        if (pending.txids().size() > 1) {
            body.getChildren().add(Ui.label("This payment is sent as " + pending.txids().size() + " transactions.", "wallet-hint"));
        }
        body.getChildren().add(Ui.warningBox("Compare the address with the one you were given. A payment that has been sent cannot be reversed."));
        Runnable[] close = new Runnable[1];
        Button cancel = Ui.button("Cancel", () -> close[0].run());
        Button send = Ui.primaryButton("Send now", () -> {
            close[0].run();
            String memo = note.getText();
            ctx.runBusy("Sending…", () -> ctx.wallet.confirmSend(pending, memo), txids -> {
                clear();
                ctx.refreshStatus();
                sent(txids);
            });
        });
        close[0] = ctx.showDialog("Confirm payment", null, body, cancel, send);
    }

    private void sent(List<String> txids) {
        TextField id = Ui.readOnly(String.join(" ", txids));
        VBox body = new VBox(12, Ui.label("The payment is on its way. It shows in History and counts as final after 10 confirmations (about 20 minutes)."),
                Ui.row(txids.size() > 1 ? "Transaction IDs" : "Transaction ID", id));
        Runnable[] close = new Runnable[1];
        Button copy = Ui.button("Copy ID", () -> Ui.copy(id.getText()));
        Button ok = Ui.primaryButton("Done", () -> close[0].run());
        close[0] = ctx.showDialog("Payment sent", "success", body, copy, ok);
    }
}
