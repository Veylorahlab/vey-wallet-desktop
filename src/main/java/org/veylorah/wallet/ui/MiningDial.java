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

import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;
import org.veylorah.wallet.mining.MiningState;

/**
 * The big Start / Stop control: a button in the middle of a ring. The ring turns while mining, shows the sync progress
 * of the node in gold, and is dim when stopped.
 */
final class MiningDial extends StackPane {

    static final double SIZE = 270;

    private final Canvas canvas = new Canvas(SIZE, SIZE);
    private final Button button;
    private final AnimationTimer timer;
    private MiningState state = MiningState.STOPPED;
    private double progress;
    private double angle;
    private long lastNanos;

    MiningDial(Runnable onPress) {
        button = Ui.button("START\nMINING", onPress);
        button.getStyleClass().add("mining-big-button");
        button.setPrefSize(150, 150);
        button.setMinSize(150, 150);
        button.setMaxSize(150, 150);
        getChildren().addAll(canvas, button);
        setMinSize(SIZE, SIZE);
        setPrefSize(SIZE, SIZE);
        setMaxSize(SIZE, SIZE);
        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (lastNanos != 0) angle = (angle + (now - lastNanos) / 1e9 * speed()) % 360;
                lastNanos = now;
                draw(now);
            }
        };
        sceneProperty().addListener((o, a, scene) -> {
            if (scene == null) {
                timer.stop();
                lastNanos = 0;
            } else {
                timer.start();
            }
        });
        draw(0);
    }

    Button button() {
        return button;
    }

    void update(MiningState newState, double syncProgress) {
        state = newState;
        progress = syncProgress;
        boolean active = newState.active() || newState == MiningState.STOPPING;
        button.setText(newState == MiningState.STOPPED || newState == MiningState.ERROR ? "START\nMINING" : "STOP");
        button.getStyleClass().remove("mining-big-button-stop");
        if (!(newState == MiningState.STOPPED || newState == MiningState.ERROR)) button.getStyleClass().add("mining-big-button-stop");
        button.setDisable(newState == MiningState.STOPPING);
        if (!active) angle = angle % 360;
        draw(0);
    }

    private double speed() {
        return switch (state) {
            case RUNNING -> 70;
            case STARTING, SYNCING -> 150;
            case PAUSED -> 12;
            default -> 0;
        };
    }

    private Color ringColor() {
        return switch (state) {
            case RUNNING -> Color.web("#bcf799");
            case STARTING, SYNCING, PAUSED -> Color.web("#edce80");
            case ERROR -> Color.web("#ff8f8f");
            default -> Color.web("#376267");
        };
    }

    private void draw(long now) {
        GraphicsContext g = canvas.getGraphicsContext2D();
        double c = SIZE / 2;
        g.clearRect(0, 0, SIZE, SIZE);
        Color base = ringColor();
        boolean spinning = speed() > 0;
        double pulse = state == MiningState.RUNNING ? 0.5 + 0.5 * Math.sin(now / 1e9 * 2.2) : 0.3;
        // soft glow behind the ring
        g.setFill(new RadialGradient(0, 0, c, c, c, false, CycleMethod.NO_CYCLE,
                new Stop(0.55, Color.web("#0d2528", 0)), new Stop(0.8, Color.color(base.getRed(), base.getGreen(), base.getBlue(), spinning ? 0.10 + 0.10 * pulse : 0.04)),
                new Stop(1, Color.web("#0d2528", 0))));
        g.fillOval(0, 0, SIZE, SIZE);
        double r = 108;
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineWidth(10);
        g.setStroke(Color.web("#254144"));
        g.strokeOval(c - r, c - r, 2 * r, 2 * r);
        if (state == MiningState.SYNCING || (state == MiningState.STARTING && progress > 0 && progress < 1)) {
            g.setStroke(Color.web("#edce80", 0.25));
            g.strokeOval(c - r, c - r, 2 * r, 2 * r);
            g.setStroke(Color.web("#edce80"));
            g.strokeArc(c - r, c - r, 2 * r, 2 * r, 90, -360 * Math.max(0.02, progress), ArcType.OPEN);
        } else if (spinning) {
            // a comet: short arcs that fade out behind the head, so the ring seems to turn
            int segments = 70;
            for (int i = 0; i < segments; i++) {
                double fade = 1.0 - i / (double) segments;
                g.setStroke(Color.color(base.getRed(), base.getGreen(), base.getBlue(), Math.pow(fade, 1.6)));
                g.strokeArc(c - r, c - r, 2 * r, 2 * r, -(angle + i * 2.6), -2.9, ArcType.OPEN);
            }
        } else {
            g.setStroke(Color.color(base.getRed(), base.getGreen(), base.getBlue(), 0.55));
            g.strokeArc(c - r, c - r, 2 * r, 2 * r, 110, 60, ArcType.OPEN);
        }
        // inner thin ring
        g.setLineWidth(1.5);
        g.setStroke(Color.web("#254144"));
        double r2 = 90;
        g.strokeOval(c - r2, c - r2, 2 * r2, 2 * r2);
    }
}
