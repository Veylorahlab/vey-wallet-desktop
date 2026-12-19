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
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.core.WalletService;

import java.util.List;

/** First screens: open a wallet with its password, create a new one, or restore one from seed words. */
final class StartView {

    private final Shell shell;
    private final AppContext ctx;

    StartView(Shell shell) {
        this.shell = shell;
        this.ctx = shell.ctx;
    }

    Node node() {
        List<String> wallets = ctx.wallet.walletNames();
        return wallets.isEmpty() ? welcome() : unlockForm(wallets);
    }

    private static ImageView logo(double size) {
        ImageView view = new ImageView(Shell.image("logo-512.png"));
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setSmooth(true);
        Rectangle clip = new Rectangle(size, size);
        clip.setArcWidth(size * 0.3);
        clip.setArcHeight(size * 0.3);
        view.setClip(clip);
        return view;
    }

    private Node frame(double logoSize, String title, String subtitle, Node... content) {
        VBox card = new VBox(16);
        card.getStyleClass().add("wizard-card");
        card.setAlignment(Pos.TOP_CENTER);
        card.setMaxWidth(520);
        card.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        card.setPadding(new Insets(28, 36, 28, 36));
        if (logoSize > 0) card.getChildren().add(logo(logoSize));
        Label titleLabel = Ui.label(title, "wizard-header-title", "wallet-start-title");
        card.getChildren().add(titleLabel);
        if (subtitle != null) {
            Label sub = Ui.label(subtitle, "wizard-header-subtitle");
            sub.setAlignment(Pos.CENTER);
            sub.setStyle("-fx-text-alignment: center;");
            card.getChildren().add(sub);
        }
        card.getChildren().addAll(content);
        StackPane pane = new StackPane(card);
        pane.setPadding(new Insets(24));
        ScrollPane scroll = new ScrollPane(pane);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.getStyleClass().add("wallet-scroll");
        return scroll;
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Welcome
    ///////////////////////////////////////////////////////////////////////////////////////////

    private Node welcome() {
        Button create = Ui.grow(Ui.primaryButton("Create a new wallet", shell::showCreate));
        Button restore = Ui.grow(Ui.button("Restore from seed words", shell::showRestore));
        VBox buttons = new VBox(12, create, restore);
        buttons.setFillWidth(true);
        buttons.setPadding(new Insets(10, 0, 0, 0));
        return frame(150, "VEY Wallet",
                "Your own wallet for Veylorah (VEY). The keys stay on this computer; nobody else can move your coins or recover them for you.",
                buttons);
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Unlock
    ///////////////////////////////////////////////////////////////////////////////////////////

    private Node unlockForm(List<String> wallets) {
        ComboBox<String> walletBox = new ComboBox<>();
        walletBox.getItems().setAll(wallets);
        walletBox.getStyleClass().add("wallet-input");
        walletBox.setMaxWidth(Double.MAX_VALUE);
        walletBox.setValue(wallets.contains(ctx.settings.lastWallet) ? ctx.settings.lastWallet : wallets.get(0));
        PasswordField password = Ui.passwordField("Password");
        password.getStyleClass().add("login-password-field");
        Label error = Ui.label("", "error-text");
        Runnable unlock = () -> {
            String name = walletBox.getValue();
            String pw = password.getText();
            if (pw.isEmpty()) {
                error.setText("Enter the wallet's password.");
                return;
            }
            error.setText("");
            ctx.run(() -> {
                ctx.wallet.open(name, pw);
                return true;
            }, ok -> shell.showMain(), e -> {
                password.clear();
                error.setText(Ui.message(e).toLowerCase().contains("password") ? "Wrong password." : Ui.message(e));
            });
        };
        password.setOnAction(e -> unlock.run());
        Button open = Ui.grow(Ui.primaryButton("Unlock", unlock));
        Button create = Ui.smallButton("New wallet", shell::showCreate);
        Button restore = Ui.smallButton("Restore from seed", shell::showRestore);
        HBox other = new HBox(10, create, restore);
        other.setAlignment(Pos.CENTER);
        other.setPadding(new Insets(8, 0, 0, 0));
        VBox form = new VBox(12);
        form.setFillWidth(true);
        if (wallets.size() > 1) form.getChildren().add(Ui.row("Wallet", walletBox));
        form.getChildren().addAll(Ui.row("Password", password), error, open, other);
        return frame(120, "VEY Wallet", wallets.size() > 1 ? "Choose a wallet and enter its password." : "Enter your password to open the wallet.", form);
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Create and restore
    ///////////////////////////////////////////////////////////////////////////////////////////

    private String freeName() {
        List<String> names = ctx.wallet.walletNames();
        if (!names.contains("main")) return "main";
        for (int i = 2; ; i++) if (!names.contains("wallet-" + i)) return "wallet-" + i;
    }

    private String checkPasswords(String name, String pw, String repeat) {
        try {
            WalletService.checkName(name);
            WalletService.checkNewPassword(pw);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        if (!pw.equals(repeat)) return "The two passwords are not the same.";
        return null;
    }

    Node createForm() {
        TextField name = Ui.field("Wallet name");
        name.setText(freeName());
        PasswordField pw = Ui.passwordField("At least " + WalletBackend.MIN_PASSWORD_LENGTH + " characters");
        PasswordField repeat = Ui.passwordField("Repeat the password");
        Label error = Ui.label("", "error-text");
        Button back = Ui.button("Back", shell::showStart);
        Button create = Ui.primaryButton("Create wallet", () -> {
            String problem = checkPasswords(name.getText().trim(), pw.getText(), repeat.getText());
            error.setText(problem == null ? "" : problem);
            if (problem != null) return;
            String walletName = name.getText().trim();
            String password = pw.getText();
            ctx.runBusy("Creating your wallet…", () -> ctx.wallet.create(walletName, password), shell::showSeed);
        });
        HBox buttons = new HBox(10, back, Ui.spacer(), create);
        VBox form = new VBox(12, Ui.row("Wallet name", name), Ui.row("Password", pw), Ui.row("Repeat password", repeat),
                Ui.warningBox("The password protects the wallet file on this computer. It cannot be reset or recovered. "
                        + "Next you will see the wallet's seed words: they are the only backup."),
                error, buttons);
        form.setFillWidth(true);
        return frame(0, "Create a new wallet", null, form);
    }

    Node restoreForm() {
        TextField name = Ui.field("Wallet name");
        name.setText(freeName());
        TextArea seed = new TextArea();
        seed.setPromptText("The 25 seed words, separated by spaces");
        seed.setWrapText(true);
        seed.setPrefRowCount(3);
        seed.getStyleClass().add("wallet-input");
        TextField height = Ui.field("0");
        PasswordField pw = Ui.passwordField("At least " + WalletBackend.MIN_PASSWORD_LENGTH + " characters");
        PasswordField repeat = Ui.passwordField("Repeat the password");
        Label error = Ui.label("", "error-text");
        Button back = Ui.button("Back", shell::showStart);
        Button restore = Ui.primaryButton("Restore wallet", () -> {
            String problem = checkPasswords(name.getText().trim(), pw.getText(), repeat.getText());
            String words = seed.getText().trim();
            long restoreHeight = 0;
            if (problem == null && words.split("\\s+").length < 12) problem = "Enter all the seed words.";
            if (problem == null && !height.getText().isBlank()) {
                try {
                    restoreHeight = Long.parseLong(height.getText().trim());
                    if (restoreHeight < 0) problem = "The block height cannot be negative.";
                } catch (NumberFormatException e) {
                    problem = "The block height must be a number.";
                }
            }
            error.setText(problem == null ? "" : problem);
            if (problem != null) return;
            String walletName = name.getText().trim();
            String password = pw.getText();
            long from = restoreHeight;
            ctx.runBusy("Restoring your wallet. Reading the chain can take a while…", () -> {
                ctx.wallet.restore(walletName, password, words, from);
                return true;
            }, ok -> {
                seed.clear();
                shell.showMainOrMiningStep();
            });
        });
        HBox buttons = new HBox(10, back, Ui.spacer(), restore);
        VBox form = new VBox(12, Ui.row("Wallet name", name), Ui.row("Seed words", seed),
                Ui.row("Start reading at block (optional)", height,
                        Ui.label("Leave 0 if unsure. A height shortly before the wallet's first payment makes the restore faster.", "wallet-hint")),
                Ui.row("New password", pw), Ui.row("Repeat password", repeat),
                Ui.label("Only restore seed words that a Veylorah wallet created.", "wallet-hint"),
                error, buttons);
        form.setFillWidth(true);
        return frame(0, "Restore from seed words", null, form);
    }
}
