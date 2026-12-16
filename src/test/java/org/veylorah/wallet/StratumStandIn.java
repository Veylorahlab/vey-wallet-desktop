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

import org.veylorah.wallet.core.Json;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A minimal pool for tests, on 127.0.0.1: accepts a login, hands out one easy job, says OK to the first share and
 * "low difficulty share" to every third one. It does not check the shares: it exists to see that the miner connects
 * with the right login and algorithm and that the app shows accepted and rejected shares.
 */
final class StratumStandIn implements AutoCloseable {

    final int port;
    final List<Map<String, Object>> logins = new CopyOnWriteArrayList<>();
    final AtomicInteger submits = new AtomicInteger();
    private final ServerSocket server;
    private volatile boolean closed;

    StratumStandIn() throws IOException {
        server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        port = server.getLocalPort();
        Thread t = new Thread(this::accept, "stratum-stand-in");
        t.setDaemon(true);
        t.start();
    }

    private void accept() {
        while (!closed) {
            try {
                Socket s = server.accept();
                Thread t = new Thread(() -> serve(s), "stratum-client");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private Map<String, Object> job() {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("blob", "0e0e" + "ab".repeat(37) + "00000000" + "cd".repeat(33));
        job.put("job_id", "job-1");
        // 4-byte little-endian target 0x0fffffff: a share every 16 hashes on average
        job.put("target", "ffffff0f");
        job.put("algo", "rx/2");
        job.put("height", 100);
        job.put("seed_hash", "11".repeat(32));
        job.put("id", "session-1");
        return job;
    }

    private void serve(Socket socket) {
        try (socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                Map<String, Object> request = Json.parseObject(line);
                Object id = request.get("id");
                String method = Json.string(request, "method");
                Map<String, Object> reply = new LinkedHashMap<>();
                reply.put("id", id);
                reply.put("jsonrpc", "2.0");
                switch (method) {
                    case "login" -> {
                        logins.add(Json.object(request.get("params")));
                        reply.put("error", null);
                        Map<String, Object> result = new LinkedHashMap<>();
                        result.put("id", "session-1");
                        result.put("job", job());
                        result.put("status", "OK");
                        reply.put("result", result);
                    }
                    case "submit" -> {
                        int n = submits.incrementAndGet();
                        if (n % 3 == 0) {
                            reply.put("error", Map.of("code", -1, "message", "Low difficulty share"));
                            reply.put("result", null);
                        } else {
                            reply.put("error", null);
                            reply.put("result", Map.of("status", "OK"));
                        }
                    }
                    default -> {
                        reply.put("error", null);
                        reply.put("result", Map.of("status", "KEEPALIVED"));
                    }
                }
                out.write(Json.write(reply));
                out.write("\n");
                out.flush();
            }
        } catch (IOException | RuntimeException ignored) {
            // the miner went away
        }
    }

    @Override
    public void close() {
        closed = true;
        try {
            server.close();
        } catch (IOException ignored) {
            // closing
        }
    }
}
