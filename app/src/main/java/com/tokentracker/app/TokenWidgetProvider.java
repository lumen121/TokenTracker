package com.tokentracker.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class TokenWidgetProvider extends AppWidgetProvider {
    private static final String ACTION_ALARM_REFRESH = "com.tokentracker.app.ALARM_REFRESH";
    private static final long ALARM_INTERVAL_MS = 30 * 60 * 1000L;
    public static final String ACTION_REFRESH_WIDGET = "com.tokentracker.app.REFRESH_WIDGET";
    public static final String ACTION_TOGGLE_PROVIDER = "com.tokentracker.app.TOGGLE_PROVIDER";
    public static final String EXTRA_PROVIDER_ID = "provider_id";

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        scheduleAlarm(context);
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        cancelAlarm(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            updateWidget(context, appWidgetManager, widgetId);
        }
        syncThenUpdate(context.getApplicationContext(), appWidgetManager, appWidgetIds);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null || intent.getAction() == null) {
            return;
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName componentName = new ComponentName(context, TokenWidgetProvider.class);
        int[] ids = manager.getAppWidgetIds(componentName);

        if (ACTION_REFRESH_WIDGET.equals(intent.getAction())
                || ACTION_ALARM_REFRESH.equals(intent.getAction())) {
            if (ACTION_ALARM_REFRESH.equals(intent.getAction())) {
                final PendingResult pending = goAsync();
                syncThenUpdateWithPending(context.getApplicationContext(), manager, ids, pending);
            } else {
                syncThenUpdate(context.getApplicationContext(), manager, ids);
            }
        } else if (ACTION_TOGGLE_PROVIDER.equals(intent.getAction())) {
            TokenStore store = new TokenStore(context);
            String providerId = intent.getStringExtra(EXTRA_PROVIDER_ID);
            store.setExpanded(providerId, !store.isExpanded(providerId));
            updateAllWidgets(context);
        }
    }

    public static void updateAllWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName componentName = new ComponentName(context, TokenWidgetProvider.class);
        int[] ids = manager.getAppWidgetIds(componentName);
        for (int id : ids) {
            updateWidget(context, manager, id);
        }
    }

    private static void updateWidget(Context context, AppWidgetManager manager, int widgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.token_widget);
        try {
            TokenStore store = new TokenStore(context);
            bindHeader(views, store.isRefreshing());
            List<TokenStore.ProviderConfig> providers = store.getProviders();
            if (providers.size() > 0) {
                bindProvider(context, views, store, providers.get(0), true);
            } else {
                bindEmptyProvider(views, true);
            }
            if (providers.size() > 1) {
                bindProvider(context, views, store, providers.get(1), false);
            } else {
                bindEmptyProvider(views, false);
            }
        } catch (Exception e) {
            bindCrashFallback(views);
        }

        int flags = pendingIntentFlags();
        Intent openAppIntent = new Intent(context, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 0, openAppIntent, flags)
        );

        Intent refreshIntent = new Intent(context, TokenWidgetProvider.class);
        refreshIntent.setAction(ACTION_REFRESH_WIDGET);
        views.setOnClickPendingIntent(
                R.id.widget_refresh,
                PendingIntent.getBroadcast(context, 1, refreshIntent, flags)
        );

        manager.updateAppWidget(widgetId, views);
    }

    private static void bindHeader(RemoteViews views, boolean refreshing) {
        views.setTextViewText(R.id.widget_title, refreshing ? "AI Usage · 刷新中" : "AI Usage");
        views.setTextViewText(R.id.widget_refresh_label, refreshing ? "同步中" : "全部刷新");
        views.setTextViewText(R.id.widget_refresh, refreshing ? "..." : "↻");
    }

    private static void bindCrashFallback(RemoteViews views) {
        bindHeader(views, false);
        views.setTextViewText(R.id.provider_one_toggle, "");
        views.setTextViewText(R.id.provider_one_name, "Token");
        views.setTextViewText(R.id.provider_one_balance, "--");
        views.setTextViewText(R.id.provider_one_today, "配置");
        views.setTextViewText(R.id.provider_one_month, "后刷新");
        views.setTextViewText(R.id.provider_one_time, "");
        views.setViewVisibility(R.id.provider_one_model_one, View.VISIBLE);
        setModelText(views, R.id.provider_one_model_one, "打开 App", "检查配置", "", "");
        views.setViewVisibility(R.id.provider_one_model_two, View.GONE);
        clearModelText(views, R.id.provider_one_model_two);
        bindEmptyProvider(views, false);
    }

    private static void bindEmptyProvider(RemoteViews views, boolean first) {
        int toggleId = first ? R.id.provider_one_toggle : R.id.provider_two_toggle;
        int nameId = first ? R.id.provider_one_name : R.id.provider_two_name;
        int balanceId = first ? R.id.provider_one_balance : R.id.provider_two_balance;
        int todayId = first ? R.id.provider_one_today : R.id.provider_two_today;
        int monthId = first ? R.id.provider_one_month : R.id.provider_two_month;
        int timeId = first ? R.id.provider_one_time : R.id.provider_two_time;
        int modelOneId = first ? R.id.provider_one_model_one : R.id.provider_two_model_one;
        int modelTwoId = first ? R.id.provider_one_model_two : R.id.provider_two_model_two;

        views.setTextViewText(toggleId, "");
        views.setTextViewText(nameId, "--");
        views.setTextViewText(balanceId, "--");
        views.setTextViewText(todayId, "");
        views.setTextViewText(monthId, "");
        views.setTextViewText(timeId, "");
        views.setViewVisibility(modelOneId, View.GONE);
        views.setViewVisibility(modelTwoId, View.GONE);
        clearModelText(views, modelOneId);
        clearModelText(views, modelTwoId);
    }

    private static void bindProvider(
            Context context,
            RemoteViews views,
            TokenStore store,
            TokenStore.ProviderConfig config,
            boolean first
    ) {
        TokenStore.ProviderSnapshot snapshot = store.getSnapshot(config.id);
        boolean expanded = store.isExpanded(config.id);

        int toggleId = first ? R.id.provider_one_toggle : R.id.provider_two_toggle;
        int nameId = first ? R.id.provider_one_name : R.id.provider_two_name;
        int balanceId = first ? R.id.provider_one_balance : R.id.provider_two_balance;
        int todayId = first ? R.id.provider_one_today : R.id.provider_two_today;
        int monthId = first ? R.id.provider_one_month : R.id.provider_two_month;
        int timeId = first ? R.id.provider_one_time : R.id.provider_two_time;
        int modelOneId = first ? R.id.provider_one_model_one : R.id.provider_two_model_one;
        int modelTwoId = first ? R.id.provider_one_model_two : R.id.provider_two_model_two;

        views.setTextViewText(toggleId, expanded ? "▾" : "▸");
        views.setTextViewText(nameId, config.name);
        views.setTextViewText(balanceId, snapshot.authExpired ? "重登" : "¥" + money(snapshot.balance));
        views.setTextViewText(todayId, "今 " + moneyWithCurrency(snapshot.todaySpend, snapshot.hasData()));
        views.setTextViewText(monthId, "月 " + moneyWithCurrency(snapshot.monthSpend, snapshot.hasData()));
        views.setTextViewText(timeId, syncTime(snapshot));

        bindModel(views, modelOneId, snapshot, 0, expanded);
        bindModel(views, modelTwoId, snapshot, 1, expanded);

        Intent toggleIntent = new Intent(context, TokenWidgetProvider.class);
        toggleIntent.setAction(ACTION_TOGGLE_PROVIDER);
        toggleIntent.putExtra(EXTRA_PROVIDER_ID, config.id);
        views.setOnClickPendingIntent(
                toggleId,
                PendingIntent.getBroadcast(
                        context,
                        10 + Math.abs(config.id.hashCode()),
                        toggleIntent,
                        pendingIntentFlags()
                )
        );
    }

    private static void bindModel(
            RemoteViews views,
            int rowId,
            TokenStore.ProviderSnapshot snapshot,
            int index,
            boolean expanded
    ) {
        if (!expanded || snapshot.models.size() <= index) {
            views.setViewVisibility(rowId, View.GONE);
            clearModelText(views, rowId);
            return;
        }
        TokenStore.ModelUsage model = snapshot.models.get(index);
        views.setViewVisibility(rowId, View.VISIBLE);
        setModelText(
                views,
                rowId,
                shortModel(model.model),
                tokenText(model),
                hitText(model),
                "¥" + money(model.cost)
        );
    }

    private static void setModelText(
            RemoteViews views,
            int rowId,
            String name,
            String tokens,
            String hit,
            String cost
    ) {
        views.setTextViewText(modelNameId(rowId), name);
        views.setTextViewText(modelTokensId(rowId), tokens);
        views.setTextViewText(modelHitId(rowId), hit);
        views.setTextViewText(modelCostId(rowId), cost);
    }

    private static void clearModelText(RemoteViews views, int rowId) {
        setModelText(views, rowId, "", "", "", "");
    }

    private static String tokenText(TokenStore.ModelUsage model) {
        return "Tok " + TokenFormatter.tokens(model.totalTokens());
    }

    private static String hitText(TokenStore.ModelUsage model) {
        if (model.showCacheHitRate && model.cacheHitRate() >= 0.0) {
            return "Hit " + String.format(Locale.US, "%.0f%%", model.cacheHitRate());
        }
        return "Cache " + TokenFormatter.tokens(model.cacheTokens);
    }

    private static int modelNameId(int rowId) {
        if (rowId == R.id.provider_one_model_one) {
            return R.id.provider_one_model_one_name;
        }
        if (rowId == R.id.provider_one_model_two) {
            return R.id.provider_one_model_two_name;
        }
        if (rowId == R.id.provider_two_model_one) {
            return R.id.provider_two_model_one_name;
        }
        return R.id.provider_two_model_two_name;
    }

    private static int modelTokensId(int rowId) {
        if (rowId == R.id.provider_one_model_one) {
            return R.id.provider_one_model_one_tokens;
        }
        if (rowId == R.id.provider_one_model_two) {
            return R.id.provider_one_model_two_tokens;
        }
        if (rowId == R.id.provider_two_model_one) {
            return R.id.provider_two_model_one_tokens;
        }
        return R.id.provider_two_model_two_tokens;
    }

    private static int modelHitId(int rowId) {
        if (rowId == R.id.provider_one_model_one) {
            return R.id.provider_one_model_one_hit;
        }
        if (rowId == R.id.provider_one_model_two) {
            return R.id.provider_one_model_two_hit;
        }
        if (rowId == R.id.provider_two_model_one) {
            return R.id.provider_two_model_one_hit;
        }
        return R.id.provider_two_model_two_hit;
    }

    private static int modelCostId(int rowId) {
        if (rowId == R.id.provider_one_model_one) {
            return R.id.provider_one_model_one_cost;
        }
        if (rowId == R.id.provider_one_model_two) {
            return R.id.provider_one_model_two_cost;
        }
        if (rowId == R.id.provider_two_model_one) {
            return R.id.provider_two_model_one_cost;
        }
        return R.id.provider_two_model_two_cost;
    }

    private static String shortModel(String model) {
        if (model == null) {
            return "-";
        }
        return model.replace("deepseek-", "").replace(" & deepseek-reasoner", "");
    }

    private static String syncTime(TokenStore.ProviderSnapshot snapshot) {
        if (snapshot.lastSyncMillis <= 0L) {
            return "未同步";
        }
        return new SimpleDateFormat("HH:mm", Locale.US).format(snapshot.lastSyncMillis);
    }

    private static String moneyWithCurrency(double value, boolean hasData) {
        return hasData ? "¥" + money(value) : "--";
    }

    private static String money(double value) {
        if (Math.abs(value) >= 100.0) {
            return String.format(Locale.US, "%.0f", value);
        }
        return String.format(Locale.US, "%.2f", value);
    }

    private static int pendingIntentFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return flags;
    }

    private static void scheduleAlarm(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        Intent intent = new Intent(context, TokenWidgetProvider.class);
        intent.setAction(ACTION_ALARM_REFRESH);
        PendingIntent pending = PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        alarmManager.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + ALARM_INTERVAL_MS,
                ALARM_INTERVAL_MS,
                pending
        );
    }

    private static void cancelAlarm(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        Intent intent = new Intent(context, TokenWidgetProvider.class);
        intent.setAction(ACTION_ALARM_REFRESH);
        PendingIntent pending = PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        alarmManager.cancel(pending);
    }

    private static void syncThenUpdate(
            final Context context,
            final AppWidgetManager manager,
            final int[] widgetIds
    ) {
        syncThenUpdateWithPending(context, manager, widgetIds, null);
    }

    private static void syncThenUpdateWithPending(
            final Context context,
            final AppWidgetManager manager,
            final int[] widgetIds,
            final PendingResult pending
    ) {
        final TokenStore store = new TokenStore(context);
        store.setRefreshing(true);
        for (int widgetId : widgetIds) {
            updateWidget(context, manager, widgetId);
        }
        new UsageSyncer(context).syncAllAsync(new UsageSyncer.Callback() {
            @Override
            public void onComplete() {
                store.setRefreshing(false);
                for (int widgetId : widgetIds) {
                    updateWidget(context, manager, widgetId);
                }
                if (pending != null) {
                    pending.finish();
                }
            }
        });
    }
}
