package com.tokentracker.app;

import android.content.Context;

import java.util.List;

public class UsageSyncer {
    private static final int MAX_RETRIES = 3;
    private static final long RETRY_DELAY_MS = 2000;

    public interface Callback {
        void onComplete();
    }

    private final Context context;
    private final TokenStore store;

    public UsageSyncer(Context context) {
        this.context = context.getApplicationContext();
        this.store = new TokenStore(this.context);
    }

    public void syncAllAsync(final Callback callback) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                syncAll();
                if (callback != null) {
                    callback.onComplete();
                }
            }
        }).start();
    }

    public void syncAll() {
        List<TokenStore.ProviderConfig> providers = store.getProviders();
        for (TokenStore.ProviderConfig provider : providers) {
            if (!provider.enabled) {
                continue;
            }
            if (!provider.hasCredential()) {
                store.saveSyncError(provider.id, provider.name, "未登录");
                continue;
            }
            syncWithRetry(provider);
        }
    }

    private void syncWithRetry(TokenStore.ProviderConfig provider) {
        Exception lastError = null;
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                TokenStore.ProviderSnapshot snapshot;
                if (TokenStore.PROVIDER_DEEPSEEK.equals(provider.id)) {
                    snapshot = new DeepSeekConsoleClient().fetch(provider);
                } else if (TokenStore.PROVIDER_AICODEMIRROR.equals(provider.id)) {
                    snapshot = new AiCodeMirrorClient().fetch(provider);
                } else {
                    return;
                }
                store.saveSnapshot(snapshot);
                return;
            } catch (Exception e) {
                lastError = e;
                if (attempt < MAX_RETRIES - 1) {
                    try {
                        Thread.sleep(RETRY_DELAY_MS);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        }
        store.saveSyncError(provider.id, provider.name,
                "同步失败(" + MAX_RETRIES + "次): " + lastError.getMessage());
    }
}
