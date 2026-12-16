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
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.veylorah.wallet.Launcher;
import org.veylorah.wallet.core.AppDirs;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.core.WalletService;

import java.io.IOException;

/** Settings: which node the wallet uses, Tor, locking, password, seed words. */
final class SettingsView {

    private final Shell shell;
    private final AppContext ctx;
    private final Settings settings;
    private final ScrollPane root;

    private final RadioButton localNode = new RadioButton();
    private final RadioButton remoteNode = new RadioButton("A remote node");
    private final TextField host = Ui.field("Host name, IP address or .onion address");
    private final TextField port = Ui.field("Port");
    private final CheckBox tor = new CheckBox("Reach the remote node through Tor");
    private final TextField torHost = Ui.field("127.0.0.1");
    private final TextField torPort = Ui.field("9050");
    private final TextField lockMinutes = Ui.field("10");
    private final Label error = Ui.label("", "error-text");

    SettingsView(Shell shell) {
        this.shell = shell;
        this.ctx = shell.ctx;
        this.settings = ctx.settings;

        ToggleGroup group = new ToggleGroup();
        localNode.setText("A node on this computer (127.0.0.1:" + settings.localPort() + ")");
        localNode.setToggleGroup(group);
        remoteNode.setToggleGroup(group);
        localNode.getStyleClass().add("wallet-check");
        remoteNode.getStyleClass().add("wallet-check");
        tor.getStyleClass().add("wallet-check");
        (settings.nodeMode == Settings.NodeMode.REMOTE ? remoteNode : localNode).setSelected(true);
        host.setText(settings.remoteHost);
        port.setText(Integer.toString(settings.remotePort));
        port.setMaxWidth(110);
        tor.setSelected(settings.useTor);
        torHost.setText(settings.torHost);
        torPort.setText(Integer.toString(settings.torPort));
        torPort.setMaxWidth(110);
        lockMinutes.setText(Integer.toString(settings.lockMinutes));
        lockMinutes.setMaxWidth(110);
        host.disableProperty().bind(remoteNode.selectedProperty().not());
        port.disableProperty().bind(remoteNode.selectedProperty().not());
        torHost.disableProperty().bind(tor.selectedProperty().not());
        torPort.disableProperty().bind(tor.selectedProperty().not());

        VBox node = Ui.card("Node",
                Ui.label("The wallet reads the Veylorah chain through a node. Your own node on this computer (veylorahd) is the most private choice. "
                        + "A remote node sees which blocks you ask for and your network address, but never your keys.", "wallet-hint"),
                localNode, remoteNode, Ui.hbox(10, Ui.grow(host), port));
        VBox torCard = Ui.card("Tor",
                Ui.label("With this on, the connection to a remote node goes through the Tor SOCKS proxy below, so the node does not see your "
                        + "network address. Tor must already be running on this computer (the Tor service uses port 9050, Tor Browser 9150). "
                        + "A node on this computer is always reached directly.", "wallet-hint"),
                tor, Ui.row("Tor SOCKS proxy", Ui.hbox(10, Ui.grow(torHost), torPort)));
        VBox security = Ui.card("Security",
                Ui.row("Lock the wallet after this many minutes without activity (0 = never)", lockMinutes),
                Ui.hbox(10, Ui.button("Change password", this::changePassword), Ui.button("Show seed words", this::showSeed)));
        Button save = Ui.primaryButton("Save settings", this::save);
        VBox about = Ui.card("About",
                Ui.label("VEY Wallet " + Launcher.version() + " · " + settings.network().displayName + "\nWallet files: "
                        + AppDirs.walletDir(settings.network()), "wallet-hint"),
                Ui.label("VEY Wallet is free software under the GNU Affero General Public License, version 3, without any warranty. "
                        + "It is derived from the wallet of the Cairnport desktop app, which is based on Haveno and Bisq. "
                        + "Source code: " + Launcher.SOURCE_URL, "wallet-hint"));

        VBox column = new VBox(18, node, torCard, security, error, Ui.hbox(10, Ui.spacer(), save), about);
        column.setMaxWidth(760);
        StackPane pane = new StackPane(column);
        pane.setAlignment(Pos.TOP_CENTER);
        pane.setPadding(new Insets(20, 24, 24, 24));
        root = new ScrollPane(pane);
        root.setFitToWidth(true);
        root.getStyleClass().add("wallet-scroll");
    }

    Node node() {
        return root;
    }

