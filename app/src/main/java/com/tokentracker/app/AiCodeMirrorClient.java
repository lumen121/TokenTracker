package com.tokentracker.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class AiCodeMirrorClient {
    private static final int PAGE_SIZE = 100;

    private final HttpJsonClient http = new HttpJsonClient();

    public TokenStore.ProviderSnapshot fetch(TokenStore.ProviderConfig config)
            throws IOException, JSONException {
        if (config.cookie == null || config.cookie.trim().isEmpty()) {
            throw new IOException("需要先登录 AICodeMirror");
        }

        JSONObject wallet = http.get(config.baseUrl + "/api/wallet", config);

        long now = System.currentTimeMillis();
        long todayStart = startOfTodayMillis();
        long monthStart = startOfMonthMillis();
        JSONArray rows = fetchUsageRows(config, monthStart, now);

        TokenStore.ProviderSnapshot snapshot = new TokenStore.ProviderSnapshot();
        snapshot.providerId = TokenStore.PROVIDER_AICODEMIRROR;
        snapshot.providerName = config.name;
        snapshot.currency = "CNY";

        JSONObject walletData = wallet.optJSONObject("data");
        if (walletData != null) {
            snapshot.balance = (walletData.optDouble("balance", 0.0)
                    + walletData.optDouble("bonusBalance", 0.0)) / 1000.0;
        }

        Map<String, TokenStore.ModelUsage> todayModels = new HashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) {
                continue;
            }
            long createdAt = parseIsoMillis(row.optString("createdAt", ""));
            if (createdAt < monthStart || createdAt > now) {
                continue;
            }
            double cost = row.optDouble("creditsUsed", 0.0) / 1000.0;
            snapshot.monthSpend += cost;
            snapshot.monthTokens += rowTokens(row);

            if (createdAt < todayStart) {
                continue;
            }

            snapshot.todaySpend += cost;
            snapshot.todayTokens += rowTokens(row);

            String modelName = row.optString("model", "model");
            TokenStore.ModelUsage model = todayModels.get(modelName);
            if (model == null) {
                model = new TokenStore.ModelUsage();
                model.model = modelName;
                model.showCacheHitRate = true;
                todayModels.put(modelName, model);
            }

            long input = row.optLong("inputTokens", 0L);
            long output = row.optLong("outputTokens", 0L);
            long cacheCreate = row.optLong("cacheCreationInputTokens", 0L);
            long cacheRead = row.optLong("cacheReadInputTokens", 0L);
            model.inputTokens += input + cacheCreate + cacheRead;
            model.outputTokens += output;
            model.cacheTokens += cacheRead;
            model.cacheMissTokens += input + cacheCreate;
            model.requests += 1L;
            model.cost += cost;
        }

        snapshot.models.addAll(todayModels.values());
        snapshot.sortAndTrimModels();
        snapshot.status = "同步成功";
        return snapshot;
    }

    private JSONArray fetchUsageRows(TokenStore.ProviderConfig config, long startMillis, long endMillis)
            throws IOException, JSONException {
        JSONArray all = new JSONArray();
        int page = 1;
        int total = Integer.MAX_VALUE;
        while ((page - 1) * PAGE_SIZE < total) {
            String url = config.baseUrl
                    + "/api/user/usage?page=" + page
                    + "&pageSize=" + PAGE_SIZE
                    + "&startTime=" + encode(toUtcIso(startMillis))
                    + "&endTime=" + encode(toUtcIso(endMillis));
            JSONObject response = http.get(url, config);
            JSONArray data = response.optJSONArray("data");
            if (data == null || data.length() == 0) {
                break;
            }
            total = response.optInt("total", page * PAGE_SIZE);
            for (int i = 0; i < data.length(); i++) {
                all.put(data.opt(i));
            }
            page++;
        }
        return all;
    }

    private long rowTokens(JSONObject row) {
        long total = row.optLong("totalTokens", -1L);
        if (total >= 0L) {
            return total;
        }
        return row.optLong("inputTokens", 0L)
                + row.optLong("outputTokens", 0L)
                + row.optLong("cacheCreationInputTokens", 0L)
                + row.optLong("cacheReadInputTokens", 0L);
    }

    private long startOfTodayMillis() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private long startOfMonthMillis() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private String toUtcIso(long millis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(millis);
    }

    private long parseIsoMillis(String value) {
        if (value == null || value.isEmpty()) {
            return 0L;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            return format.parse(value).getTime();
        } catch (ParseException e) {
            return 0L;
        }
    }

    private String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }
}
