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

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.veylorah.wallet.core.AppDirs;
import org.veylorah.wallet.core.Defaults;
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.core.WalletService;
import org.veylorah.wallet.mining.MinerEngine;
import org.veylorah.wallet.mining.MiningController;
import org.veylorah.wallet.mining.NodeManager;
import org.veylorah.wallet.mining.PoolEngine;
import org.veylorah.wallet.mining.SoloEngine;
import org.veylorah.wallet.mining.SystemConditions;

import java.io.IOException;

/** The JavaFX application. {@code --testnet} selects the test network. */
public final class WalletApp extends Application {

    private AppContext ctx;

    @Override
    public void start(Stage stage) {
        Network network = getParameters().getRaw().contains("--testnet") ? Network.TESTNET : Network.MAINNET;
        Settings settings = Settings.load(network);
        NodeManager nodes = new NodeManager(NodeManager.Config.forApp(network, settings.localPort()));
        WalletService wallet = new WalletService(settings, nodes);
        MinerEngine solo = new SoloEngine(nodes, () -> settings.nodeMode == Settings.NodeMode.LOCAL || settings.usingOwnNodeAsFallback, true);
        MinerEngine pool = new PoolEngine(network);
        MiningController mining = new MiningController(settings, mode -> mode == Settings.MiningMode.SOLO ? solo : pool,
                () -> ctx == null ? null : ctx.miningAddress, MiningController.workerName(), Defaults.POOL_ALGO,
                SystemConditions.system(), () -> {
                    try {
                        settings.save();
                    } catch (IOException ignored) {
                        // the choice is used for this run; saving is retried at the next change
                    }
                });
        ctx = new AppContext(wallet, settings, mining, nodes);
        Shell shell = new Shell(ctx);
        Scene scene = shell.createScene(1180, 760);
        stage.setTitle(AppDirs.APP_NAME + (network == Network.MAINNET ? "" : " (" + network.displayName + ")"));
        for (int size : new int[]{16, 32, 48, 64, 128, 256}) stage.getIcons().add(Shell.image("mark-" + size + ".png"));
        stage.setMinWidth(980);
        stage.setMinHeight(640);
        stage.setScene(scene);
        stage.show();
        shell.showStart();
    }

    @Override
    public void stop() {
        if (ctx != null) {
            ctx.shutdown();
            // closes the wallet (saving it) and ends the wallet service
            ctx.wallet.shutdown();
        }
        Platform.exit();
    }
}
