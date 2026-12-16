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
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.core.WalletService;

/** The JavaFX application. {@code --testnet} selects the test network. */
public final class WalletApp extends Application {

    private AppContext ctx;

    @Override
    public void start(Stage stage) {
        Network network = getParameters().getRaw().contains("--testnet") ? Network.TESTNET : Network.MAINNET;
        Settings settings = Settings.load(network);
        ctx = new AppContext(new WalletService(settings), settings);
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
