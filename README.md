# Token Tracker

Android 桌面小组件，查看 DeepSeek 和 AICodeMirror 的余额、消费和模型用量。

![效果图](screenshot.jpg)

## 功能

- **桌面小组件**：余额、今日消费、月度消费、Top 2 模型明细
- **自动刷新**：每 30 分钟（AlarmManager）
- **手动刷新**：小组件 ↻ 按钮
- **登录管理**：WebView 自动捕获凭证，加密存储

## 构建

Android Studio → 切换到 release → Build APK。签名已配置在 `app/build.gradle`。

## 详细方案

见 [FINAL方案.md](FINAL方案.md)。
