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
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.veylorah.wallet.core.Defaults;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.mining.Format;
import org.veylorah.wallet.mining.MiningController;
import org.veylorah.wallet.mining.MiningSnapshot;
import org.veylorah.wallet.mining.MiningState;
import org.veylorah.wallet.mining.ProcessLog;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/** The Mining screen: one big button, live numbers, the thread choice, the way of mining and the log. */
final class MiningView {

    private final AppContext ctx;
    private final MiningController mining;
    private final Settings settings;
    private final ScrollPane root;

    private final MiningDial dial;
    private final Label statusDot = new Label("●");
    private final Label statusText = Ui.label("", "mining-status-text");
    private final List<ModeCard> modeGroup = new java.util.ArrayList<>();
    private final ModeCard poolCard;
    private final ModeCard soloCard;
    private final ThreadPicker threads;
    private final CheckBox idleOnly = new CheckBox("Only mine when I am not using the computer");
    private final CheckBox powerOnly = new CheckBox("Only mine on mains power (not on battery)");
    private final Label conditionsNote = Ui.label("", "wallet-hint");

    private final Label hashNow = Ui.label("—", "mining-tile-value");
    private final Label hashAvg = Ui.label("—", "mining-tile-value");
    private final Label sharesOrBlocks = Ui.label("0", "mining-tile-value");
    private final Label sharesOrBlocksTitle = Ui.label("Shares accepted", "mining-tile-title");
    private final Label sharesSub = Ui.label("", "mining-tile-sub");
    private final Label uptime = Ui.label("00:00:00", "mining-tile-value");
    private final Label threadsTile = Ui.label("", "mining-tile-value");
    private final HashrateChart chart = new HashrateChart();

    private final VBox poolBox = new VBox(10);
    private final TextField poolHost = Ui.field("Pool address");
    private final TextField poolPort = Ui.field("Port");
    private final CheckBox poolTls = new CheckBox("Use TLS (encrypted connection)");
    private final Label poolError = Ui.label("", "error-text");
    private final VBox soloBox = new VBox(10);
    private final ProgressBar syncBar = new ProgressBar(0);
    private final Label syncText = Ui.label("", "wallet-hint");
    private final Label etaText = Ui.label("", "wallet-hint");
    private final TextArea logArea = new TextArea();
    private final TitledPane logPane;
    private final Timeline logTimer;
    private final Consumer<MiningSnapshot> listener = s -> Platform.runLater(() -> apply(s));

