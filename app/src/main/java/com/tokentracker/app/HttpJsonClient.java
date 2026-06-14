package com.tokentracker.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class HttpJsonClient {
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;

    public JSONObject get(String url, TokenStore.ProviderConfig config) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "TokenTrackerAndroid/1.0");
        if (config.cookie != null && !config.cookie.trim().isEmpty()) {
            connection.setRequestProperty("Cookie", config.cookie.trim());
        }
        if (config.authToken != null && !config.authToken.trim().isEmpty()) {
            String token = config.authToken.trim();
            connection.setRequestProperty(
                    "Authorization",
                    token.regionMatches(true, 0, "Bearer ", 0, 7) ? token : "Bearer " + token
            );
        }
        connection.setRequestProperty("Referer", config.loginUrl);
        connection.setRequestProperty("X-App-Version", "1.0.0");

        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300
                ? connection.getInputStream()
                : connection.getErrorStream();
        String body = readBody(stream);
        connection.disconnect();

        if (status < 200 || status >= 300) {
            throw new IOException("HTTP " + status + ": " + limit(body));
        }
        return new JSONObject(body);
    }

    private String readBody(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8)
        );
        StringBuilder builder = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            builder.append(line);
        }
        reader.close();
        return builder.toString();
    }

    private String limit(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > 160 ? value.substring(0, 160) : value;
    }
}
