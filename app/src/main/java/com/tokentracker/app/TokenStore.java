package com.tokentracker.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class TokenStore {
    private static final String PREFS_NAME = "token_tracker_store";
    private static final String KEY_PROVIDERS = "providers_v2";
    private static final String KEY_SNAPSHOTS = "provider_snapshots_v2";
    private static final String KEY_EXPANDED_PREFIX = "expanded_";
    private static final String KEY_REFRESHING = "refreshing";

    public static final String PROVIDER_DEEPSEEK = "deepseek";
    public static final String PROVIDER_AICODEMIRROR = "aicodemirror";

    public static final String DEEPSEEK_BASE_URL = "https://platform.deepseek.com";
    public static final String AICODEMIRROR_BASE_URL = "https://www.aicodemirror.com";

    private final SharedPreferences prefs;
    private final SecretBox secretBox;

    public TokenStore(Context context) {
        Context appContext = context.getApplicationContext();
        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        secretBox = new SecretBox(appContext);
        if (!prefs.contains(KEY_PROVIDERS)) {
            saveProviders(defaultProviders());
        }
    }

    public List<ProviderConfig> getProviders() {
        String raw = prefs.getString(KEY_PROVIDERS, "[]");
        List<ProviderConfig> providers = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object != null) {
                    providers.add(ProviderConfig.fromJson(object, secretBox));
                }
            }
        } catch (JSONException ignored) {
        }
        if (providers.isEmpty()) {
            providers = defaultProviders();
            saveProviders(providers);
        }
        ensureDefaults(providers);
        return providers;
    }

    public ProviderConfig getProvider(String id) {
        for (ProviderConfig provider : getProviders()) {
            if (provider.id.equals(id)) {
                return provider;
            }
        }
        return null;
    }

    public void saveProvider(ProviderConfig updated) {
        List<ProviderConfig> providers = getProviders();
        boolean found = false;
        for (int i = 0; i < providers.size(); i++) {
            if (providers.get(i).id.equals(updated.id)) {
                providers.set(i, updated);
                found = true;
                break;
            }
        }
        if (!found) {
            providers.add(updated);
        }
        saveProviders(providers);
    }

    public void saveProviders(List<ProviderConfig> providers) {
        JSONArray array = new JSONArray();
        for (ProviderConfig provider : providers) {
            array.put(provider.toJson(secretBox));
        }
        prefs.edit().putString(KEY_PROVIDERS, array.toString()).apply();
    }

    public void saveSnapshot(ProviderSnapshot snapshot) {
        snapshot.lastSyncMillis = System.currentTimeMillis();
        JSONObject all = readObject(KEY_SNAPSHOTS);
        try {
            all.put(snapshot.providerId, snapshot.toJson());
        } catch (JSONException ignored) {
        }
        prefs.edit().putString(KEY_SNAPSHOTS, all.toString()).apply();
    }

    public void saveSyncError(String providerId, String providerName, String message) {
        ProviderSnapshot snapshot = getSnapshot(providerId);
        snapshot.providerId = providerId;
        snapshot.providerName = providerName;
        snapshot.status = message;
        snapshot.authExpired = isAuthError(message);
        saveSnapshot(snapshot);
    }

    public ProviderSnapshot getSnapshot(String providerId) {
        JSONObject all = readObject(KEY_SNAPSHOTS);
        JSONObject object = all.optJSONObject(providerId);
        if (object == null) {
            ProviderConfig config = getProvider(providerId);
            ProviderSnapshot empty = new ProviderSnapshot();
            empty.providerId = providerId;
            empty.providerName = config == null ? providerId : config.name;
            empty.status = "尚未同步";
            return empty;
        }
        return ProviderSnapshot.fromJson(object);
    }

    public boolean isExpanded(String providerId) {
        return prefs.getBoolean(KEY_EXPANDED_PREFIX + providerId, true);
    }

    public void setExpanded(String providerId, boolean expanded) {
        prefs.edit().putBoolean(KEY_EXPANDED_PREFIX + providerId, expanded).apply();
    }

    public boolean isRefreshing() {
        return prefs.getBoolean(KEY_REFRESHING, false);
    }

    public void setRefreshing(boolean refreshing) {
        prefs.edit().putBoolean(KEY_REFRESHING, refreshing).apply();
    }

    private JSONObject readObject(String key) {
        try {
            return new JSONObject(prefs.getString(key, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private boolean isAuthError(String message) {
        return message != null && (message.contains("401") || message.contains("403"));
    }

    private List<ProviderConfig> defaultProviders() {
        List<ProviderConfig> providers = new ArrayList<>();
        providers.add(ProviderConfig.deepSeek());
        providers.add(ProviderConfig.aiCodeMirror());
        return providers;
    }

    private void ensureDefaults(List<ProviderConfig> providers) {
        boolean hasDeepSeek = false;
        boolean hasAiCode = false;
        for (ProviderConfig provider : providers) {
            hasDeepSeek |= PROVIDER_DEEPSEEK.equals(provider.id);
            hasAiCode |= PROVIDER_AICODEMIRROR.equals(provider.id);
        }
        if (!hasDeepSeek) {
            providers.add(ProviderConfig.deepSeek());
        }
        if (!hasAiCode) {
            providers.add(ProviderConfig.aiCodeMirror());
        }
    }

    public static class ProviderConfig {
        public String id;
        public String name;
        public String baseUrl;
        public String loginUrl;
        public boolean enabled = true;
        public String cookie = "";
        public String authToken = "";

        public static ProviderConfig deepSeek() {
            ProviderConfig config = new ProviderConfig();
            config.id = PROVIDER_DEEPSEEK;
            config.name = "DeepSeek";
            config.baseUrl = DEEPSEEK_BASE_URL;
            config.loginUrl = DEEPSEEK_BASE_URL + "/usage";
            return config;
        }

        public static ProviderConfig aiCodeMirror() {
            ProviderConfig config = new ProviderConfig();
            config.id = PROVIDER_AICODEMIRROR;
            config.name = "AICode";
            config.baseUrl = AICODEMIRROR_BASE_URL;
            config.loginUrl = AICODEMIRROR_BASE_URL + "/dashboard";
            return config;
        }

        public boolean hasCredential() {
            return notBlank(cookie) || notBlank(authToken);
        }

        public static ProviderConfig fromJson(JSONObject object, SecretBox secretBox) {
            ProviderConfig config = new ProviderConfig();
            config.id = object.optString("id", "");
            config.name = object.optString("name", config.id);
            config.baseUrl = object.optString("baseUrl", "");
            config.loginUrl = object.optString("loginUrl", config.baseUrl);
            config.enabled = object.optBoolean("enabled", true);
            config.cookie = secretBox.decrypt(object.optString("cookie", ""));
            config.authToken = secretBox.decrypt(object.optString("authToken", ""));
            return config;
        }

        public JSONObject toJson(SecretBox secretBox) {
            JSONObject object = new JSONObject();
            try {
                object.put("id", id);
                object.put("name", name);
                object.put("baseUrl", baseUrl);
                object.put("loginUrl", loginUrl);
                object.put("enabled", enabled);
                object.put("cookie", secretBox.encrypt(cookie));
                object.put("authToken", secretBox.encrypt(authToken));
            } catch (JSONException ignored) {
            }
            return object;
        }
    }

    public static class ProviderSnapshot {
        public String providerId = "";
        public String providerName = "";
        public String currency = "CNY";
        public double balance = 0.0;
        public double todaySpend = 0.0;
        public double monthSpend = 0.0;
        public long todayTokens = 0L;
        public long monthTokens = 0L;
        public long lastSyncMillis = 0L;
        public String status = "尚未同步";
        public boolean authExpired = false;
        public List<ModelUsage> models = new ArrayList<>();

        public boolean hasData() {
            return lastSyncMillis > 0L && !"尚未同步".equals(status);
        }

        public void sortAndTrimModels() {
            Collections.sort(models, new Comparator<ModelUsage>() {
                @Override
                public int compare(ModelUsage left, ModelUsage right) {
                    int byCost = Double.compare(right.cost, left.cost);
                    if (byCost != 0) {
                        return byCost;
                    }
                    return Long.compare(right.totalTokens(), left.totalTokens());
                }
            });
            if (models.size() > 2) {
                models = new ArrayList<>(models.subList(0, 2));
            }
        }

        public static ProviderSnapshot fromJson(JSONObject object) {
            ProviderSnapshot snapshot = new ProviderSnapshot();
            snapshot.providerId = object.optString("providerId", "");
            snapshot.providerName = object.optString("providerName", "");
            snapshot.currency = object.optString("currency", "CNY");
            snapshot.balance = object.optDouble("balance", 0.0);
            snapshot.todaySpend = object.optDouble("todaySpend", 0.0);
            snapshot.monthSpend = object.optDouble("monthSpend", 0.0);
            snapshot.todayTokens = object.optLong("todayTokens", 0L);
            snapshot.monthTokens = object.optLong("monthTokens", 0L);
            snapshot.lastSyncMillis = object.optLong("lastSyncMillis", 0L);
            snapshot.status = object.optString("status", "尚未同步");
            snapshot.authExpired = object.optBoolean("authExpired", false);
            JSONArray rows = object.optJSONArray("models");
            if (rows != null) {
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    if (row != null) {
                        snapshot.models.add(ModelUsage.fromJson(row));
                    }
                }
            }
            return snapshot;
        }

        public JSONObject toJson() {
            JSONObject object = new JSONObject();
            JSONArray rows = new JSONArray();
            for (ModelUsage model : models) {
                rows.put(model.toJson());
            }
            try {
                object.put("providerId", providerId);
                object.put("providerName", providerName);
                object.put("currency", currency);
                object.put("balance", balance);
                object.put("todaySpend", todaySpend);
                object.put("monthSpend", monthSpend);
                object.put("todayTokens", todayTokens);
                object.put("monthTokens", monthTokens);
                object.put("lastSyncMillis", lastSyncMillis);
                object.put("status", status);
                object.put("authExpired", authExpired);
                object.put("models", rows);
            } catch (JSONException ignored) {
            }
            return object;
        }
    }

    public static class ModelUsage {
        public String model = "";
        public long inputTokens = 0L;
        public long outputTokens = 0L;
        public long cacheTokens = 0L;
        public long cacheMissTokens = 0L;
        public long requests = 0L;
        public double cost = 0.0;
        public boolean showCacheHitRate = true;

        public long totalTokens() {
            return inputTokens + outputTokens;
        }

        public double cacheHitRate() {
            long total = cacheTokens + cacheMissTokens;
            if (total <= 0L) {
                return -1.0;
            }
            return cacheTokens * 100.0 / total;
        }

        public static ModelUsage fromJson(JSONObject object) {
            ModelUsage usage = new ModelUsage();
            usage.model = object.optString("model", "");
            usage.inputTokens = object.optLong("inputTokens", 0L);
            usage.outputTokens = object.optLong("outputTokens", 0L);
            usage.cacheTokens = object.optLong("cacheTokens", 0L);
            usage.cacheMissTokens = object.optLong("cacheMissTokens", 0L);
            usage.requests = object.optLong("requests", 0L);
            usage.cost = object.optDouble("cost", 0.0);
            usage.showCacheHitRate = object.optBoolean("showCacheHitRate", true);
            return usage;
        }

        public JSONObject toJson() {
            JSONObject object = new JSONObject();
            try {
                object.put("model", model);
                object.put("inputTokens", inputTokens);
                object.put("outputTokens", outputTokens);
                object.put("cacheTokens", cacheTokens);
                object.put("cacheMissTokens", cacheMissTokens);
                object.put("requests", requests);
                object.put("cost", cost);
                object.put("showCacheHitRate", showCacheHitRate);
            } catch (JSONException ignored) {
            }
            return object;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