    MiningView(AppContext ctx) {
        this.ctx = ctx;
        this.mining = ctx.mining;
        this.settings = ctx.settings;

        dial = new MiningDial(this::toggle);
        statusDot.getStyleClass().add("mining-status-dot");

        poolCard = new ModeCard("Pool mining", "Join a pool and share the work. Steady, small, frequent results. Starts in seconds, no node needed.",
                modeGroup, () -> chooseMode(Settings.MiningMode.POOL));
        soloCard = new ModeCard("Solo, my own node", "Run your own node and mine on your own. Needs a fully synced node; blocks are rare on a small computer.",
                modeGroup, () -> chooseMode(Settings.MiningMode.SOLO));
        (settings.miningMode == Settings.MiningMode.SOLO ? soloCard : poolCard).setSelected(true);

        threads = new ThreadPicker(settings.effectiveThreads(), mining::setThreads);

        idleOnly.getStyleClass().add("wallet-check");
        powerOnly.getStyleClass().add("wallet-check");
        idleOnly.setSelected(settings.mineOnlyWhenIdle);
        powerOnly.setSelected(settings.mineOnlyOnPower);
        idleOnly.setOnAction(e -> saveOptions());
        powerOnly.setOnAction(e -> saveOptions());
        conditionsNote.setText("To keep the computer cool, mining uses a low priority and, by default, half of the cores. "
                + "Mining is paused while a condition above is not met and resumes by itself.");

        HBox titleRow = new HBox(10, statusDot, statusText);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        VBox controls = new VBox(14, titleRow, Ui.label("How to mine", "wallet-field-label"), new HBox(12, poolCard, soloCard),
                threads.node(), idleOnly, powerOnly, conditionsNote);
        poolCard.setMaxWidth(Double.MAX_VALUE);
        soloCard.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(poolCard, Priority.ALWAYS);
        HBox.setHgrow(soloCard, Priority.ALWAYS);
        poolCard.setPrefWidth(10);
        soloCard.setPrefWidth(10);
        HBox top = new HBox(28, new StackPane(dial), controls);
        top.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(controls, Priority.ALWAYS);
        VBox topCard = Ui.card(null, top);

        FlowPane tiles = new FlowPane(14, 14);
        tiles.getChildren().addAll(tile(Ui.label("Hash rate now", "mining-tile-title"), hashNow, null),
                tile(Ui.label("Average this run", "mining-tile-title"), hashAvg, null),
                tile(sharesOrBlocksTitle, sharesOrBlocks, sharesSub),
                tile(Ui.label("Time mining", "mining-tile-title"), uptime, null),
                tile(Ui.label("Threads in use", "mining-tile-title"), threadsTile, null));

        VBox chartCard = Ui.card("Hash rate over time", chart);

        poolHost.setText(settings.poolHost);
        poolPort.setText(Integer.toString(settings.poolPort));
        poolPort.setMaxWidth(110);
        poolTls.getStyleClass().add("wallet-check");
        poolTls.setSelected(settings.poolTls);
        Button resetPool = Ui.smallButton("Use the " + Defaults.POOL_NAME, () -> {
            poolHost.setText(Defaults.POOL_HOST);
            poolPort.setText(Integer.toString(Defaults.POOL_PORT));
            poolTls.setSelected(false);
            savePool();
        });
        poolHost.setOnAction(e -> savePool());
        poolPort.setOnAction(e -> savePool());
        poolTls.setOnAction(e -> savePool());
        poolHost.focusedProperty().addListener((o, a, focused) -> {
            if (!focused) savePool();
        });
        poolPort.focusedProperty().addListener((o, a, focused) -> {
            if (!focused) savePool();
        });
        poolBox.getChildren().addAll(
                Ui.label("Your wallet address is the pool login and this computer's name is the worker name. "
                        + "Accepted shares are the proofs of work the pool has taken from you; how and when a pool pays is the pool's own rule. "
                        + "This app shows no earnings estimate.", "wallet-hint"),
                Ui.row("Pool (host and port)", Ui.hbox(10, Ui.grow(poolHost), poolPort, resetPool)), poolTls, poolError);

        syncBar.setMaxWidth(Double.MAX_VALUE);
        syncBar.getStyleClass().add("mining-sync-bar");
        Button useForWallet = Ui.smallButton("Use my own node for the wallet too (Settings)", () -> ctx.showInfo("Use my own node for the wallet",
                "Open Settings, choose \"A node on this computer\" and save. The wallet then reads the chain from the same node that mines."));
        soloBox.getChildren().addAll(
                Ui.label("The app starts a Veylorah node on this computer, waits until it has caught up with the network, and then mines "
                        + "to your wallet's main address with the node's built-in miner. The first start has to download the whole chain, which can take a while. "
                        + "A block found alone pays the whole reward to your wallet, but on a small computer blocks are rare: it can take a very long time, or never.", "wallet-hint"),
                syncBar, syncText, etaText, useForWallet);

        VBox wayCard = Ui.card("Pool and node", poolBox, soloBox);

        logArea.setEditable(false);
        logArea.setWrapText(false);
        logArea.setPrefRowCount(10);
        logArea.getStyleClass().addAll("wallet-input", "mining-log");
        logPane = new TitledPane("Log", logArea);
        logPane.setExpanded(false);
        logPane.getStyleClass().add("mining-log-pane");
        logTimer = new Timeline(new KeyFrame(Duration.seconds(1), e -> refreshLog()));
        logTimer.setCycleCount(Timeline.INDEFINITE);

        Label honest = Ui.label("Mining uses electricity and processing power and rewards are never guaranteed. "
                + "Antivirus programs often block mining programs; docs/mining.md explains how to allow this one.", "wallet-hint");

        VBox column = new VBox(18, topCard, tiles, chartCard, wayCard, logPane, honest);
        column.setMaxWidth(980);
        StackPane pane = new StackPane(column);
        pane.setAlignment(Pos.TOP_CENTER);
        pane.setPadding(new Insets(20, 24, 24, 24));
        root = new ScrollPane(pane);
        root.setFitToWidth(true);
        root.getStyleClass().add("wallet-scroll");

        // listen only while on screen
        root.sceneProperty().addListener((o, was, scene) -> {
            if (scene == null) {
                mining.removeListener(listener);
                logTimer.stop();
            } else {
                mining.addListener(listener);
                logTimer.play();
            }
        });
        ctx.run(() -> new boolean[]{mining.conditions().onMainsPower() != null, mining.conditions().idleSeconds() >= 0}, known -> {
            String note = "";
            if (!known[0]) note += " This computer does not report whether it is on battery, so the mains power option has no effect.";
            if (!known[1]) note += " This computer does not report idle time (on Linux, install xprintidle), so the idle option has no effect.";
            if (!note.isEmpty()) conditionsNote.setText(conditionsNote.getText() + note);
        }, e -> { });
        showWay();
        apply(mining.snapshot());
        chart.setData(mining.history());
    }

    Node node() {
        return root;
    }

    // test hooks (UiTest is in another package)
    ThreadPicker threadPicker() {
        return threads;
    }

    private static VBox tile(Label title, Label value, Label sub) {
        VBox box = sub == null ? new VBox(2, title, value) : new VBox(2, title, value, sub);
        box.getStyleClass().add("mining-tile");
        box.setPadding(new Insets(12, 16, 12, 16));
        box.setPrefWidth(176);
        return box;
    }

    private void toggle() {
        MiningState s = mining.state();
        if (s == MiningState.STOPPED || s == MiningState.ERROR) {
            if (ctx.miningAddress == null) {
                ctx.showError("The wallet's address is not known yet. Wait a moment, or unlock the wallet, and try again.");
                return;
            }
            if (settings.miningMode == Settings.MiningMode.POOL && !savePool()) return;
            mining.start();
        } else {
            mining.stop();
        }
    }

