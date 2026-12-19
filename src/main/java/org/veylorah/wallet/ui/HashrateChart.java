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

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;
import org.veylorah.wallet.mining.Format;
import org.veylorah.wallet.mining.MiningController;

import java.util.List;

/** Hash rate over the last minutes as a line with a soft area under it, in the brand colours. */
final class HashrateChart extends Pane {

    private static final Color MINT = Color.web("#bcf799");
    private static final Color TEAL = Color.web("#7ce8d8");
    private static final Color LINE = Color.web("#254144");
    private static final Color MUTED = Color.web("#a2b8b6");

    private final Canvas canvas = new Canvas();
    private List<Double> data = List.of();

    HashrateChart() {
        getChildren().add(canvas);
        setMinHeight(170);
        setPrefHeight(210);
    }

    @Override
    protected void layoutChildren() {
        canvas.setWidth(Math.max(0, getWidth()));
        canvas.setHeight(Math.max(0, getHeight()));
        draw();
    }

    void setData(List<Double> samples) {
        data = samples;
        draw();
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w < 50 || h < 50) return;
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        double left = 66;
        double right = 14;
        double top = 12;
        double bottom = 26;
        double pw = w - left - right;
        double ph = h - top - bottom;
        double max = 0;
        for (double d : data) max = Math.max(max, d);
        double top1 = niceMax(max);
        g.setFont(Font.font("IBM Plex Sans", 11));
        g.setTextAlign(TextAlignment.RIGHT);
        for (int i = 0; i <= 4; i++) {
            double y = top + ph - ph * i / 4.0;
            g.setStroke(LINE);
            g.setLineWidth(1);
            g.strokeLine(left, y, left + pw, y);
            g.setFill(MUTED);
            g.fillText(max <= 0 && i > 0 ? "" : Format.hashrate(top1 * i / 4.0), left - 8, y + 4);
        }
        g.setTextAlign(TextAlignment.LEFT);
        g.setFill(MUTED);
        int window = Math.max(60, data.size());
        g.fillText(window >= 120 ? Math.round(window / 60.0) + " min ago" : window + " s ago", left, h - 7);
        g.setTextAlign(TextAlignment.RIGHT);
        g.fillText("now", left + pw, h - 7);
        if (data.size() < 2 || max <= 0) {
            g.setTextAlign(TextAlignment.CENTER);
            g.setFill(MUTED);
            g.setFont(Font.font("IBM Plex Sans", 13));
            g.fillText(data.isEmpty() ? "Start mining to see your hash rate here." : "Waiting for the first hash rate reading…",
                    left + pw / 2, top + ph / 2);
            return;
        }
        int n = data.size();
        double[] xs = new double[n];
        double[] ys = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = left + pw * (i + (window - n)) / (double) (window - 1);
            ys[i] = top + ph - ph * Math.min(1.0, data.get(i) / top1);
        }
        double[] ax = new double[n + 2];
        double[] ay = new double[n + 2];
        System.arraycopy(xs, 0, ax, 0, n);
        System.arraycopy(ys, 0, ay, 0, n);
        ax[n] = xs[n - 1];
        ay[n] = top + ph;
        ax[n + 1] = xs[0];
        ay[n + 1] = top + ph;
        g.setFill(new LinearGradient(0, top, 0, top + ph, false, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#bcf799", 0.38)), new Stop(1, Color.web("#7ce8d8", 0.0))));
        g.fillPolygon(ax, ay, n + 2);
        g.setStroke(new LinearGradient(left, 0, left + pw, 0, false, CycleMethod.NO_CYCLE, new Stop(0, TEAL), new Stop(1, MINT)));
        g.setLineWidth(2.2);
        g.setLineJoin(StrokeLineJoin.ROUND);
        g.setLineCap(StrokeLineCap.ROUND);
        g.strokePolyline(xs, ys, n);
        g.setFill(Color.web("#bcf799", 0.25));
        g.fillOval(xs[n - 1] - 7, ys[n - 1] - 7, 14, 14);
        g.setFill(MINT);
        g.fillOval(xs[n - 1] - 3.5, ys[n - 1] - 3.5, 7, 7);
    }

    /** A round upper limit for the axis. */
    static double niceMax(double max) {
        if (max <= 0) return 4;
        double magnitude = Math.pow(10, Math.floor(Math.log10(max)));
        double f = max / magnitude;
        double nice = f <= 1 ? 1 : f <= 2 ? 2 : f <= 4 ? 4 : f <= 5 ? 5 : 10;
        return nice * magnitude;
    }

    static int window() {
        return MiningController.HISTORY;
    }
}
