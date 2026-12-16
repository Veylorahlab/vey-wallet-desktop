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

package org.veylorah.wallet;

import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Labeled;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import org.veylorah.wallet.core.Network;
import org.veylorah.wallet.core.Settings;
import org.veylorah.wallet.ui.AppContext;
import org.veylorah.wallet.ui.MainView;
import org.veylorah.wallet.ui.Shell;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.veylorah.wallet.Checks.equal;
import static org.veylorah.wallet.Checks.isTrue;
import static org.veylorah.wallet.Checks.test;

/**
 * Drives every screen with {@link DemoBackend}: first run, create, seed backup, receive, send with confirmation,
 * history, address book, settings, lock and unlock. Writes a screenshot of each to docs/screens (or the folder given
 * as the first argument). Needs a display; on a server run it under xvfb-run.
 */
public final class UiTest {

    private static final String PASSWORD = "correct horse battery";
    private static Stage stage;
    private static Scene scene;
    private static Shell shell;
    private static Path shots;

    public static void main(String[] args) {
        shots = Paths.get(args.length > 0 ? args[0] : "docs/screens");
        Checks.main(() -> {
            System.out.println("User interface test, screenshots in " + shots.toAbsolutePath());
            Files.createDirectories(shots);
            Path data = Files.createTempDirectory("vey-ui");
            System.setProperty("vey.dataDir", data.toString());
            CompletableFuture<Void> started = new CompletableFuture<>();
            Platform.startup(() -> started.complete(null));
            started.get(60, TimeUnit.SECONDS);
            onFx(() -> {
                Settings settings = Settings.load(Network.MAINNET);
                AppContext ctx = new AppContext(new DemoBackend(), settings);
                ctx.synchronous = true;
                shell = new Shell(ctx);
                scene = shell.createScene(1180, 760);
                stage = new Stage();
                stage.setScene(scene);
                stage.show();
                shell.showStart();
            });
            run();
            onFx(() -> stage.close());
        });
    }

