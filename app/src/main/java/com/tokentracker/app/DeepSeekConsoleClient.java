package com.tokentracker.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class DeepSeekConsoleClient {
    private final HttpJsonClient http = new HttpJsonClient();

    public TokenStore.ProviderSnapshot fetch(TokenStore.ProviderConfig config)
            throws IOException, JSONException {
        if (config.authToken == null || config.authToken.trim().isEmpty()) {
            throw new IOException("DeepSeek 详细接口需要 Bearer Token，请重新登录或在高级配置中填写");
        }

        TimeZone utc = TimeZone.getTimeZone("UTC");
        Calendar now = Calendar.getInstance(utc);
        int month = now.get(Calendar.MONTH) + 1;
        int year = now.get(Calendar.YEAR);
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        dateFmt.setTimeZone(utc);
        String today = dateFmt.format(now.getTime());

        JSONObject summaryResponse = http.get(
                config.baseUrl + "/api/v0/users/get_user_summary",
                config
        );
        JSONObject amountResponse = http.get(
                config.baseUrl + "/api/v0/usage/amount?month=" + month + "&year=" + year,
                config
        );
        JSONObject costResponse = http.get(
                config.baseUrl + "/api/v0/usage/cost?month=" + month + "&year=" + year,
                config
        );

        JSONObject summary = unwrapBizData(summaryResponse);
        JSONObject amount = unwrapBizData(amountResponse);
        JSONArray costRoot = unwrapBizArray(costResponse);
        JSONObject cost = costRoot.length() > 0 ? costRoot.optJSONObject(0) : new JSONObject();

        TokenStore.ProviderSnapshot snapshot = new TokenStore.ProviderSnapshot();
        snapshot.providerId = TokenStore.PROVIDER_DEEPSEEK;
        snapshot.providerName = config.name;
        snapshot.currency = "CNY";
        snapshot.balance = walletBalance(summary.optJSONArray("normal_wallets"))
                + walletBalance(summary.optJSONArray("bonus_wallets"));
        snapshot.monthSpend = monthlyCost(summary.optJSONArray("monthly_costs"));
        snapshot.monthTokens = parseLong(summary.optString("monthly_token_usage", "0"));
        snapshot.status = "同步成功";
        if (!summary.has("normal_wallets") && !summary.has("monthly_costs")) {
            throw new IOException("DeepSeek 返回数据为空，可能登录 Token 未保存成功");
        }

        Map<String, TokenStore.ModelUsage> usageModels = parseUsageRows(selectRows(amount, today));
        if (isEmptyUsage(usageModels)) {
            usageModels = parseUsageRows(amount.optJSONArray("total"));
        }
        Map<String, TokenStore.ModelUsage> costModels = parseCostRows(selectRows(cost, today));
        if (costModels.isEmpty()) {
            costModels = parseCostRows(cost.optJSONArray("total"));
        }

        for (Map.Entry<String, TokenStore.ModelUsage> entry : usageModels.entrySet()) {
            TokenStore.ModelUsage model = entry.getValue();
            TokenStore.ModelUsage modelCost = findCostModel(costModels, entry.getKey());
            if (modelCost != null) {
                model.cost = modelCost.cost;
            }
            snapshot.todayTokens += model.totalTokens();
            snapshot.todaySpend += model.cost;
            if (model.totalTokens() > 0L || model.cost > 0.0 || model.requests > 0L) {
                snapshot.models.add(model);
            }
        }
        snapshot.sortAndTrimModels();
        return snapshot;
    }

    private JSONObject unwrapBizData(JSONObject response) throws IOException {
        validateResponse(response);
        JSONObject data = response.optJSONObject("data");
        if (data == null) {
            return response;
        }
        JSONObject bizData = data.optJSONObject("biz_data");
        return bizData == null ? data : bizData;
    }

    private JSONArray unwrapBizArray(JSONObject response) throws IOException {
        validateResponse(response);
        JSONObject data = response.optJSONObject("data");
        if (data == null) {
            return new JSONArray();
        }
        JSONArray bizData = data.optJSONArray("biz_data");
        return bizData == null ? new JSONArray() : bizData;
    }

    private void validateResponse(JSONObject response) throws IOException {
        if (response.has("code") && response.optInt("code", -1) != 0) {
            throw new IOException("DeepSeek 返回错误：" + response.optString("msg", "code=" + response.optInt("code")));
        }
        JSONObject data = response.optJSONObject("data");
        if (data != null && data.has("biz_code") && data.optInt("biz_code", -1) != 0) {
            throw new IOException("DeepSeek 返回错误：" + data.optString("biz_msg", "biz_code=" + data.optInt("biz_code")));
        }
    }

    private double walletBalance(JSONArray wallets) {
        if (wallets == null) {
            return 0.0;
        }
        double total = 0.0;
        for (int i = 0; i < wallets.length(); i++) {
            JSONObject wallet = wallets.optJSONObject(i);
            if (wallet != null && "CNY".equalsIgnoreCase(wallet.optString("currency", "CNY"))) {
                total += parseDouble(wallet.optString("balance", "0"));
            }
        }
        return total;
    }

    private double monthlyCost(JSONArray costs) {
        if (costs == null) {
            return 0.0;
        }
        for (int i = 0; i < costs.length(); i++) {
            JSONObject cost = costs.optJSONObject(i);
            if (cost != null && "CNY".equalsIgnoreCase(cost.optString("currency", "CNY"))) {
                return parseDouble(cost.optString("amount", "0"));
            }
        }
        return 0.0;
    }

    private JSONArray selectRows(JSONObject root, String today) {
        JSONArray days = root.optJSONArray("days");
        if (days == null) {
            return new JSONArray();
        }
        for (int i = 0; i < days.length(); i++) {
            JSONObject day = days.optJSONObject(i);
            if (day != null && today.equals(day.optString("date", ""))) {
                JSONArray data = day.optJSONArray("data");
                return data == null ? new JSONArray() : data;
            }
        }
        return new JSONArray();
    }

    private Map<String, TokenStore.ModelUsage> parseUsageRows(JSONArray rows) {
        Map<String, TokenStore.ModelUsage> models = new HashMap<>();
        if (rows == null) {
            return models;
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) {
                continue;
            }
            TokenStore.ModelUsage model = new TokenStore.ModelUsage();
            model.model = row.optString("model", "model");
            JSONArray usage = row.optJSONArray("usage");
            long prompt = amountLong(usage, "PROMPT_TOKEN");
            model.cacheTokens = amountLong(usage, "PROMPT_CACHE_HIT_TOKEN");
            model.cacheMissTokens = amountLong(usage, "PROMPT_CACHE_MISS_TOKEN");
            model.inputTokens = prompt + model.cacheTokens + model.cacheMissTokens;
            model.outputTokens = amountLong(usage, "RESPONSE_TOKEN");
            model.requests = amountLong(usage, "REQUEST");
            models.put(model.model, model);
        }
        return models;
    }

    private Map<String, TokenStore.ModelUsage> parseCostRows(JSONArray rows) {
        Map<String, TokenStore.ModelUsage> models = new HashMap<>();
        if (rows == null) {
            return models;
        }
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) {
                continue;
            }
            TokenStore.ModelUsage model = new TokenStore.ModelUsage();
            model.model = row.optString("model", "model");
            JSONArray usage = row.optJSONArray("usage");
            model.cost = amountDouble(usage, "PROMPT_TOKEN")
                    + amountDouble(usage, "PROMPT_CACHE_HIT_TOKEN")
                    + amountDouble(usage, "PROMPT_CACHE_MISS_TOKEN")
                    + amountDouble(usage, "RESPONSE_TOKEN");
            models.put(model.model, model);
        }
        return models;
    }

    private long amountLong(JSONArray usage, String type) {
        if (usage == null) {
            return 0L;
        }
        for (int i = 0; i < usage.length(); i++) {
            JSONObject item = usage.optJSONObject(i);
            if (item != null && type.equals(item.optString("type", ""))) {
                return parseLong(item.optString("amount", "0"));
            }
        }
        return 0L;
    }

    private double amountDouble(JSONArray usage, String type) {
        if (usage == null) {
            return 0.0;
        }
        for (int i = 0; i < usage.length(); i++) {
            JSONObject item = usage.optJSONObject(i);
            if (item != null && type.equals(item.optString("type", ""))) {
                return parseDouble(item.optString("amount", "0"));
            }
        }
        return 0.0;
    }

    private TokenStore.ModelUsage findCostModel(Map<String, TokenStore.ModelUsage> costModels,
                                                  String modelName) {
        TokenStore.ModelUsage exact = costModels.get(modelName);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, TokenStore.ModelUsage> entry : costModels.entrySet()) {
            String key = entry.getKey();
            if (key != null && (key.contains(modelName) || modelName.contains(key))) {
                return entry.getValue();
            }
        }
        return null;
    }

    private boolean isEmptyUsage(Map<String, TokenStore.ModelUsage> models) {
        if (models.isEmpty()) {
            return true;
        }
        for (TokenStore.ModelUsage model : models.values()) {
            if (model.totalTokens() > 0L || model.requests > 0L) {
                return false;
            }
        }
        return true;
    }

    private long parseLong(String value) {
        try {
            return (long) Double.parseDouble(value);
        } catch (Exception e) {
            return 0L;
        }
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception e) {
            return 0.0;
        }
    }
}
