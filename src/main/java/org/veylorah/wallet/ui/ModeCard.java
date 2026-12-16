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

import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.util.List;

/** A choice card: a title and a few lines, one of a group of which exactly one is selected. */
final class ModeCard extends VBox {

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    private boolean selected;

    ModeCard(String title, String text, List<ModeCard> group, Runnable onChosen) {
        super(5);
        Label t = Ui.label(title, "mining-mode-title");
        Label d = Ui.label(text, "mining-mode-text");
        getChildren().addAll(t, d);
        getStyleClass().add("mining-mode-card");
        setPadding(new Insets(12, 14, 12, 14));
        setMinHeight(USE_PREF_SIZE);
        group.add(this);
        setOnMouseClicked(e -> {
            if (isDisabled() || selected) return;
            choose(group);
            onChosen.run();
        });
    }

    void choose(List<ModeCard> group) {
        for (ModeCard c : group) c.setSelected(c == this);
    }

    void setSelected(boolean value) {
        selected = value;
        pseudoClassStateChanged(SELECTED, value);
    }

    boolean isSelected() {
        return selected;
    }
}
