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

import org.veylorah.wallet.core.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** The few veylorahd calls the app needs, on the node's RPC port on this computer. */
public class NodeRpc {

    /** What {@code get_info} says about the chain. */
    public record Info(long height, long targetHeight, boolean synchronized_, long difficulty, int peers) {
        /** True when the node has all blocks its peers have (or has no peers to compare with, as on a private test chain). */
        public boolean caughtUp() {
            return synchronized_ || (targetHeight == 0 && height > 0) || (targetHeight > 0 && height >= targetHeight);
        }

        /** 0..1. */
        public double progress() {
            if (caughtUp()) return 1.0;
            return targetHeight <= 0 ? 0.0 : Math.min(1.0, (double) height / (double) targetHeight);
        }
    }

    /** What {@code mining_status} says about the node's own miner. */
    public record Status(boolean active, double speed, int threads, String address) {
    }

    private final int port;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofSeconds(3)).build();

    public NodeRpc(int port) {
        this.port = port;
    }

    public int port() {
        return port;
    }

    public Info info() throws IOException {
        Map<String, Object> r = post("/get_info", Map.of());
        return new Info(Json.longValue(r, "height"), Json.longValue(r, "target_height"), Json.bool(r, "synchronized"),
                Json.longValue(r, "difficulty"), (int) (Json.longValue(r, "outgoing_connections_count") + Json.longValue(r, "incoming_connections_count")));
    }

    public Status miningStatus() throws IOException {
        Map<String, Object> r = post("/mining_status", Map.of());
        Object speed = r.get("speed");
        return new Status(Json.bool(r, "active"), speed instanceof Number ? ((Number) speed).doubleValue() : 0.0,
                (int) Json.longValue(r, "threads_count"), Json.string(r, "address"));
    }

    public void startMining(String address, int threads) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("miner_address", address);
        body.put("threads_count", threads);
        body.put("do_background_mining", false);
        body.put("ignore_battery", true);
        Map<String, Object> r = post("/start_mining", body, Duration.ofSeconds(120));
        if (!"OK".equals(r.get("status"))) throw new IOException("The node did not start mining: " + r.get("status"));
    }

    public void stopMining() throws IOException {
        post("/stop_mining", Map.of(), Duration.ofSeconds(120));
    }

    public void stopDaemon() throws IOException {
        post("/stop_daemon", Map.of());
    }

    private Map<String, Object> post(String path, Map<String, Object> body) throws IOException {
        return post(path, body, Duration.ofSeconds(15));
    }

    private Map<String, Object> post(String path, Map<String, Object> body, Duration timeout) throws IOException {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(timeout).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IOException("The node answered HTTP " + response.statusCode() + ".");
            return Json.parseObject(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        } catch (IllegalArgumentException e) {
            throw new IOException("The node's answer could not be read.", e);
        }
    }
}
