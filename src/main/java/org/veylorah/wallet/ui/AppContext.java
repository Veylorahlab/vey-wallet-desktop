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
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.core.WalletBackend;
import org.veylorah.wallet.mining.MiningController;
import org.veylorah.wallet.mining.NodeManager;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * What the screens share: the wallet, the settings, the latest status, one worker thread for wallet calls and the
 * layer that shows dialogs over the current screen.
 */
public final class AppContext {

    public final WalletBackend wallet;
    public final Settings settings;
    /** Null in tests that do not mine. */
    public final MiningController mining;
    /** The app's own node, or null. */
    public final NodeManager node;
    /** The open wallet's main address, kept so that mining continues while the wallet is locked. */
    public volatile String miningAddress;
    public final StackPane root = new StackPane();
    public final ObjectProperty<WalletBackend.Status> status = new SimpleObjectProperty<>();
    /** Changes whenever wallet data may have changed, so open screens reload. */
    public final ObjectProperty<Object> dataChanged = new SimpleObjectProperty<>(new Object());

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wallet-calls");
        t.setDaemon(true);
        return t;
    });
    /** When true (tests), wallet calls run at once on the calling thread. */
    public boolean synchronous;

    public AppContext(WalletBackend wallet, Settings settings) {
        this(wallet, settings, null, null);
    }

    public AppContext(WalletBackend wallet, Settings settings, MiningController mining, NodeManager node) {
        this.wallet = wallet;
        this.settings = settings;
        this.mining = mining;
        this.node = node;
    }

    /** Reads the wallet's main address (the wallet must be open). */
    public void rememberMiningAddress() {
        run(() -> wallet.addresses().get(0).address(), a -> miningAddress = a, e -> { });
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Wallet calls off the JavaFX thread
    ///////////////////////////////////////////////////////////////////////////////////////////

    public <T> void run(Callable<T> call, Consumer<T> onDone, Consumer<Throwable> onError) {
        if (synchronous) {
            try {
                onDone.accept(call.call());
            } catch (Exception e) {
                onError.accept(e);
            }
            return;
        }
        worker.submit(() -> {
            try {
                T result = call.call();
                Platform.runLater(() -> onDone.accept(result));
            } catch (Throwable t) {
                Platform.runLater(() -> onError.accept(t));
            }
        });
    }

    /** Like {@link #run} with a "please wait" layer over the screen and an error dialog on failure. */
    public <T> void runBusy(String what, Callable<T> call, Consumer<T> onDone) {
        Node busy = busyLayer(what);
        root.getChildren().add(busy);
        run(call, result -> {
            root.getChildren().remove(busy);
            onDone.accept(result);
        }, error -> {
            root.getChildren().remove(busy);
            showError(Ui.message(error));
        });
    }

    public void refreshStatus() {
        run(wallet::refresh, s -> {
            status.set(s);
            dataChanged.set(new Object());
        }, e -> { });
    }

    public void shutdown() {
        worker.shutdownNow();
        if (mining != null) mining.close();
        if (node != null) node.stop();
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Dialogs
    ///////////////////////////////////////////////////////////////////////////////////////////

    private Node busyLayer(String what) {
        ProgressIndicator indicator = new ProgressIndicator();
        indicator.setMaxSize(42, 42);
        VBox box = new VBox(14, indicator, Ui.label(what, "wallet-busy-label"));
        box.setAlignment(Pos.CENTER);
        StackPane layer = new StackPane(box);
        layer.getStyleClass().add("wallet-dim");
        return layer;
    }

    /** Shows {@code content} in a dialog card over the screen. Returns the action that closes it. */
    public Runnable showDialog(String title, String kind, Node content, Button... buttons) {
        Label headline = Ui.label(title, "popup-headline", "wallet-dialog-title");
        if (kind != null) headline.getStyleClass().add("wallet-dialog-" + kind);
        HBox buttonBar = new HBox(10, buttons);
        buttonBar.setAlignment(Pos.CENTER_RIGHT);
        VBox card = new VBox(16, headline, content, buttonBar);
        card.getStyleClass().addAll("popup-bg", "wallet-dialog");
        card.setPadding(new Insets(26, 30, 22, 30));
        card.setMaxWidth(620);
        card.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        StackPane layer = new StackPane(card);
        layer.getStyleClass().add("wallet-dim");
        root.getChildren().add(layer);
        return () -> root.getChildren().remove(layer);
    }

    public void showInfo(String title, String text) {
        Runnable[] close = new Runnable[1];
        Button ok = Ui.primaryButton("OK", () -> close[0].run());
        close[0] = showDialog(title, null, Ui.label(text), ok);
    }

    public void showError(String text) {
        Runnable[] close = new Runnable[1];
        Button ok = Ui.primaryButton("OK", () -> close[0].run());
        close[0] = showDialog("That did not work", "error", Ui.label(text), ok);
    }

    public void confirm(String title, String text, String actionLabel, Runnable action) {
        Runnable[] close = new Runnable[1];
        Button cancel = Ui.button("Cancel", () -> close[0].run());
        Button ok = Ui.primaryButton(actionLabel, () -> {
            close[0].run();
            action.run();
        });
        close[0] = showDialog(title, "warning", Ui.label(text), cancel, ok);
    }
}
