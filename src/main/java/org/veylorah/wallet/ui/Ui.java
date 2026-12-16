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

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Timer;
import java.util.TimerTask;

/** Small builders so that every screen uses the same style classes (those of Cairnport's stylesheet). */
final class Ui {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
    private static final Timer CLIPBOARD_TIMER = new Timer("clipboard-wipe", true);

    private Ui() {
    }

    static Button button(String text, Runnable action) {
        Button b = new Button(text);
        b.getStyleClass().add("jfx-button");
        b.setOnAction(e -> action.run());
        return b;
    }

    static Button primaryButton(String text, Runnable action) {
        Button b = button(text, action);
        b.getStyleClass().add("action-button");
        b.setDefaultButton(false);
        return b;
    }

    static Button smallButton(String text, Runnable action) {
        Button b = button(text, action);
        b.getStyleClass().add("compact-button");
        return b;
    }

    static Label label(String text, String... styleClasses) {
        Label l = new Label(text);
        l.setWrapText(true);
        // keeps a wrapped label from being cut off with "…" when its parent is laid out before the width is known
        l.setMinHeight(Region.USE_PREF_SIZE);
        l.getStyleClass().addAll(styleClasses);
        return l;
    }

    static Label headline(String text) {
        return label(text, "wallet-headline");
    }

    static Label fieldLabel(String text) {
        return label(text, "wallet-field-label");
    }

    static TextField field(String prompt) {
        TextField f = new TextField();
        f.setPromptText(prompt);
        f.getStyleClass().add("wallet-input");
        return f;
    }

    static PasswordField passwordField(String prompt) {
        PasswordField f = new PasswordField();
        f.setPromptText(prompt);
        f.getStyleClass().add("wallet-input");
        return f;
    }

    static TextField readOnly(String text) {
        TextField f = field("");
        f.setText(text);
        f.setEditable(false);
        f.getStyleClass().add("wallet-readonly");
        return f;
    }

    /** A labelled form row. */
    static VBox row(String label, Node... content) {
        VBox box = new VBox(5);
        box.getChildren().add(fieldLabel(label));
        box.getChildren().addAll(content);
        return box;
    }

    static HBox hbox(double spacing, Node... nodes) {
        HBox box = new HBox(spacing, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    static <T extends Region> T grow(T node) {
        HBox.setHgrow(node, Priority.ALWAYS);
        node.setMaxWidth(Double.MAX_VALUE);
        return node;
    }

    /** A titled card: the look of Cairnport's grouped form sections. */
    static VBox card(String title, Node... content) {
        VBox box = new VBox(14);
        box.getStyleClass().add("wallet-card");
        box.setPadding(new Insets(20, 24, 22, 24));
        if (title != null) box.getChildren().add(label(title, "wallet-card-title"));
        box.getChildren().addAll(content);
        return box;
    }

    static Label warningBox(String text) {
        Label l = label(text, "wallet-warning-box");
        l.setMaxWidth(Double.MAX_VALUE);
        return l;
    }

    static void copy(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    /** Copies a secret and removes it from the clipboard after a minute, if it is still there. */
    static void copySecret(String text) {
        copy(text);
        CLIPBOARD_TIMER.schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> {
                    Clipboard clipboard = Clipboard.getSystemClipboard();
                    if (text.equals(clipboard.getString())) copy("");
                });
            }
        }, 60_000);
    }

    static String date(long epochSeconds) {
        return epochSeconds <= 0 ? "" : DATE.format(Instant.ofEpochSecond(epochSeconds));
    }

    /** "MKBPkZ...GGn8X6S": enough of an address to recognise it in a table. */
    static String shortAddress(String address) {
        if (address == null || address.length() <= 20) return address == null ? "" : address;
        return address.substring(0, 8) + "…" + address.substring(address.length() - 8);
    }

    /** The whole address in groups of four, for comparing it character by character before sending. */
    static String grouped(String address) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < address.length(); i += 4) {
            if (i > 0) sb.append(i % 32 == 0 ? '\n' : ' ');
            sb.append(address, i, Math.min(address.length(), i + 4));
        }
        return sb.toString();
    }

    /** A message a person can act on, from whatever went wrong. */
    static String message(Throwable t) {
        String message = t.getMessage();
        if (message == null || message.isBlank()) return "Something went wrong (" + t.getClass().getSimpleName() + ").";
        return message.substring(0, 1).toUpperCase() + message.substring(1);
    }
}
