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
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.veylorah.wallet.core.Settings;

import java.io.IOException;

/** The last step of the first-run wizard: choose how to mine, how many threads, and start with one click. */
final class MiningWizard {

    private final Shell shell;
    private final AppContext ctx;
    private final java.util.List<ModeCard> group = new java.util.ArrayList<>();
    private ModeCard pool;
    private ModeCard solo;
    private final Label error = Ui.label("", "error-text");

    MiningWizard(Shell shell) {
        this.shell = shell;
        this.ctx = shell.ctx;
    }

    Node node() {
        pool = new ModeCard("Mine now", "Join the VEY pool. Starts in a few seconds and you see results as soon as shares are accepted.", group, () -> { });
        solo = new ModeCard("Mine solo with my own node", "Run your own node on this computer and mine on your own. The node must download the chain first, and blocks are rare on a small computer.", group, () -> { });
        (ctx.settings.miningMode == Settings.MiningMode.SOLO ? solo : pool).setSelected(true);
        HBox.setHgrow(pool, Priority.ALWAYS);
        HBox.setHgrow(solo, Priority.ALWAYS);
        pool.setMaxWidth(Double.MAX_VALUE);
        solo.setMaxWidth(Double.MAX_VALUE);
        pool.setPrefWidth(10);
        solo.setPrefWidth(10);
        ThreadPicker threads = new ThreadPicker(ctx.settings.effectiveThreads(), ctx.mining::setThreads);

        Button later = Ui.button("Not now", () -> finish(false));
        Button start = Ui.primaryButton("Start mining", () -> finish(true));
        HBox buttons = new HBox(10, later, Ui.spacer(), start);
        VBox card = new VBox(16,
                Ui.label("Start mining?", "wizard-header-title", "wallet-start-title"),
                Ui.label("Your wallet is ready. You can mine VEY to it with this computer. It is optional and you can start or stop at any time in the Mining screen.", "wizard-header-subtitle"),
                new HBox(12, pool, solo), threads.node(),
                Ui.label("Mining uses electricity and processing power, and rewards are never guaranteed. This app does not estimate earnings.", "wallet-hint"),
                error, buttons);
        card.getStyleClass().add("wizard-card");
        card.setMaxWidth(720);
        card.setMaxHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        card.setPadding(new Insets(28, 36, 28, 36));
        StackPane pane = new StackPane(card);
        pane.setPadding(new Insets(24));
        ScrollPane scroll = new ScrollPane(pane);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.getStyleClass().add("wallet-scroll");
        return scroll;
    }

    private void finish(boolean start) {
        ctx.settings.miningWizardDone = true;
        if (start) ctx.settings.miningMode = solo.isSelected() ? Settings.MiningMode.SOLO : Settings.MiningMode.POOL;
        try {
            ctx.settings.save();
        } catch (IOException e) {
            if (start) {
                error.setText("The settings could not be saved: " + e.getMessage());
                return;
            }
        }
        if (!start) {
            shell.showMain();
            return;
        }
        ctx.run(() -> ctx.wallet.addresses().get(0).address(), address -> {
            ctx.miningAddress = address;
            shell.showMain();
            shell.mainView().show(MainView.Section.MINING);
            ctx.mining.start();
        }, e -> error.setText(Ui.message(e)));
    }
}
