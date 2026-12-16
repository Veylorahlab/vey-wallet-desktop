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

package org.veylorah.wallet.rpc;

import org.veylorah.wallet.core.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** JSON-RPC client for a veylorah-wallet-rpc process on this computer. */
public class WalletRpcClient {

    private static final String PATH = "/json_rpc";

    private final URI uri;
    private final DigestAuth auth;
    private final HttpClient http;

    public WalletRpcClient(int port, String user, String password) {
        this.uri = URI.create("http://127.0.0.1:" + port + PATH);
        this.auth = new DigestAuth(user, password);
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .proxy(HttpClient.Builder.NO_PROXY)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public Map<String, Object> call(String method) {
        return call(method, Map.of(), Duration.ofMinutes(2));
    }

    public Map<String, Object> call(String method, Map<String, Object> params) {
        return call(method, params, Duration.ofMinutes(2));
    }

    /** Calls a method and returns its result object. Throws {@link RpcException} on an RPC error or no answer. */
    public Map<String, Object> call(String method, Map<String, Object> params, Duration timeout) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("jsonrpc", "2.0");
        request.put("id", "0");
        request.put("method", method);
        request.put("params", params);
        String body = Json.write(request);
        try {
            HttpResponse<String> response = send(body, timeout);
            if (response.statusCode() == 401) {
                if (!auth.acceptChallenge(response.headers().allValues("WWW-Authenticate"))) {
                    throw new RpcException(0, "The wallet service refused the login.");
                }
                response = send(body, timeout);
            }
            if (response.statusCode() != 200) {
                throw new RpcException(0, "The wallet service answered HTTP " + response.statusCode() + ".");
            }
            Map<String, Object> answer = Json.parseObject(response.body());
            if (answer.get("error") != null) {
                Map<String, Object> error = Json.object(answer.get("error"));
                throw new RpcException((int) Json.longValue(error, "code"), Json.string(error, "message"));
            }
            return Json.object(answer.get("result"));
        } catch (IOException | IllegalArgumentException e) {
            throw new RpcException("The wallet service did not answer (" + method + ").", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RpcException("Interrupted while waiting for the wallet service.", e);
        }
    }

    private HttpResponse<String> send(String body, Duration timeout) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        String authorization = auth.authorization("POST", PATH);
        if (authorization != null) builder.header("Authorization", authorization);
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
