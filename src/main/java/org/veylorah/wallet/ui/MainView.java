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
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import org.veylorah.wallet.Launcher;
import org.veylorah.wallet.core.Amounts;
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.mining.Format;
import org.veylorah.wallet.mining.MiningSnapshot;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The open wallet: Cairnport's main layout (top navigation with the balance, content, status footer) with only the
 * wallet sections.
 */
public final class MainView {

    public enum Section { RECEIVE, SEND, HISTORY, MINING, CONTACTS, SETTINGS }

    private final Shell shell;
    private final AppContext ctx;
    private final BorderPane root = new BorderPane();
    private final StackPane content = new StackPane();
    private final ToggleGroup navGroup = new ToggleGroup();
    private final Map<Section, ToggleButton> navButtons = new LinkedHashMap<>();
    private final Label available = Ui.label("…", "nav-balance-display");
    private final Label pending = Ui.label("…", "nav-balance-display");
    private final Label total = Ui.label("…", "nav-balance-display");
    private final Label statusDot = new Label("●");
    private final Label statusText = Ui.label("Connecting…", "wallet-footer-text");
    private final Label miningText = Ui.label("", "wallet-footer-text", "mining-footer-text");
    private final java.util.function.Consumer<MiningSnapshot> miningListener = s -> Platform.runLater(() -> showMining(s));
    private SendView sendView;

    MainView(Shell shell) {
        this.shell = shell;
        this.ctx = shell.ctx;
        root.setTop(navigation());
        root.setCenter(content);
        root.setBottom(footer());
        content.getStyleClass().add("content-pane");
        ctx.status.addListener((o, old, status) -> showStatus(status));
        if (ctx.status.get() != null) showStatus(ctx.status.get());
        show(Section.RECEIVE);
    }

    Node node() {
        return root;
    }

    private Node navigation() {
        ImageView mark = new ImageView(Shell.image("mark-128.png"));
        mark.setFitWidth(38);
        mark.setFitHeight(38);
        Rectangle clip = new Rectangle(38, 38);
        clip.setArcWidth(12);
        clip.setArcHeight(12);
        mark.setClip(clip);
        Label wordmark = Ui.label("VEY WALLET", "wallet-wordmark");
        HBox logo = new HBox(10, mark, wordmark);
        logo.setAlignment(Pos.CENTER_LEFT);
        logo.setPadding(new Insets(0, 18, 0, 20));

        HBox primary = new HBox(4,
                navButton(Section.RECEIVE, "Receive", "nav-button"),
                navButton(Section.SEND, "Send", "nav-button"),
                navButton(Section.HISTORY, "History", "nav-button"),
                navButton(Section.MINING, "Mining", "nav-button"),
                navButton(Section.CONTACTS, "Address book", "nav-button"));
        primary.getStyleClass().add("nav-primary");
        primary.setAlignment(Pos.CENTER_LEFT);

        HBox balances = new HBox(22, balanceBox("Available", available), separator(), balanceBox("Pending", pending),
                separator(), balanceBox("Total", total));
        balances.getStyleClass().add("nav-price-balance");
        balances.setAlignment(Pos.CENTER);

        ToggleButton settings = navButton(Section.SETTINGS, "Settings", "nav-secondary-button");
        ToggleButton lock = new ToggleButton("Lock");
        lock.getStyleClass().setAll("nav-secondary-button");
        lock.setOnAction(e -> {
            lock.setSelected(false);
            shell.lock();
        });
        HBox secondary = new HBox(6, settings, lock);
        secondary.getStyleClass().add("nav-secondary");
        secondary.setAlignment(Pos.CENTER_RIGHT);
        secondary.setPadding(new Insets(0, 16, 0, 10));

        HBox bar = new HBox(logo, primary, Ui.spacer(), balances, secondary);
        bar.getStyleClass().add("top-navigation");
        bar.setAlignment(Pos.CENTER);
        bar.setMinHeight(64);
        return bar;
    }

    private static Separator separator() {
        Separator s = new Separator(javafx.geometry.Orientation.VERTICAL);
        s.setMaxHeight(26);
        return s;
    }

    private static VBox balanceBox(String title, Label value) {
        VBox box = new VBox(value, Ui.label(title, "nav-balance-label"));
        box.getStyleClass().add("nav-balance-box");
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private ToggleButton navButton(Section section, String text, String styleClass) {
        ToggleButton button = new ToggleButton(text);
        button.getStyleClass().setAll(styleClass);
        button.setToggleGroup(navGroup);
        button.setOnAction(e -> show(section));
        navButtons.put(section, button);
        return button;
    }

    private Node footer() {
        statusDot.getStyleClass().add("wallet-status-dot");
        Label version = Ui.label("VEY Wallet " + Launcher.version() + " · " + ctx.settings.network().displayName
                + " · " + ctx.wallet.walletName(), "wallet-footer-text");
        HBox box = new HBox(8, statusDot, statusText, Ui.spacer(), miningText, version);
        miningText.setPadding(new Insets(0, 14, 0, 0));
        if (ctx.mining != null) {
            ctx.mining.addListener(miningListener);
            showMining(ctx.mining.snapshot());
        }
        box.setId("footer-pane");
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(6, 16, 6, 16));
        box.getStyleClass().add("wallet-footer");
        return box;
    }

    private void showMining(MiningSnapshot s) {
        miningText.setText(switch (s.state()) {
            case RUNNING -> "Mining " + Format.hashrate(s.hashrate());
            case STARTING, SYNCING -> "Mining: starting";
            case PAUSED -> "Mining paused";
            case ERROR -> "Mining problem";
            default -> "";
        });
    }

    /** Called when the wallet is locked or closed. */
    void detach() {
        if (ctx.mining != null) ctx.mining.removeListener(miningListener);
    }

    private void showStatus(WalletBackend.Status status) {
        if (status == null) return;
        available.setText(Amounts.formatWithTicker(status.unlocked()));
        pending.setText(Amounts.formatWithTicker(status.pending()));
        total.setText(Amounts.formatWithTicker(status.balance()));
        statusDot.getStyleClass().removeAll("wallet-status-ok", "wallet-status-off");
        statusDot.getStyleClass().add(status.connected() ? "wallet-status-ok" : "wallet-status-off");
        String node = ctx.settings.nodeIsLocal() ? "node on this computer" : ctx.settings.nodeAddress()
                + (ctx.settings.proxyAddress() != null ? " through Tor" : "");
        statusText.setText(status.connected()
                ? "Synchronised to block " + status.height() + " · " + node
                : (status.message().isEmpty() ? "Not connected" : status.message()) + " · " + node
                + (status.height() > 0 ? " · last block read: " + status.height() : ""));
    }

    public void show(Section section) {
        navButtons.get(section).setSelected(true);
        Supplier<Node> view = switch (section) {
            case RECEIVE -> () -> new ReceiveView(ctx).node();
            case SEND -> () -> {
                sendView = new SendView(ctx);
                return sendView.node();
            };
            case HISTORY -> () -> new HistoryView(ctx).node();
            case MINING -> () -> new MiningView(ctx).node();
            case CONTACTS -> () -> new ContactsView(ctx, this).node();
            case SETTINGS -> () -> new SettingsView(shell).node();
        };
        content.getChildren().setAll(view.get());
    }

    /** Opens the send form with an address filled in (from the address book). */
    void sendTo(String address) {
        show(Section.SEND);
        sendView.setAddress(address);
    }
}
