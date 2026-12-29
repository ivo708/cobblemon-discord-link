package com.ivanrojo.ivodiscord;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

/** Server-side half of the Discord OAuth2 authorization-code flow. */
public final class DiscordOAuth {
    private static final String TOKEN_URL = "https://discord.com/api/oauth2/token";
    private static final String ME_URL = "https://discord.com/api/users/@me";
    public static final String CLIENT_ID = "1355938934575730829";
    public static final String REDIRECT_URI = "http://localhost:" + OAuthServer.PORT + "/callback";
    /** Link shown to players; only the {@code identify} scope is requested. */
    public static final String AUTHORIZE_URL = "https://discord.com/oauth2/authorize?response_type=code&scope=identify"
            + "&client_id=" + CLIENT_ID
            + "&redirect_uri=" + URLEncoder.encode(REDIRECT_URI, StandardCharsets.UTF_8);
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Gson GSON = new Gson();

    private DiscordOAuth() {}

    /** Exchanges an authorization code for the Discord user object ({@code id}, {@code username}, ...). */
    public static JsonObject fetchUser(String code, String clientSecret)
            throws IOException, InterruptedException {
        String form = Map.of(
                        "client_id", CLIENT_ID,
                        "client_secret", clientSecret,
                        "grant_type", "authorization_code",
                        "code", code,
                        "redirect_uri", REDIRECT_URI)
                .entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));

        JsonObject token = send(HttpRequest.newBuilder(URI.create(TOKEN_URL))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build());
        if (!token.has("access_token")) {
            throw new IOException("Discord rejected the authorization code: " + token);
        }

        return send(HttpRequest.newBuilder(URI.create(ME_URL))
                .header("Authorization", "Bearer " + token.get("access_token").getAsString())
                .GET()
                .build());
    }

    private static JsonObject send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Discord API " + request.uri() + " returned " + response.statusCode());
        }
        return GSON.fromJson(response.body(), JsonObject.class);
    }
}
