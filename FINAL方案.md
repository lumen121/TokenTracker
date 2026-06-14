# Token Tracker 最终方案

## 项目概述

Android AI 用量桌面小组件，支持 DeepSeek 和 AICodeMirror 两个厂商。

## 小组件

| 项 | 值 |
|---|---|
| 宽度 | 300dp × `targetCellWidth="4"` |
| 高度 | `minHeight="165dp"`, `resizeMode="none"` |
| 自动刷新 | AlarmManager 每 30 分钟唤醒 |
| 手动刷新 | 小组件右上角 ↻ 按钮 |

**布局结构**：

```
外层 LinearLayout (match_parent, 无背景, gravity=top)
  └── 内层 LinearLayout (wrap_content, 圆角背景)
        ├── 标题栏 "AI Usage" + 刷新按钮
        ├── 厂商一 (默认展开, 最多 2 个模型)
        └── 厂商二
```

> `resizeMode="none"` 让启动器按 `minHeight` 分配高度，不按网格单元取整。165dp 恰好容纳两厂商展开后的内容，无多余空白。

## 数据来源

### DeepSeek

| 接口 | 用途 |
|---|---|
| `/api/v0/users/get_user_summary` | 余额、月度消费 |
| `/api/v0/usage/amount` | 模型用量（Token、请求数） |
| `/api/v0/usage/cost` | 模型费用 |

- 认证：Bearer Token，通过 WebView 登录自动捕获
- **日期按 UTC 时区计算**，对齐 DeepSeek 的数据更新周期（UTC+0 零点，≈ 北京时间 8:00）
- 费用通过模型名模糊匹配关联（amount/cost 两接口模型名可能不同）

**Token 字段映射**：

| 字段 | 计算方式 |
|---|---|
| 输入 Token | PROMPT_TOKEN + CACHE_HIT + CACHE_MISS |
| 输出 Token | RESPONSE_TOKEN |
| 总 Token | 输入 + 输出 |
| 缓存命中率 | CACHE_HIT / (CACHE_HIT + CACHE_MISS) |

### AICodeMirror

| 接口 | 用途 |
|---|---|
| `/api/wallet` | 余额 |
| `/api/user/usage` | 用量记录（按日过滤） |

- 认证：Cookie，通过 WebView 登录自动捕获
- 日期按本地时区

## App

App 仅用于登录配置，小组件是主入口。

| 页面 | 功能 |
|---|---|
| MainActivity | 登录状态管理、手动刷新、高级配置（手动 Cookie/Token） |
| LoginActivity | WebView 打开厂商登录页，自动捕获凭证 |

## 刷新策略

| 方式 | 实现 |
|---|---|
| 定时 (30 分钟) | `AlarmManager.setInexactRepeating`（国产手机比 `updatePeriodMillis` 可靠） |
| 手动 | 小组件 ↻ 按钮 → `ACTION_REFRESH_WIDGET` → `UsageSyncer.syncAllAsync()` |
| App | MainActivity 中"刷新全部数据"按钮 |

## 安全

- Cookie 和 Token 用 AES-256-GCM 加密存储（`SecretBox`）
- 登录页 WebView 自动检测 `Authorization` header（DeepSeek）和 Cookie（AICodeMirror）
- 界面不展示明文凭证

## 构建发布

签名配置在 `app/build.gradle` 的 `signingConfigs.release`。Android Studio 中切换到 release variant → Build APK，输出 `app-release.apk` 可直接安装。

> 已生成 JKS 密钥库 `tokentracker.jks`（别名 tokentracker，密码 tokentracker）。

## 已知限制

- DeepSeek 和 AICodeMirror 接口非公开 API，网站改版后需适配
- 小组件桌面标签由启动器控制，App 端无法隐藏
- DeepSeek 当天数据 UTC+0 零点后才更新，在此之前回退到月度总量
- 部分启动器可能仍按网格取整小组件高度，导致底部有透明空白