    private static int number(TextField field, int fallback) {
        try {
            return Integer.parseInt(field.getText().trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void save() {
        Settings.NodeMode oldMode = settings.nodeMode;
        String oldNode = settings.nodeAddress();
        String oldProxy = String.valueOf(settings.proxyAddress());
        Settings.NodeMode mode = remoteNode.isSelected() ? Settings.NodeMode.REMOTE : Settings.NodeMode.LOCAL;
        Settings candidate = new Settings(null, settings.network());
        candidate.nodeMode = mode;
        candidate.remoteHost = host.getText().trim();
        candidate.remotePort = number(port, -1);
        candidate.useTor = tor.isSelected();
        candidate.torHost = torHost.getText().trim();
        candidate.torPort = number(torPort, -1);
        candidate.lockMinutes = number(lockMinutes, -1);
        String problem = candidate.validate();
        error.setText(problem == null ? "" : problem);
        if (problem != null) return;

        settings.nodeMode = mode;
        settings.remoteHost = candidate.remoteHost;
        settings.remotePort = candidate.remotePort;
        settings.useTor = candidate.useTor;
        settings.torHost = candidate.torHost;
        settings.torPort = candidate.torPort;
        settings.lockMinutes = candidate.lockMinutes;
        try {
            settings.save();
        } catch (IOException e) {
            ctx.showError("The settings could not be saved: " + e.getMessage());
            return;
        }
        boolean connectionChanged = oldMode != settings.nodeMode || !oldNode.equals(settings.nodeAddress())
                || !oldProxy.equals(String.valueOf(settings.proxyAddress()));
        if (!connectionChanged) {
            ctx.showInfo("Settings saved", "Your settings are saved.");
            return;
        }
        ctx.confirm("Use the new connection now?", "The wallet locks and connects again with the new node settings. You will need your password.",
                "Lock and reconnect", () -> ctx.runBusy("Restarting the wallet service…", () -> {
                    ctx.wallet.restart();
                    return true;
                }, ok -> shell.showStart()));
    }

    private void changePassword() {
        PasswordField old = Ui.passwordField("Current password");
        PasswordField pw = Ui.passwordField("At least " + WalletBackend.MIN_PASSWORD_LENGTH + " characters");
        PasswordField repeat = Ui.passwordField("Repeat the new password");
        Label problem = Ui.label("", "error-text");
        VBox body = new VBox(12, Ui.row("Current password", old), Ui.row("New password", pw), Ui.row("Repeat new password", repeat), problem);
        body.setPrefWidth(460);
        Runnable[] close = new Runnable[1];
        Button cancel = Ui.button("Cancel", () -> close[0].run());
        Button change = Ui.primaryButton("Change password", () -> {
            try {
                WalletService.checkNewPassword(pw.getText());
            } catch (IllegalArgumentException e) {
                problem.setText(e.getMessage());
                return;
            }
            if (!pw.getText().equals(repeat.getText())) {
                problem.setText("The two new passwords are not the same.");
                return;
            }
            String oldPassword = old.getText();
            String newPassword = pw.getText();
            ctx.run(() -> {
                ctx.wallet.changePassword(oldPassword, newPassword);
                return true;
            }, ok -> {
                close[0].run();
                ctx.showInfo("Password changed", "Use the new password from now on. The seed words stay the same.");
            }, e -> problem.setText(Ui.message(e).toLowerCase().contains("password") ? "The current password is wrong." : Ui.message(e)));
        });
        close[0] = ctx.showDialog("Change password", null, body, cancel, change);
    }

    /** The seed is shown again only after the password was entered. */
    private void showSeed() {
        PasswordField password = Ui.passwordField("Password");
        Label problem = Ui.label("", "error-text");
        VBox body = new VBox(12, Ui.label("Make sure nobody can see your screen. Enter your password to show the seed words."),
                Ui.row("Password", password), problem);
        body.setPrefWidth(460);
        Runnable[] close = new Runnable[1];
        Button cancel = Ui.button("Cancel", () -> close[0].run());
        Button show = Ui.primaryButton("Show seed words", () -> {
            String pw = password.getText();
            ctx.run(() -> ctx.wallet.checkPassword(pw) ? ctx.wallet.seed() : null, seed -> {
                if (seed == null) {
                    password.clear();
                    problem.setText("Wrong password.");
                    return;
                }
                close[0].run();
                Runnable[] closeSeed = new Runnable[1];
                Button copy = Ui.button("Copy (cleared after 60 s)", () -> Ui.copySecret(seed));
                Button done = Ui.primaryButton("Hide", () -> closeSeed[0].run());
                closeSeed[0] = ctx.showDialog("Seed words", "warning", new VBox(14, SeedView.wordGrid(seed), SeedView.warning()), copy, done);
            }, e -> problem.setText(Ui.message(e)));
        });
        password.setOnAction(e -> show.fire());
        close[0] = ctx.showDialog("Show seed words", "warning", body, cancel, show);
    }
}
