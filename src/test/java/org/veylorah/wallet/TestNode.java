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

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A private, offline Veylorah testnet node on 127.0.0.1 with fixed difficulty 1, for the end-to-end test. */
final class TestNode implements AutoCloseable {

    final int rpcPort;
    private final Process process;
    private final HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    TestNode(Path program, Path dataDir) throws IOException {
        rpcPort = freePort();
        process = new ProcessBuilder(program.toString(), "--testnet", "--offline", "--non-interactive",
                "--data-dir", dataDir.toString(), "--log-level", "0",
                "--p2p-bind-ip", "127.0.0.1", "--p2p-bind-port", Integer.toString(freePort()), "--no-igd",
                "--rpc-bind-ip", "127.0.0.1", "--rpc-bind-port", Integer.toString(rpcPort), "--no-zmq",
                "--disable-dns-checkpoints", "--fixed-difficulty", "1")
                .redirectErrorStream(true).redirectOutput(dataDir.resolve("node.out").toFile()).start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        while (true) {
            if (!process.isAlive()) throw new IOException("the node stopped while starting, see " + dataDir.resolve("node.out"));
            try {
                height();
                return;
            } catch (IOException e) {
                if (System.nanoTime() > deadline) throw new IOException("the node did not start", e);
                sleep(500);
            }
        }
    }

    long height() throws IOException {
        return Json.longValue(post("/get_info", Map.of()), "height");
    }

    /**
     * Adds blocks paying {@code address} until the chain is at least {@code target} blocks high. At difficulty 1
     * every block template is already a valid block, so it is handed straight back; no miner threads are needed.
     */
    void mineTo(long target, String address) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(45);
        while (height() < target) {
            if (System.nanoTime() > deadline) throw new IOException("mining to " + target + " took too long");
            Map<String, Object> template = jsonRpc("get_block_template", Map.of("wallet_address", address, "reserve_size", 1));
            Map<String, Object> answer = jsonRpc("submit_block", List.of(Json.string(template, "blocktemplate_blob")));
            if (!"OK".equals(answer.get("status"))) throw new IOException("submit_block: " + answer);
        }
    }

    private Map<String, Object> jsonRpc(String method, Object params) throws IOException {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("jsonrpc", "2.0");
        request.put("id", "0");
        request.put("method", method);
        request.put("params", params);
        Map<String, Object> answer = post("/json_rpc", request);
        if (answer.get("error") != null) throw new IOException(method + ": " + answer.get("error"));
        return Json.object(answer.get("result"));
    }

    private Map<String, Object> post(String path, Map<String, Object> body) throws IOException {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + rpcPort + path))
                    .timeout(Duration.ofSeconds(30)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build();
            return Json.parseObject(http.send(request, HttpResponse.BodyHandlers.ofString()).body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } catch (IllegalArgumentException e) {
            throw new IOException(e);
        }
    }

    @Override
    public void close() {
        process.destroy();
        try {
            if (!process.waitFor(20, TimeUnit.SECONDS)) process.destroyForcibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
