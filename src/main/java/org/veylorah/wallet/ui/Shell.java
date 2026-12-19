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

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.input.InputEvent;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.util.List;

/** The window's content: switches between the start screens and the main screen, and locks the wallet. */
public final class Shell {

    private static final String CSS = "/org/veylorah/wallet/css/";
    static final String IMAGES = "/org/veylorah/wallet/images/";

    public final AppContext ctx;
    private final StackPane content = new StackPane();
    private Timeline poller;
    private long lastActivity = System.nanoTime();
    private MainView mainView;

    public Shell(AppContext ctx) {
        this.ctx = ctx;
        content.getStyleClass().add("content-pane");
        ctx.root.getChildren().add(content);
    }

    public Scene createScene(double width, double height) {
        Scene scene = new Scene(ctx.root, width, height);
        for (String sheet : List.of("base.css", "theme-dark.css", "theme-vey.css", "wallet.css")) {
            scene.getStylesheets().add(Shell.class.getResource(CSS + sheet).toExternalForm());
        }
        scene.addEventFilter(InputEvent.ANY, e -> lastActivity = System.nanoTime());
        return scene;
    }

    public static Image image(String name) {
        return new Image(Shell.class.getResourceAsStream(IMAGES + name));
    }

    private void show(Node node) {
        content.getChildren().setAll(node);
    }

    public void showStart() {
        stopPolling();
        if (mainView != null) mainView.detach();
        mainView = null;
        show(new StartView(this).node());
    }

    public void showCreate() {
        show(new StartView(this).createForm());
    }

    public void showRestore() {
        show(new StartView(this).restoreForm());
    }

    /** The seed, shown once after creating a wallet. */
    public void showSeed(String seed) {
        show(SeedView.afterCreate(this, seed));
    }

    /** After creating or restoring the first wallet: the one-time "start mining?" step, then the wallet. */
    public void showMainOrMiningStep() {
        if (ctx.mining != null && !ctx.settings.miningWizardDone) {
            ctx.rememberMiningAddress();
            show(new MiningWizard(this).node());
        } else {
            showMain();
        }
    }

    public void showMain() {
        mainView = new MainView(this);
        ctx.rememberMiningAddress();
        show(mainView.node());
        ctx.refreshStatus();
        startPolling();
    }

    public MainView mainView() {
        return mainView;
    }

    /** Closes the wallet and goes back to the password screen. */
    public void lock() {
        stopPolling();
        ctx.runBusy("Locking the wallet…", () -> {
            ctx.wallet.lock();
            return true;
        }, done -> showStart());
    }

    private void startPolling() {
        stopPolling();
        lastActivity = System.nanoTime();
        poller = new Timeline(new KeyFrame(Duration.seconds(15), e -> {
            int minutes = ctx.settings.lockMinutes;
            if (minutes > 0 && System.nanoTime() - lastActivity > minutes * 60_000_000_000L) {
                lock();
            } else {
                ctx.refreshStatus();
            }
        }));
        poller.setCycleCount(Timeline.INDEFINITE);
        if (!ctx.synchronous) poller.play();
    }

    private void stopPolling() {
        if (poller != null) poller.stop();
        poller = null;
    }
}
