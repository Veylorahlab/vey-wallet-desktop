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
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** The seed words with the backup warning. */
final class SeedView {

    private SeedView() {
    }

    static GridPane wordGrid(String seed) {
        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        String[] words = seed.trim().split("\\s+");
        int columns = 5;
        for (int i = 0; i < words.length; i++) {
            Label number = Ui.label(Integer.toString(i + 1), "wallet-seed-number");
            Label word = Ui.label(words[i], "wallet-seed-word");
            HBox cell = new HBox(6, number, word);
            cell.setAlignment(Pos.CENTER_LEFT);
            cell.getStyleClass().add("wallet-seed-cell");
            cell.setMinWidth(112);
            grid.add(cell, i % columns, i / columns);
        }
        return grid;
    }

    static Node warning() {
        return Ui.warningBox("Write these words down on paper, in this order, and keep the paper somewhere safe.\n"
                + "• Anyone who sees these words can take all your VEY.\n"
                + "• If this computer is lost and you do not have the words, your VEY is gone. Nobody can recover it.\n"
                + "• Do not photograph them, and do not store them in email, chat or cloud storage.");
    }

    static Node afterCreate(Shell shell, String seed) {
        CheckBox done = new CheckBox("I have written the seed words down and checked them.");
        done.getStyleClass().add("wallet-check");
        Button copy = Ui.smallButton("Copy (cleared after 60 s)", () -> Ui.copySecret(seed));
        Button next = Ui.primaryButton("Open my wallet", shell::showMainOrMiningStep);
        next.disableProperty().bind(done.selectedProperty().not());
        HBox buttons = new HBox(10, copy, Ui.spacer(), next);
        buttons.setAlignment(Pos.CENTER_LEFT);
        VBox card = new VBox(16,
                Ui.label("Your seed words", "wizard-header-title", "wallet-start-title"),
                Ui.label("This is the only time the wallet shows them without asking. They are the backup of this wallet.", "wizard-header-subtitle"),
                wordGrid(seed), warning(), done, buttons);
        card.getStyleClass().add("wizard-card");
        card.setMaxWidth(700);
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
}
