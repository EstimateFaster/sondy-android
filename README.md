# Sondy Android

Sondy 原生 Android 客户端（Kotlin + Jetpack Compose，Android 12+ / minSdk 31）。

## 模块结构

- `engine-contract`：未来有声书生成引擎接入契约与 `DisabledGenerationEngine`（纯 Kotlin 模块，不含真实 LLM/TTS/FFmpeg 流水线）。
- `core-network`：Sondy Cloud API v1 协议层、DTO、Envelope 解析、PKCE、单飞（single-flight）Token 刷新、自定义模型安全直连测试与 OpenAPI 契约测试。
- `core-data`：Room 本地元数据、Android Keystore AES-GCM 加密会话与模型密钥存储、DataStore 偏好、SAF 流式 TXT 导入与章节识别、本地封面处理与音频导出。
- `app`：Resonance 设计系统（深浅独立双主题、字体、SVG 图标、程序化书封、波浪进度、个人订阅票券）、Media3 后台播放服务与全量原生页面。

## 构建变体

| 变体 | 包名 (`applicationId`) | Cloud Base URL | App Link 回调 | 引擎绑定 |
|---|---|---|---|---|
| `prodRelease` | `sondy.fasite.bluebridge` | `https://sondy.fasite.cc` | `https://sondy.fasite.cc/app/auth/callback` | 仅 `DisabledGenerationEngine` |
| `prodDebug` | `sondy.fasite.bluebridge.debug` | `https://sondy.fasite.cc` | `https://sondy.fasite.cc/app/auth/callback` | `DebugMockGenerationEngine`（隔离） |
| `stagingRelease` | `sondy.fasite.bluebridge.staging` | `https://sondy-staging.fasite.cc` | `https://sondy-staging.fasite.cc/app/auth/callback` | 仅 `DisabledGenerationEngine` |
| `stagingDebug` | `sondy.fasite.bluebridge.staging.debug` | `https://sondy-staging.fasite.cc` | `https://sondy-staging.fasite.cc/app/auth/callback` | `DebugMockGenerationEngine`（隔离） |

## 常用构建与验证命令

```bash
./gradlew testProdDebugUnitTest testStagingDebugUnitTest
./gradlew lintProdDebug
./gradlew assembleProdDebug assembleStagingDebug
```

正式 Release / Staging 签名构建通过 `.github/workflows/release.yml` 与 GitHub Actions Secrets 执行，密钥禁止提交至仓库。
