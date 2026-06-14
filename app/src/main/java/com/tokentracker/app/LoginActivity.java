package com.tokentracker.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Message;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;

public class LoginActivity extends Activity {
    public static final String EXTRA_PROVIDER_ID = "provider_id";

    private static final int CLR_PRIMARY = Color.rgb(13, 100, 120);
    private static final int CLR_BG = Color.rgb(247, 249, 252);
    private static final int CLR_TEXT_SEC = Color.rgb(102, 116, 133);

    private TokenStore store;
    private TokenStore.ProviderConfig config;
    private WebView webView;
    private Button saveButton;
    private TextView statusText;
    private boolean saved;
    private boolean saving;
    private String observedAuthToken = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new TokenStore(this);
        String providerId = getIntent().getStringExtra(EXTRA_PROVIDER_ID);
        config = store.getProvider(providerId);
        if (config == null) {
            finish();
            return;
        }
        buildUi();
        webView.loadUrl(config.loginUrl);
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(CLR_BG);
        root.setFitsSystemWindows(true);

        statusText = new TextView(this);
        statusText.setText("登录完成后会自动保存；如果没有自动返回，可点下方按钮。");
        statusText.setTextColor(CLR_TEXT_SEC);
        statusText.setTextSize(13);
        statusText.setPadding(dp(12), dp(10), dp(12), dp(4));
        root.addView(statusText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        saveButton = new Button(this);
        saveButton.setText("保存并返回");
        saveButton.setAllCaps(false);
        saveButton.setTextColor(Color.WHITE);
        saveButton.setTextSize(14);
        saveButton.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        bg.setColor(CLR_PRIMARY);
        saveButton.setBackground(bg);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        btnParams.setMargins(dp(12), dp(4), dp(12), 0);
        root.addView(saveButton, btnParams);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString() + " TokenTrackerAndroid/1.0");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                captureAuthorizationHeader(request);
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                tryAutoSave(url);
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(
                    WebView view,
                    boolean isDialog,
                    boolean isUserGesture,
                    Message resultMsg
            ) {
                WebView child = new WebView(LoginActivity.this);
                child.getSettings().setJavaScriptEnabled(true);
                child.getSettings().setDomStorageEnabled(true);
                child.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String url) {
                        webView.loadUrl(url);
                    }
                });
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(child);
                resultMsg.sendToTarget();
                return true;
            }
        });
        root.addView(webView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                captureLoginState();
            }
        });

        setContentView(root);
    }

    private void captureLoginState() {
        captureLoginState(false);
    }

    private void captureLoginState(final boolean automatic) {
        if (saved || saving) {
            return;
        }
        saving = true;
        saveButton.setEnabled(false);
        statusText.setText(automatic ? "检测到登录状态，正在保存..." : "正在保存登录状态...");
        CookieManager.getInstance().flush();
        final String cookie = bestCookie();
        webView.evaluateJavascript(storageDumpScript(), new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                String token = !observedAuthToken.isEmpty()
                        ? observedAuthToken
                        : extractBearerToken(decodeJsString(value));
                if (!hasLoginCredential(cookie, token, automatic) && automatic) {
                    saving = false;
                    saveButton.setEnabled(true);
                    statusText.setText("请完成登录；登录成功后会自动保存。");
                    return;
                }
                if (!hasLoginCredential(cookie, token, automatic)) {
                    saving = false;
                    saveButton.setEnabled(true);
                    statusText.setText("未检测到可用登录状态，请确认已登录。");
                    Toast.makeText(LoginActivity.this, "未检测到登录状态", Toast.LENGTH_SHORT).show();
                    return;
                }
                config.cookie = cookie == null ? "" : cookie;
                if (!token.isEmpty()) {
                    config.authToken = token;
                }
                store.saveProvider(config);
                saved = true;
                new UsageSyncer(LoginActivity.this).syncAllAsync(new UsageSyncer.Callback() {
                    @Override
                    public void onComplete() {
                        TokenWidgetProvider.updateAllWidgets(LoginActivity.this);
                    }
                });
                Toast.makeText(LoginActivity.this, "已保存登录状态", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
    }

    private void tryAutoSave(String url) {
        if (saved || url == null) {
            return;
        }
        boolean likelyLoggedIn = false;
        if (TokenStore.PROVIDER_DEEPSEEK.equals(config.id)) {
            likelyLoggedIn = !observedAuthToken.isEmpty();
        } else if (TokenStore.PROVIDER_AICODEMIRROR.equals(config.id)) {
            likelyLoggedIn = url.contains("/dashboard");
        }
        if (likelyLoggedIn) {
            captureLoginState(true);
        }
    }

    private void captureAuthorizationHeader(WebResourceRequest request) {
        if (!TokenStore.PROVIDER_DEEPSEEK.equals(config.id) || request == null || request.getUrl() == null) {
            return;
        }
        String url = request.getUrl().toString();
        if (!url.contains("platform.deepseek.com/api/v0/")) {
            return;
        }
        String auth = request.getRequestHeaders().get("Authorization");
        if (auth == null || auth.isEmpty()) {
            auth = request.getRequestHeaders().get("authorization");
        }
        if (auth == null || auth.isEmpty()) {
            return;
        }
        if (auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            auth = auth.substring(7).trim();
        }
        if (auth.length() <= 40) {
            return;
        }
        observedAuthToken = auth;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!saved) {
                    statusText.setText("已捕获 DeepSeek 授权信息，正在保存...");
                    captureLoginState(true);
                }
            }
        });
    }

    private String bestCookie() {
        String cookie = CookieManager.getInstance().getCookie(config.baseUrl);
        if ((cookie == null || cookie.isEmpty()) && webView.getUrl() != null) {
            cookie = CookieManager.getInstance().getCookie(webView.getUrl());
        }
        return cookie == null ? "" : cookie;
    }

    private boolean hasLoginCredential(String cookie, String token, boolean automatic) {
        if (TokenStore.PROVIDER_DEEPSEEK.equals(config.id)) {
            if (!automatic) {
                return (cookie != null && !cookie.isEmpty()) || (token != null && !token.isEmpty());
            }
            return token != null && !token.isEmpty();
        }
        if (TokenStore.PROVIDER_AICODEMIRROR.equals(config.id)) {
            return cookie != null && cookie.contains("__Secure-authjs.session-token");
        }
        return cookie != null && !cookie.isEmpty();
    }

    private String storageDumpScript() {
        return "(function(){"
                + "function dump(s){var o={};for(var i=0;i<s.length;i++){var k=s.key(i);o[k]=s.getItem(k);}return o;}"
                + "return JSON.stringify({local:dump(localStorage),session:dump(sessionStorage)});"
                + "})()";
    }

    private String decodeJsString(String value) {
        if (value == null || value.equals("null")) {
            return "";
        }
        try {
            return new JSONArray("[" + value + "]").getString(0);
        } catch (Exception e) {
            return value;
        }
    }

    private String extractBearerToken(String json) {
        if (!TokenStore.PROVIDER_DEEPSEEK.equals(config.id) || json == null || json.isEmpty()) {
            return "";
        }
        try {
            JSONObject root = new JSONObject(json);
            String token = findToken(root);
            if (token.startsWith("Bearer ")) {
                return token.substring(7);
            }
            return token;
        } catch (Exception e) {
            return "";
        }
    }

    private String findToken(Object value) throws Exception {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object child = object.opt(key);
                String lowerKey = key.toLowerCase();
                if (lowerKey.contains("token")
                        || lowerKey.contains("authorization")
                        || lowerKey.contains("auth")) {
                    String token = asToken(child, true);
                    if (!token.isEmpty()) {
                        return token;
                    }
                }
                String nested = findToken(child);
                if (!nested.isEmpty()) {
                    return nested;
                }
            }
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) {
                String nested = findToken(array.opt(i));
                if (!nested.isEmpty()) {
                    return nested;
                }
            }
        } else {
            return asToken(value, false);
        }
        return "";
    }

    private String asToken(Object value, boolean fromTokenKey) {
        if (!(value instanceof String)) {
            return "";
        }
        String text = ((String) value).trim();
        if (text.startsWith("{")) {
            try {
                String nested = findToken(new JSONObject(text));
                if (!nested.isEmpty()) {
                    return nested;
                }
            } catch (Exception ignored) {
            }
        }
        if (text.startsWith("Bearer ")) {
            text = text.substring(7).trim();
        }
        if (text.startsWith("eyJ") && text.length() > 80) {
            return text;
        }
        if (fromTokenKey && text.length() > 40 && !text.contains(" ") && !text.startsWith("http")) {
            return text;
        }
        return "";
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