    private static void run() {
        test("first run offers create and restore", () -> {
            onFx(() -> isTrue(has("Create a new wallet") && has("Restore from seed words"), "welcome screen"));
            shot("01-welcome");
        });

        test("create: password rules are enforced", () -> {
            onFx(() -> click("Create a new wallet"));
            onFx(() -> {
                inputs().get(1).setText("short");
                inputs().get(2).setText("short");
                click("Create wallet");
                isTrue(has("The password needs at least 12 characters."), "short password refused");
                inputs().get(1).setText(PASSWORD);
                inputs().get(2).setText(PASSWORD + "x");
                click("Create wallet");
                isTrue(has("The two passwords are not the same."), "mismatch refused");
                inputs().get(2).setText(PASSWORD);
            });
            shot("02-create");
            onFx(() -> click("Create wallet"));
        });

        test("seed words are shown once with the backup warning", () -> {
            onFx(() -> {
                isTrue(has("Your seed words") && has("screenshot"), "seed screen");
                isTrue(button("Open my wallet").isDisabled(), "cannot continue before confirming the backup");
            });
            shot("03-seed-backup");
            onFx(() -> {
                click("I have written the seed words down and checked them.");
                isTrue(!button("Open my wallet").isDisabled(), "can continue after confirming");
                click("Open my wallet");
            });
        });

        test("main screen shows the balance and the receive tab", () -> {
            onFx(() -> {
                isTrue(has("1272.00 VEY") && has("12.50 VEY") && has("1284.50 VEY"), "available, pending, total");
                isTrue(has("Synchronised to block 24310 · node on this computer"), "status line");
                equal(3, table().getItems().size());
                isTrue(allFields().stream().anyMatch(i -> i.getText().startsWith("veylorah:VEYexamp1e")), "payment link");
                inputs().stream().filter(i -> "Amount (optional)".equals(i.getPromptText())).findFirst().orElseThrow().setText("19.99");
                isTrue(allFields().stream().anyMatch(i -> i.getText().contains("?tx_amount=19.990000000000")), "amount in the link");
            });
            shot("04-receive");
        });

        test("send: review shows amount, fee and total; sending needs the confirmation", () -> {
            String to = DemoBackend.fakeAddress(11);
            onFx(() -> {
                shell.mainView().show(MainView.Section.SEND);
                click("Review payment");
                isTrue(has("Enter the address to pay."), "address required");
                inputs().get(0).setText("veylorah:" + to + "?tx_amount=40.000000000000&tx_description=Hosting%20invoice");
            });
            onFx(() -> {
                equal(to, inputs().get(0).getText());
                equal("40.00", inputs().get(1).getText());
                equal("Hosting invoice", inputs().get(2).getText());
            });
            shot("05-send");
            onFx(() -> {
                click("Review payment");
                isTrue(has("Confirm payment") && has("40.00 VEY") && has("0.037485 VEY") && has("40.037485 VEY"), "confirmation window");
                isTrue(has("1272.00 VEY"), "nothing sent yet");
            });
            shot("06-send-confirm");
            onFx(() -> {
                click("Send now");
                isTrue(has("Payment sent"), "sent window");
            });
            shot("07-send-done");
            onFx(() -> {
                click("Done");
                isTrue(has("1244.462515 VEY"), "balance after the payment: " + texts());
            });
        });

        test("send: a bad amount and a bad address are refused before anything is built", () -> {
            onFx(() -> {
                inputs().get(0).setText("not an address");
                inputs().get(1).setText("abc");
                click("Review payment");
                isTrue(has("Enter the amount as a number, for example 1.5"), "bad amount");
                inputs().get(1).setText("1");
                click("Review payment");
                isTrue(has("That did not work") && has("This is not a valid VEY address for this network."), "bad address");
                click("OK");
            });
        });

        test("history lists payments with fee and confirmations; filter works", () -> {
            onFx(() -> {
                shell.mainView().show(MainView.Section.HISTORY);
                equal(7, table().getItems().size());
                inputs().get(0).setText("lunch");
                equal(1, table().getItems().size());
                inputs().get(0).setText("");
            });
            shot("08-history");
            onFx(() -> {
                for (int i = 0; i < table().getItems().size(); i++) {
                    if (!((org.veylorah.wallet.core.WalletBackend.TxRecord) table().getItems().get(i)).incoming()) {
                        table().getSelectionModel().select(i);
                        break;
                    }
                }
                click("Details");
            });
            onFx(() -> {
                isTrue(has("Payment details") && has("Network fee"), "details window");
            });
            shot("09-history-details");
            onFx(() -> click("Close"));
        });

        test("address book: add, send to, delete", () -> {
            onFx(() -> {
                shell.mainView().show(MainView.Section.CONTACTS);
                equal(3, table().getItems().size());
                click("Add address");
                inputs().get(0).setText("Bakery");
                inputs().get(1).setText("nonsense");
                click("Save");
                isTrue(has("This is not a valid VEY address for this network."), "bad address refused");
                inputs().get(1).setText(DemoBackend.fakeAddress(20));
                click("Save");
                equal(4, table().getItems().size());
                table().getSelectionModel().select(3);
            });
            shot("10-address-book");
            onFx(() -> {
                click("Delete");
                click("Delete", 1);
                equal(3, table().getItems().size());
                table().getSelectionModel().select(0);
                click("Send to");
                equal(DemoBackend.fakeAddress(11), inputs().get(0).getText());
            });
        });

        test("settings: node, Tor and lock are validated; the seed needs the password", () -> {
            onFx(() -> {
                shell.mainView().show(MainView.Section.SETTINGS);
                click("A remote node");
                click("Save settings");
                isTrue(has("Enter the address of the node."), "remote node needs an address");
                input("Host name, IP address or .onion address").setText("examplenodeaddress.onion");
                click("Save settings");
                isTrue(has("An .onion node needs the Tor option switched on."), "onion needs Tor");
                click("Reach the remote node through Tor");
            });
            shot("11-settings");
            onFx(() -> {
                click("Show seed words");
                inputs().stream().filter(i -> "Password".equals(i.getPromptText())).findFirst().orElseThrow().setText("wrong password!");
                click("Show seed words", 1);
                isTrue(has("Wrong password.") && !has("screenshot"), "seed stays hidden");
                inputs().stream().filter(i -> "Password".equals(i.getPromptText())).findFirst().orElseThrow().setText(PASSWORD);
                click("Show seed words", 1);
                isTrue(has("Seed words") && has("screenshot"), "seed shown after the password");
            });
            shot("12-seed-again");
            onFx(() -> {
                click("Hide");
                click("Save settings");
                isTrue(has("Use the new connection now?"), "reconnect question");
                click("Lock and reconnect");
                isTrue(has("Enter your password to open the wallet."), "locked after reconnecting");
            });
        });

        test("lock screen: wrong password stays locked, right password opens", () -> {
            onFx(() -> {
                inputs().get(0).setText("wrong password!");
                click("Unlock");
                isTrue(has("Wrong password."), "wrong password");
            });
            shot("13-unlock");
            onFx(() -> {
                inputs().get(0).setText(PASSWORD);
                click("Unlock");
                isTrue(has("Synchronised to block 24310 · examplenodeaddress.onion:58081 through Tor"), "open again: " + texts());
                click("Lock");
                isTrue(has("Enter your password to open the wallet."), "locked by the Lock button");
            });
        });

        test("restore form checks its input", () -> {
            onFx(() -> {
                click("Restore from seed");
                inputs().get(3).setText(PASSWORD);
                inputs().get(4).setText(PASSWORD);
                click("Restore wallet");
                isTrue(has("Enter all the seed words."), "seed required");
                inputs().get(1).setText(DemoBackend.SEED);
                inputs().get(2).setText("x");
                click("Restore wallet");
                isTrue(has("The block height must be a number."), "height checked");
                inputs().get(2).setText("20000");
            });
            shot("14-restore");
            onFx(() -> {
                click("Restore wallet");
            });
            Thread.sleep(1500);
            onFx(() -> {
                isTrue(has("Your addresses") && has("Available"), "restored wallet opens");
            });
        });
    }

