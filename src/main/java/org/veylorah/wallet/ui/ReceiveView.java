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

import io.nayuki.qrcodegen.QrCode;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.veylorah.wallet.core.Amounts;
import org.veylorah.wallet.core.PaymentUri;
import org.veylorah.wallet.core.WalletBackend.AddressEntry;

import java.math.BigInteger;

/** Receive: the wallet's addresses, a QR code and a veylorah: payment link for the chosen one. */
final class ReceiveView {

    private final AppContext ctx;
    private final TableView<AddressEntry> table = new TableView<>();
    private final ImageView qr = new ImageView();
    private final Label addressLabel = Ui.label("", "wallet-address");
    private final TextField amount = Ui.field("Amount (optional)");
    private final TextField note = Ui.field("What it is for (optional)");
    private final TextField link = Ui.readOnly("");
    private final Label error = Ui.label("", "error-text");
    private final HBox root;

    ReceiveView(AppContext ctx) {
        this.ctx = ctx;

        TableColumn<AddressEntry, String> number = new TableColumn<>("#");
        number.setCellValueFactory(c -> new ReadOnlyStringWrapper(Integer.toString(c.getValue().index())));
        number.setMaxWidth(50);
        number.setMinWidth(40);
        TableColumn<AddressEntry, String> label = new TableColumn<>("Label");
        label.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().index() == 0 && c.getValue().label().isBlank()
                ? "Main address" : c.getValue().label()));
        TableColumn<AddressEntry, String> address = new TableColumn<>("Address");
        address.setCellValueFactory(c -> new ReadOnlyStringWrapper(Ui.shortAddress(c.getValue().address())));
        TableColumn<AddressEntry, String> used = new TableColumn<>("Used");
        used.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().used() ? "Yes" : "No"));
        used.setMaxWidth(70);
        used.setMinWidth(60);
        table.getColumns().add(number);
        table.getColumns().add(label);
        table.getColumns().add(address);
        table.getColumns().add(used);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(Ui.label("Loading addresses…"));
        table.getSelectionModel().selectedItemProperty().addListener((o, old, entry) -> update());
        VBox.setVgrow(table, Priority.ALWAYS);

        TextField newLabel = Ui.grow(Ui.field("Label for a new address, e.g. \"Shop\""));
        HBox newRow = Ui.hbox(10, newLabel, Ui.smallButton("New address", () -> {
            String text = newLabel.getText();
            ctx.runBusy("Creating an address…", () -> ctx.wallet.newAddress(text), entry -> {
                newLabel.clear();
                load(entry.index());
            });
        }));
        VBox left = Ui.card("Your addresses", table, newRow,
                Ui.label("Every address belongs to this wallet. Giving each payer a new one keeps your payments harder to link.", "wallet-hint"));
        left.setPrefWidth(480);
        HBox.setHgrow(left, Priority.ALWAYS);

        qr.setFitWidth(216);
        qr.setFitHeight(216);
        qr.setPreserveRatio(true);
        qr.setSmooth(false);
        StackPane qrFrame = new StackPane(qr);
        qrFrame.getStyleClass().add("wallet-qr-frame");
        qrFrame.setMaxSize(232, 232);
        qrFrame.setMinSize(232, 232);
        addressLabel.setMaxWidth(380);
        amount.textProperty().addListener((o, a, b) -> update());
        note.textProperty().addListener((o, a, b) -> update());
        HBox copyRow = Ui.hbox(10,
                Ui.primaryButton("Copy address", () -> {
                    AddressEntry e = table.getSelectionModel().getSelectedItem();
                    if (e != null) Ui.copy(e.address());
                }),
                Ui.button("Copy payment link", () -> {
                    if (!link.getText().isEmpty()) Ui.copy(link.getText());
                }));
        copyRow.setAlignment(Pos.CENTER);
        VBox right = Ui.card("Receive VEY", qrFrame, addressLabel, copyRow,
                Ui.row("Request an amount", Ui.hbox(10, Ui.grow(amount), Ui.grow(note))), error,
                Ui.row("Payment link", link));
        right.setAlignment(Pos.TOP_CENTER);
        right.setPrefWidth(440);
        right.setMinWidth(420);

        root = new HBox(18, left, right);
        root.setPadding(new Insets(20, 24, 20, 24));
        load(0);
    }

    Node node() {
        return root;
    }

    private void load(int select) {
        ctx.run(ctx.wallet::addresses, list -> {
            table.getItems().setAll(list);
            table.setPlaceholder(Ui.label("No addresses"));
            if (!list.isEmpty()) table.getSelectionModel().select(Math.min(select, list.size() - 1));
        }, e -> table.setPlaceholder(Ui.label(Ui.message(e))));
    }

    private void update() {
        AddressEntry entry = table.getSelectionModel().getSelectedItem();
        if (entry == null) return;
        BigInteger requested = null;
        error.setText("");
        if (!amount.getText().isBlank()) {
            try {
                requested = Amounts.parse(amount.getText());
            } catch (IllegalArgumentException e) {
                error.setText(e.getMessage());
            }
        }
        String uri = new PaymentUri(entry.address(), requested, "", note.getText().trim()).format();
        link.setText(uri);
        addressLabel.setText(Ui.grouped(entry.address()));
        qr.setImage(qrImage(uri, 220));
    }

    /** Black on white with a quiet zone, whatever the theme: scanners expect it. */
    static WritableImage qrImage(String text, int size) {
        QrCode code = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int border = 3;
        int modules = code.size + 2 * border;
        int scale = Math.max(1, size / modules);
        int pixels = modules * scale;
        WritableImage image = new WritableImage(pixels, pixels);
        PixelWriter writer = image.getPixelWriter();
        for (int y = 0; y < pixels; y++) {
            for (int x = 0; x < pixels; x++) {
                boolean dark = code.getModule(x / scale - border, y / scale - border);
                writer.setColor(x, y, dark ? Color.BLACK : Color.WHITE);
            }
        }
        return image;
    }
}
