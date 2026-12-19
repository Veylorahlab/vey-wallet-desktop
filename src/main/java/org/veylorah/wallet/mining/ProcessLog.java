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

package org.veylorah.wallet.mining;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The most recent output lines of a helper program (and of the app's own mining messages), for the log view. */
public final class ProcessLog {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final java.util.regex.Pattern ANSI = java.util.regex.Pattern.compile("\u001B\\[[0-9;]*[A-Za-z]");

    private final int capacity;
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private final List<Consumer<String>> listeners = new ArrayList<>();

    public ProcessLog(int capacity) {
        this.capacity = capacity;
    }

    public void add(String line) {
        String clean = ANSI.matcher(line).replaceAll("").stripTrailing();
        if (clean.isEmpty()) return;
        List<Consumer<String>> copy;
        synchronized (this) {
            lines.addLast(clean);
            while (lines.size() > capacity) lines.removeFirst();
            copy = new ArrayList<>(listeners);
        }
        for (Consumer<String> l : copy) l.accept(clean);
    }

    /** Adds a message of the app itself, with the time. */
    public void note(String text) {
        add(TIME.format(LocalTime.now()) + "  " + text);
    }

    public synchronized List<String> snapshot() {
        return new ArrayList<>(lines);
    }

    public synchronized void addListener(Consumer<String> listener) {
        listeners.add(listener);
    }

    /** Reads {@code in} to its end on a daemon thread, adding each line. */
    public void pump(InputStream in, String threadName) {
        Thread t = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) add(line);
            } catch (IOException ignored) {
                // the process ended
            }
        }, threadName);
        t.setDaemon(true);
        t.start();
    }
}
