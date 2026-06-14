package com.tokentracker.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int CLR_BG = Color.rgb(247, 249, 252);
    private static final int CLR_PRIMARY = Color.rgb(13, 100, 120);
    private static final int CLR_SECONDARY = Color.rgb(225, 124, 90);
    private static final int CLR_TEXT = Color.rgb(20, 28, 38);
    private static final int CLR_TEXT_SEC = Color.rgb(102, 116, 133);
    private static final int CLR_ACCENT = Color.rgb(13, 100, 120);
    private static final int CLR_TOKEN = Color.rgb(52, 91, 115);
    private static final int CLR_HIT = Color.rgb(55, 123, 89);
    private static final int CLR_WARM = Color.rgb(179, 92, 62);
    private static final int CLR_METRIC_BG = Color.rgb(238, 244, 246);
    private static final int CLR_BORDER = Color.rgb(217, 226, 234);
    private static final int CLR_REFRESH_BG = Color.rgb(221, 239, 243);

    private TokenStore store;
    private LinearLayout providerList;
    private Button refreshButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new TokenStore(this);
        buildUi();
        refreshProviderCards();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (providerList != null) {
            refreshProviderCards();
        }
    }

    private void buildUi() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(CLR_BG);
        scrollView.setFitsSystemWindows(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(24));
        scrollView.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        TextView title = text("Token Tracker", 24, CLR_PRIMARY, true);
        root.addView(title);

        TextView subtitle = text("配置登录状态；主要信息显示在桌面小组件。", 13, CLR_TEXT_SEC, false);
        subtitle.setPadding(0, dp(4), 0, dp(14));
        root.addView(subtitle);

        providerList = new LinearLayout(this);
        providerList.setOrientation(LinearLayout.VERTICAL);
        root.addView(providerList, matchWrap());

        refreshButton = styledButton("刷新全部数据", CLR_ACCENT, Color.WHITE,
                new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                syncAll();
            }
        });
        LinearLayout.LayoutParams refreshParams = matchWrap();
        refreshParams.topMargin = dp(12);
        root.addView(refreshButton, refreshParams);

        setContentView(scrollView);
    }

    private void refreshProviderCards() {
        providerList.removeAllViews();
        List<TokenStore.ProviderConfig> providers = store.getProviders();
        for (TokenStore.ProviderConfig provider : providers) {
            providerList.addView(providerCard(provider), cardParams());
        }
    }

    private View providerCard(final TokenStore.ProviderConfig provider) {
        final TokenStore.ProviderSnapshot snapshot = store.getSnapshot(provider.id);

        LinearLayout card = panel(Color.WHITE, dp(10));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(header, matchWrap());

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        header.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        names.addView(text(provider.name, 18, CLR_PRIMARY, true));
        names.addView(text(credentialText(provider) + " · " + snapshot.status,
                12, CLR_TEXT_SEC, false));

        Button loginButton = styledSmallButton("登录/重登", CLR_PRIMARY, Color.WHITE,
                new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent intent = new Intent(MainActivity.this, LoginActivity.class);
                intent.putExtra(LoginActivity.EXTRA_PROVIDER_ID, provider.id);
                startActivity(intent);
            }
        });
        header.addView(loginButton);

        card.addView(metricRow(snapshot));

        Button advancedButton = smallButton("高级配置", null);
        card.addView(advancedButton, matchWrap());

        final LinearLayout advanced = new LinearLayout(this);
        advanced.setOrientation(LinearLayout.VERTICAL);
        advanced.setVisibility(View.GONE);
        card.addView(advanced, matchWrap());

        final EditText cookieInput = input("手动 Cookie（留空则不修改）", true);
        advanced.addView(cookieInput);

        final EditText tokenInput;
        if (TokenStore.PROVIDER_DEEPSEEK.equals(provider.id)) {
            tokenInput = input("DeepSeek Bearer Token（可选，留空不修改）", true);
            advanced.addView(tokenInput);
        } else {
            tokenInput = null;
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        advanced.addView(actions, matchWrap());

        actions.addView(smallButton("保存兜底配置", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String cookie = clean(cookieInput);
                if (!cookie.isEmpty()) {
                    provider.cookie = cookie;
                }
                if (tokenInput != null) {
                    String token = clean(tokenInput);
                    if (!token.isEmpty()) {
                        provider.authToken = token;
                    }
                }
                store.saveProvider(provider);
                refreshProviderCards();
                Toast.makeText(MainActivity.this, "已保存", Toast.LENGTH_SHORT).show();
            }
        }), new LinearLayout.LayoutParams(0, dp(42), 1f));

        actions.addView(smallButton("清除登录", new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                provider.cookie = "";
                provider.authToken = "";
                store.saveProvider(provider);
                refreshProviderCards();
                TokenWidgetProvider.updateAllWidgets(MainActivity.this);
                Toast.makeText(MainActivity.this, "已清除", Toast.LENGTH_SHORT).show();
            }
        }), new LinearLayout.LayoutParams(0, dp(42), 1f));

        advancedButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean show = advanced.getVisibility() != View.VISIBLE;
                advanced.setVisibility(show ? View.VISIBLE : View.GONE);
                ((Button) view).setText(show ? "收起高级配置" : "高级配置");
            }
        });

        return card;
    }

    private View metricRow(TokenStore.ProviderSnapshot snapshot) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(8));

        boolean hasData = snapshot.lastSyncMillis > 0L;

        row.addView(metricChip("余额", hasData ? "¥" + money(snapshot.balance) : "--", CLR_ACCENT));
        row.addView(metricChip("今日", hasData ? "¥" + money(snapshot.todaySpend) : "--", CLR_WARM));
        row.addView(metricChip("本月", hasData ? "¥" + money(snapshot.monthSpend) : "--", CLR_TOKEN));

        String time = snapshot.lastSyncMillis > 0L
                ? new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date(snapshot.lastSyncMillis))
                : "未同步";
        TextView timeView = text(time, 11, CLR_TEXT_SEC, false);
        timeView.setPadding(dp(8), 0, 0, 0);
        row.addView(timeView);

        return row;
    }

    private TextView metricChip(String label, String value, int accentColor) {
        TextView chip = new TextView(this);
        chip.setText(label + " " + value);
        chip.setTextSize(12);
        chip.setTextColor(accentColor);
        chip.setTypeface(Typeface.DEFAULT_BOLD);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(6));
        bg.setColor(CLR_METRIC_BG);
        bg.setStroke(dp(1), CLR_BORDER);
        chip.setBackground(bg);

        chip.setPadding(dp(8), dp(4), dp(8), dp(4));
        chip.setSingleLine(true);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(6);
        chip.setLayoutParams(params);

        return chip;
    }

    private void syncAll() {
        refreshButton.setEnabled(false);
        refreshButton.setText("刷新中...");
        new UsageSyncer(this).syncAllAsync(new UsageSyncer.Callback() {
            @Override
            public void onComplete() {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        refreshButton.setEnabled(true);
                        refreshButton.setText("刷新全部数据");
                        refreshProviderCards();
                        TokenWidgetProvider.updateAllWidgets(MainActivity.this);
                        Toast.makeText(MainActivity.this, "刷新完成", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private String credentialText(TokenStore.ProviderConfig provider) {
        String cookie = provider.cookie == null || provider.cookie.isEmpty() ? "Cookie 未保存" : "Cookie 已保存";
        if (TokenStore.PROVIDER_DEEPSEEK.equals(provider.id)) {
            String token = provider.authToken == null || provider.authToken.isEmpty()
                    ? "Token 未保存"
                    : "Token 已保存";
            return cookie + " / " + token;
        }
        return cookie;
    }

    private LinearLayout panel(int color, int radius) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(radius);
        background.setStroke(dp(1), CLR_BORDER);
        panel.setBackground(background);
        return panel;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) {
            text.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return text;
    }

    private EditText input(String hint, boolean password) {
        EditText editText = new EditText(this);
        editText.setHint(hint);
        editText.setSingleLine(true);
        editText.setTextSize(13);
        editText.setInputType(InputType.TYPE_CLASS_TEXT
                | (password ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_NORMAL));
        editText.setPadding(0, dp(8), 0, dp(8));
        return editText;
    }

    private Button button(String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        return button;
    }

    private Button styledButton(String label, int bgColor, int textColor,
                                View.OnClickListener listener) {
        Button button = button(label, listener);
        button.setTextColor(textColor);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        bg.setColor(bgColor);
        button.setBackground(bg);
        return button;
    }

    private Button styledSmallButton(String label, int bgColor, int textColor,
                                     View.OnClickListener listener) {
        Button button = styledButton(label, bgColor, textColor, listener);
        button.setTextSize(12);
        button.setPadding(dp(10), dp(6), dp(10), dp(6));
        button.setTypeface(Typeface.DEFAULT);
        return button;
    }

    private Button smallButton(String label, View.OnClickListener listener) {
        Button button = button(label, listener);
        button.setTextSize(12);
        return button;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(12);
        return params;
    }

    private String clean(EditText editText) {
        return editText.getText().toString().trim();
    }

    private String money(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