    private void chooseMode(Settings.MiningMode mode) {
        if (!mining.setMode(mode)) {
            (settings.miningMode == Settings.MiningMode.SOLO ? soloCard : poolCard).setSelected(true);
            return;
        }
        showWay();
    }

    private void showWay() {
        boolean solo = settings.miningMode == Settings.MiningMode.SOLO;
        soloBox.setVisible(solo);
        soloBox.setManaged(solo);
        poolBox.setVisible(!solo);
        poolBox.setManaged(!solo);
        sharesOrBlocksTitle.setText(solo ? "Blocks found" : "Shares accepted");
    }

    private void saveOptions() {
        settings.mineOnlyWhenIdle = idleOnly.isSelected();
        settings.mineOnlyOnPower = powerOnly.isSelected();
        save();
    }

    private boolean savePool() {
        if (mining.state().active()) return true;
        Settings candidate = new Settings(null, settings.network());
        candidate.poolHost = poolHost.getText().trim();
        try {
            candidate.poolPort = Integer.parseInt(poolPort.getText().trim());
        } catch (NumberFormatException e) {
            candidate.poolPort = -1;
        }
        String problem = candidate.validate();
        poolError.setText(problem == null ? "" : problem);
        if (problem != null) return false;
        settings.poolHost = candidate.poolHost;
        settings.poolPort = candidate.poolPort;
        settings.poolTls = poolTls.isSelected();
        save();
        return true;
    }

    private void save() {
        try {
            settings.save();
        } catch (IOException e) {
            ctx.showError("The settings could not be saved: " + e.getMessage());
        }
    }

    private void refreshLog() {
        if (!logPane.isExpanded()) return;
        ProcessLog log = mining.log();
        if (log == null) return;
        List<String> lines = log.snapshot();
        int from = Math.max(0, lines.size() - 300);
        String text = String.join("\n", lines.subList(from, lines.size()));
        if (!text.equals(logArea.getText())) {
            logArea.setText(text);
            logArea.positionCaret(text.length());
        }
    }

    /** Shows one snapshot. Public to the package for the tests. */
    void apply(MiningSnapshot s) {
        dial.update(s.state(), s.syncProgress());
        statusDot.getStyleClass().removeAll("mining-dot-on", "mining-dot-wait", "mining-dot-off", "mining-dot-error");
        statusDot.getStyleClass().add(switch (s.state()) {
            case RUNNING -> "mining-dot-on";
            case STARTING, SYNCING, PAUSED, STOPPING -> "mining-dot-wait";
            case ERROR -> "mining-dot-error";
            default -> "mining-dot-off";
        });
        String text = switch (s.state()) {
            case STOPPED -> "Not mining. Press the button to start.";
            case RUNNING -> "Mining " + (s.mode() == Settings.MiningMode.POOL ? "on " + s.target() : "on your own node");
            case ERROR -> "Problem: " + s.message();
            case SYNCING -> s.message().isEmpty() ? s.state().label : s.message();
            default -> s.state().label + (s.message().isEmpty() ? "" : ": " + s.message());
        };
        statusText.setText(text);
        boolean idle = !s.state().active() && s.state() != MiningState.STOPPING;
        poolCard.setDisable(!idle);
        soloCard.setDisable(!idle);
        poolHost.setDisable(!idle);
        poolPort.setDisable(!idle);
        poolTls.setDisable(!idle);
        boolean solo = s.mode() == Settings.MiningMode.SOLO;
        hashNow.setText(s.state() == MiningState.RUNNING ? Format.hashrate(s.hashrate()) : "—");
        hashAvg.setText(s.hashrateAverage() > 0 ? Format.hashrate(s.hashrateAverage()) : "—");
        sharesOrBlocks.setText(solo ? Integer.toString(s.blocks()) : Long.toString(s.accepted()));
        sharesSub.setText(solo ? "" : s.rejected() + " rejected");
        sharesSub.setVisible(!solo);
        sharesSub.setManaged(!solo);
        uptime.setText(Format.uptime(s.uptime()));
        threadsTile.setText(s.threads() + " of " + Settings.logicalCores());
        threads.set(s.threads());
        chart.setData(mining.history());
        if (solo) {
            syncBar.setProgress(s.state() == MiningState.SYNCING || s.syncProgress() > 0 ? s.syncProgress() : 0);
            syncText.setText(s.state() == MiningState.SYNCING || (s.state() == MiningState.STARTING && !s.message().isEmpty())
                    ? s.message()
                    : s.height() > 0 ? "Node is up to date at block " + s.height() + "." : "The node is not running.");
            double seconds = s.expectedSecondsPerBlock();
            etaText.setText(seconds < 0
                    ? "Estimated time to a block: shown once the hash rate is known."
                    : "Network difficulty " + Format.compact(s.difficulty()) + ". At your average speed, one block would take " + Format.roughSpan(seconds)
                    + " on average. Finding blocks is luck: the real wait can be far shorter or far longer.");
        }
    }
}