    ///////////////////////////////////////////////////////////////////////////////////////////
    // Helpers
    ///////////////////////////////////////////////////////////////////////////////////////////

    private static void onFx(Checks.Step step) throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                step.run();
                scene.getRoot().applyCss();
                scene.getRoot().layout();
                done.complete(null);
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        try {
            done.get(60, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Error) throw (Error) e.getCause();
            throw (Exception) e.getCause();
        }
    }

    private static void shot(String name) throws Exception {
        onFx(() -> { });
        Thread.sleep(250);
        onFx(() -> {
            WritableImage image = scene.snapshot(null);
            isTrue(image.getWidth() > 900 && image.getHeight() > 600, "snapshot size");
            ImageIO.write(SwingFXUtils.fromFXImage(image, null), "png", shots.resolve(name + ".png").toFile());
        });
    }

    private static void collect(Node node, List<Node> out) {
        if (!node.isVisible()) return;
        out.add(node);
        if (node instanceof Parent) for (Node child : ((Parent) node).getChildrenUnmodifiable()) collect(child, out);
    }

    private static List<Node> nodes() {
        List<Node> all = new ArrayList<>();
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        collect(scene.getRoot(), all);
        return all;
    }

    private static List<String> texts() {
        List<String> texts = new ArrayList<>();
        for (Node n : nodes()) {
            if (n instanceof Labeled && ((Labeled) n).getText() != null) texts.add(((Labeled) n).getText());
            if (n instanceof javafx.scene.text.Text) texts.add(((javafx.scene.text.Text) n).getText());
        }
        return texts;
    }

    private static boolean has(String text) {
        return texts().stream().anyMatch(t -> t.contains(text));
    }

    private static ButtonBase button(String text) {
        return buttons(text).get(0);
    }

    private static List<ButtonBase> buttons(String text) {
        List<ButtonBase> found = new ArrayList<>();
        for (Node n : nodes()) if (n instanceof ButtonBase && text.equals(((ButtonBase) n).getText())) found.add((ButtonBase) n);
        if (found.isEmpty()) throw new AssertionError("no button \"" + text + "\" on screen: " + texts());
        return found;
    }

    private static void click(String text) {
        click(text, 0);
    }

    /** Fires the n-th visible button with this text (dialogs come after the screen below them). */
    private static void click(String text, int n) {
        ButtonBase b = buttons(text).get(n);
        if (b.isDisabled()) throw new AssertionError("button \"" + text + "\" is disabled");
        b.fire();
    }

    /** Text inputs of the topmost layer (a dialog if one is open), in screen order. */
    private static List<TextInputControl> inputs() {
        return fields(true);
    }

    /** Like inputs(), with the read-only fields too. */
    private static List<TextInputControl> allFields() {
        return fields(false);
    }

    private static List<TextInputControl> fields(boolean editableOnly) {
        List<Node> top = new ArrayList<>();
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        List<Node> layers = scene.getRoot().getChildrenUnmodifiable();
        collect(layers.get(layers.size() - 1), top);
        List<TextInputControl> found = new ArrayList<>();
        for (Node n : top) if (n instanceof TextInputControl && (!editableOnly || ((TextInputControl) n).isEditable())) found.add((TextInputControl) n);
        return found;
    }

    private static TextInputControl input(String prompt) {
        return inputs().stream().filter(i -> prompt.equals(i.getPromptText())).findFirst()
                .orElseThrow(() -> new AssertionError("no input \"" + prompt + "\""));
    }

    @SuppressWarnings("unchecked")
    private static TableView<Object> table() {
        for (Node n : nodes()) if (n instanceof TableView) return (TableView<Object>) n;
        throw new AssertionError("no table on screen");
    }

}
