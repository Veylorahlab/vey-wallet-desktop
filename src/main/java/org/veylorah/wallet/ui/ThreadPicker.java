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

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.veylorah.wallet.core.Settings;

import java.util.function.IntConsumer;

/**
 * "Threads: N of M": how many CPU threads to mine with. A slider and - / + buttons from 1 to the number of logical
 * cores; the change is reported when the slider is released or a button is pressed.
 */
final class ThreadPicker {

    private final int max = Settings.logicalCores();
    private final Slider slider = new Slider(1, max, 1);
    private final Label title = Ui.label("", "mining-threads-title");
    private final VBox box;
    private boolean quiet;

    ThreadPicker(int current, IntConsumer onChange) {
        slider.setMajorTickUnit(Math.max(1, max / 4.0));
        slider.setMinorTickCount(0);
        slider.setSnapToTicks(false);
        slider.setBlockIncrement(1);
        slider.setShowTickMarks(true);
        slider.getStyleClass().add("mining-slider");
        HBox.setHgrow(slider, javafx.scene.layout.Priority.ALWAYS);
        Button minus = Ui.smallButton("−", () -> step(-1));
        Button plus = Ui.smallButton("+", () -> step(1));
        minus.getStyleClass().add("mining-step-button");
        plus.getStyleClass().add("mining-step-button");
        set(current);
        slider.valueProperty().addListener((o, a, b) -> {
            if (quiet) return;
            int n = (int) Math.round(b.doubleValue());
            refreshTitle(n);
            if (!slider.isValueChanging()) onChange.accept(n);
        });
        slider.valueChangingProperty().addListener((o, was, now) -> {
            if (!now && !quiet) onChange.accept((int) Math.round(slider.getValue()));
        });
        HBox row = new HBox(10, minus, slider, plus);
        row.setAlignment(Pos.CENTER);
        Label hint = Ui.label("More threads means faster mining, but a hotter, louder and slower computer. "
                + "Half of your " + max + " logical cores (" + Settings.defaultThreads() + ") is a good start. "
                + "You can change this while mining; the miner restarts for a moment.", "wallet-hint");
        box = new VBox(8, title, row, hint);
    }

    private void step(int delta) {
        int n = Math.max(1, Math.min(max, (int) Math.round(slider.getValue()) + delta));
        slider.setValue(n); // the value listener reports it
    }

    /** Shows a value without reporting it. */
    void set(int threads) {
        quiet = true;
        slider.setValue(Math.max(1, Math.min(max, threads)));
        quiet = false;
        refreshTitle(threads);
    }

    int value() {
        return (int) Math.round(slider.getValue());
    }

    private void refreshTitle(int n) {
        title.setText("Threads: " + Math.max(1, Math.min(max, n)) + " of " + max);
    }

    VBox node() {
        return box;
    }

    /** For the tests: moves the slider as the user would. */
    void choose(int n) {
        slider.setValue(n);
    }
}
