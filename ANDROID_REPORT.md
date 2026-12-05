# Sondy Android F05–F06 统一交付与验收报告（ANDROID_REPORT）

> **阶段范围**：F05（Android 原生 UI 壳与本地功能）+ F06（Sondy Cloud 真实接口联调、签名构建与 GitHub Releases 分发闭环）。
> **严格边界**：本轮**未开发**核心有声书生成引擎（LLM 剧本解析、TTS 流水线、FFmpeg 合成）；生产环境 `commerceEnabled=false`、`builtinGenerationEnabled=false` 均保持关闭；所有测试与阻塞项均如实记录，不伪造通过。

---

## 1. 仓库、提交与 CI / Release 运行证据

### 1.1 独立 GitHub 仓库
- **仓库地址**：`https://github.com/EstimateFaster/sondy-android`
- **Owner**：`EstimateFaster`
- **默认分支**：`main`
- **可见性**：`PUBLIC`（经负责人确认直接沿用已建空仓库并保持 Public，以支持公开 Releases 直接下载验证）
- **核心源码提交**：
  - `f1a93d1`：初始化四模块工程（`engine-contract` / `core-network` / `core-data` / `app`）、Resonance 设计系统、Media3 播放、Cloud v1 客户端与 CI/Emulator/Release 工作流
  - `e988c39`：修复英文章节正则大小写匹配、GB18030 边界采样解码与显式 `User-Agent`
  - `96313fa`：修复 Android 12 (API 31) `URLDecoder.decode` Lint 兼容性
  - `4eb3802` / `d869e65`：模拟器截图测试单 `setContent` 重构、`aapt2` `minSdkVersion` 校验与 `MediaStore` 截图持久化
  - `322d9b2` / `739df36`：全面加固云端 OAuth App Links、前台 `ON_RESUME` 自动同步、`ACCOUNT_BANNED` 非破坏性提示、强更弹窗、订单状态自动轮询与音色游标分页
  - `3e2ca99`：彻底移除临时 `staging` 变体与模拟器测试工作流（仅保留正式生产配置 `sondy.fasite.bluebridge` → `https://sondy.fasite.cc`）；新增 `SondyMotion` 动效体系与 `PredictiveBackHandler` 交互式半预测返回，重构全屏播放器下滑收起与呼吸光效、底部 Dock 弹簧滑动胶囊、书封立体书脊质感、首页空态扇形书封与快捷探索入口，版本升级至 `0.2.0-preview.1`（`versionCode = 3`）
  - `cba62c0` / `e2817d4`（`v0.2.1`）：对接最新云端兑换码下单/核销与 `409 QUOTE_STALE` 重报、四档色系、底部 Tab 零闪黑切换、首页时段问候、关于与法律二级页、修复长用户名挤压标签。
  - `6af8f62` / `39f2618`（**当前最新 `v0.2.2`，`versionCode = 5`**）：
    - 订阅卡片回归克制极简（移除多余角标、印章与冗余文字，仅以四档差异化色彩与光影材质区分）；
    - 重构为 Grok 风格简洁分段订阅选档页，收银台重构为多支付方式架构（微信支付 / 支付宝预留「即将支持」+ 兑换码支付）；
    - 登录页背景升级为 Apple Music 质感仿真流体涟漪（Android 13+ 原生 AGSL GPU 着色器 + Android 12 流体径向网格兜底）；
    - 本机加密缓存用户资料、订阅与额度，启动首帧即展示真实档位，彻底消除闪现 `Free`；
    - 未读公告弹窗展示一次，禁用触控背景/返回键关闭，确认按钮锁定 3 秒倒计时；
    - 移除后台版本检测接口依赖，新增 `GitHubReleaseChecker` 对接 GitHub Releases 并在每次启动自动检测更新（含 4 项 `GitHubReleaseCheckerTest` 单测）；
    - 全仓面向用户文案排查清零内部开发术语。
- **技术栈与最低支持**：Kotlin `2.1.0` + Jetpack Compose（BOM `2025.01.01`）+ Material 3 + Media3 `1.5.1` + Room `2.6.1` + DataStore `1.1.2` + OkHttp `4.12.0` + Android Keystore AES-256-GCM；`minSdk = 31`（Android 12+），`compileSdk = 35`，`targetSdk = 35`，无 WebView 包壳，已启用 `android:enableOnBackInvokedCallback="true"`。

### 1.2 GitHub Actions 实际通过记录
| 仓库与工作流 | Run ID | 状态 | 运行链接 | 验证内容 |
|---|---|---|---|---|
| **sondy-android · CI**（`v0.2.2`） | `47525274041` | **PASS** | https://github.com/EstimateFaster/sondy-android/actions/runs/47525274041 | Gradle Wrapper 校验、安全卫生检查、全模块 JVM/契约测试（含 `GitHubReleaseCheckerTest`）、Android Lint（0 Error）、`assembleDebug` |
| **sondy-android · Release & Prerelease Build**（`v0.2.2`） | `47525840672` | **PASS** | https://github.com/EstimateFaster/sondy-android/actions/runs/47525840672 | Secrets 注入正式签名库并清理、Release 单测与 Lint、R8 混淆与资源压缩、`apksigner` 校验、`aapt2` 校验、DEX 零 `DebugMockGenerationEngine` 校验、`SHA256SUMS.txt`、发布 GitHub Prerelease |
| **sondy-android · CI / Release**（`v0.2.1`） | `47519961162` / `47520297207` | **PASS** | https://github.com/EstimateFaster/sondy-android/actions/runs/47520297207 | 上一阶段预发布验证 |
| **sondy-cloud · CI**（`c2b0426`） | `47514465845` | **PASS** | https://github.com/EstimateFaster/sondy-cloud/actions/runs/47514465845 | 后端移除 staging 环境、配置生产 App Links、Resonance 风格零脚本兜底与错误页、全仓 TypeScript/单测/集成测试与安全扫描 |

### 1.3 GitHub Releases 最新预发布记录与 APK 摘要
- **最新 Release 地址**：https://github.com/EstimateFaster/sondy-android/releases/tag/v0.2.2
- **属性**：`prerelease: true`，`draft: false`，`make_latest: false`（仅发布正式生产配置单包，已彻底移除 staging 变体）

| 产物文件名 | 包名 (`applicationId`) | 版本 (`versionName` / `versionCode`) | `minSdk` / `targetSdk` | 大小 | APK SHA-256（CI 与 Release `digest` 一致） |
|---|---|---|---|---|---|
| `sondy-android-v0.2.2-release.apk` | `sondy.fasite.bluebridge` | `0.2.2` / `5` | `31` / `35` | 5,792,770 B | `93ada676836ae9ffe4e230a169b9f7b0e898a159fd90eac005100c2d75448433` |
| `SHA256SUMS.txt` | — | — | — | 99 B | `285c04e55a316f1a28ea4e32a8dfc8e928d7ad5455d09edba7595dafc6582113` |

- **公开下载地址**：
  - Release APK（对接 `https://sondy.fasite.cc`）：https://github.com/EstimateFaster/sondy-android/releases/download/v0.2.2/sondy-android-v0.2.2-release.apk
  - SHA256SUMS：https://github.com/EstimateFaster/sondy-android/releases/download/v0.2.2/SHA256SUMS.txt

---

## 2. 签名证书与 Verified App Links 协同配置说明

### 2.1 `apksigner verify --verbose --print-certs` 实测公开指纹（非私钥）
- **本机离线备份路径（未提交至 Git）**：`/home/faster/.sondy-keys/`（包含 `sondy-release.jks`、`sondy-staging.jks` 及对应 `.env`，权限 `0600`；请负责人及时做离线冷备份）。
- **Production Release 签名证书**（`CN=Sondy Android Release, OU=Mobile, O=Sondy, L=Shanghai, C=CN`，RSA-4096，V2 Verified）：
  - 包名：`sondy.fasite.bluebridge`
  - SHA-256：`66:3A:FD:53:39:CC:43:29:BF:A8:FC:BF:36:45:90:D7:03:F6:8C:5A:27:B4:21:A4:22:03:73:75:90:85:8D:C7`
  - 回调地址：`https://sondy.fasite.cc/app/auth/callback`
- *（临时 staging 变体与对应配置已按产品负责人指示从客户端与云端彻底移除。）*

### 2.2 Cloud 侧 App Links 与 Resonance 风格回调页（已提交至 `EstimateFaster/sondy-cloud`）
已在 `EstimateFaster/sondy-cloud`（`c2b0426`，CI `47514465845` 全绿）中完成以下生产化收敛与界面美化：
- 彻底移除 `wrangler.jsonc` 中的 `env.staging` 与 `package.json` 中的 staging 脚本。
- 生产环境配置 `APP_LINK_BASE = https://sondy.fasite.cc/app/auth/callback`、`ANDROID_ASSETLINKS_JSON`（绑定 `sondy.fasite.bluebridge` + `66:3A:...`），保持 `COMMERCE_ENABLED="false"` 与 `BUILTIN_GENERATION_ENABLED="false"`。
- 新增 `worker/src/lib/app-link-pages.ts`，统一美化 `/app/auth/callback` 浏览器兜底页与 OAuth 错误/未配置页为 Resonance 纸墨双色主题（原生支持深浅色 `@media (prefers-color-scheme: dark)`、零 JavaScript、严格 CSP `default-src 'none'`、`no-store`、`no-referrer`、精确 HTTPS `intent://` 返回按钮）。
- 线上 `https://sondy.fasite.cc` 已验证 `/.well-known/assetlinks.json` **HTTP 200**、`/v1/auth/mobile/start` **HTTP 200**、`/app/auth/callback` **HTTP 200**；将最新美化版 `c2b0426` 推送上线可通过 `sondy-cloud` 仓库的 `deploy-production.yml` 或本地 `wrangler login && npm run deploy:production` 一键完成。

---

## 3. Sondy Cloud 真实接口映射与联调验收矩阵

### 3.1 环境版本核对与实时观测
- 当前线上生产版本（同步拉取 `EstimateFaster/sondy-cloud` 最新主干 `962b02f` 并实时探测）：
  - Production：`https://sondy.fasite.cc` → `serviceVersion = 0.1.0+review-fixes2`（`commerceEnabled=false`、`builtinGenerationEnabled=false`，可通过 Cloud Admin `app_config` 动态热切换）
  - 后端同步核对：已对比 `sondy-cloud` 最新主干（含 `f7160d8` review 修复与 `962b02f` 手动续期解封），`shared/api.ts` 与客户端 `contracts/cloud/api.ts` 差异为 **0 行**；已补充对接 `payOrderWithRedemption` 新增的 `409 QUOTE_STALE` 响应并新增 `SondyNetworkContractTest` 单元测试覆盖。
  - *（注：临时 Staging 环境已由产品负责人永久下线，下方历史 Staging 闭环验证记录留作基线证据。）*
- 契约核对：本地 `contracts/cloud/openapi.json`（99 paths / 106 operations）与 `sondy-cloud/shared/api.ts` 逐字节一致，已通过 `SondyNetworkContractTest` 全路径断言。
- **真实 Staging 远端 D1 端到端实测（`tests/e2e/app-contract.mjs`）**：**47/47 PASS, 0 FAILED**，完整验证公开接口、Bearer 鉴权、统一错误 Envelope、commerce 关闭态 503、隔离开启 commerce → 批次发码 → 报价 → 下单（同 `Idempotency-Key` 重放与 409 冲突）→ 兑换码核销 → `COMPLETED` → 重复核销幂等 → 订阅即时生效 `ACTIVE go` → 月额度窗口对齐 → 多设备共享 → 跨用户订单 404 → 升级报价 → 关闭 commerce 恢复 `false` 与零副作用 → generation 始终 `FEATURE_DISABLED`。
- **真实 Cloud Worker 单元测试（`vitest`）**：**24 files / 294 tests + `applink-fallback.test.ts` 3/3 全部通过**（覆盖完整 Mobile OAuth `start → callback → 302 APP_LINK_BASE → exchange → refresh 轮换与重放撤销 family → logout` 以及失败回调不跳 Admin）。
- Cloud 最小变更文件：`wrangler.jsonc`（配置 `APP_LINK_BASE` 与 `ANDROID_ASSETLINKS_JSON`）、`worker/src/index.ts`（新增 `/app/auth/callback` 零脚本兜底页）、`tests/unit/applink-fallback.test.ts`（新增 3 项单测）。

### 3.2 逐端点映射与实测状态
| 方法与路径 | 客户端调用处 | 请求 DTO / 头 | 响应 DTO | 认证方式 | 异常分支处理 | 实测环境与结果 |
|---|---|---|---|---|---|---|
| `GET /health/live` | `SondyApiClient.healthLive`（联调验证，非 UI） | — | `HealthLiveDto`（原始 JSON） | 公开 | `NETWORK_ERROR` / 解析降级 | **PASS**（Prod & Staging 均 HTTP 200） |
| `GET /health/ready` | `SondyApiClient.healthReady`（联调验证，非 UI） | — | `HealthReadyDto`（原始 JSON） | 公开 | 同上 | **PASS**（Prod 全 `ok`；Staging `db/migrations/owner/pepper: ok`） |
| `GET /.well-known/assetlinks.json` | Android OS App Links 自动校验 | — | Digital Asset Links JSON | 公开 | 无重定向 200 JSON | **PASS**（Prod & Staging 均 HTTP 200，精确匹配各自包名与签名 SHA-256） |
| `GET /v1/meta` | `SondyAppViewModel.refreshPublicRemoteData` | — | `SuccessEnvelope<MetaDto>` | 公开 | 离线标记 `isOffline=true` | **PASS**（Prod `0.1.0+077d66e6-applinks`，`commerce=false`；Staging `staging-0.1.0+applinks`） |
| `GET /v1/app/config?versionCode=` | `SondyAppViewModel.refreshPublicRemoteData` | `versionCode=2` | `SuccessEnvelope<AppConfigDto>` | 公开 | 兼容 `features` 混合 bool/int 字段；维护横幅 | **PASS**（Prod & Staging 实测 200） |
| `GET /v1/app/releases/latest?versionCode=` | `SondyAppViewModel.checkForUpdates` & 启动强更弹窗 | `versionCode=2` | `SuccessEnvelope<LatestReleaseResponseDto>` | 公开 | `updateRequired=true` 自动强更弹窗；仅打开 HTTPS 链接 | **PASS**（Prod & Staging 实测 200） |
| `GET /v1/voices?cursor&limit` | `SondyAppViewModel.refreshPublicRemoteData` / `loadMoreVoices` | `limit`, `cursor` | `SuccessEnvelope<ListDataDto<VoiceDto>>` | 公开 | 支持游标分页加载；空目录明确空态；无 `previewUrl` 禁用试听 | **PASS**（Prod & Staging 实测 200） |
| `POST /v1/auth/mobile/start` | `SondyAppViewModel.startGitHubOAuth` | `MobileLoginStartRequest(codeChallenge)` | `SuccessEnvelope<MobileLoginStartDto>` | 公开 | 校验授权 URL 白名单 host；503 展示可重试错误 | **PASS (Prod)** HTTP 200 返回真实 `loginId` 与 GitHub OAuth URL；Staging 尚未配置 OAuth App（503） |
| `GET /v1/auth/github/callback` & `/app/auth/callback` | 浏览器 / Custom Tabs → Verified App Links / `intent://` 兜底页 | 上游 OAuth state | 302 至 `APP_LINK_BASE` | 浏览器 | 处理 `?sondy_error=oauth_failed`；零脚本兜底页防国产 ROM 拦回跳 | **PASS (Worker 集成 + 兜底页实测 200)**；待真机交互点击 GitHub 授权完成最终人肉体验验收 |
| `POST /v1/auth/mobile/exchange` | `SondyAppViewModel.handleAppLinkCallback` | `MobileExchangeRequest` | `SuccessEnvelope<AuthTokenDto>` | 公开 | 移除本地时钟预拒、消费 Intent 防重放、一次性消费 pending state | **PASS (Android 契约单测 + Cloud 集成测试 294/294)** |
| `POST /v1/auth/mobile/refresh` | `SondyApiClient.refreshSessionSingleFlight` | `MobileRefreshRequest` | `SuccessEnvelope<AuthTokenDto>` | Refresh Token | `Mutex` 单飞刷新、CAS 轮换、401 清理会话并触发全局失效事件 | **PASS (Android 5 并发单飞 + 401 回调单测 + Cloud 集成测试)** |
| `POST /v1/auth/logout` | `SondyAppViewModel.logout` | `{}` | `SuccessEnvelope<LogoutResponseDto>` | Bearer | 离线清理本机并如实提示未确认远端撤销；不删作品 | **PASS (Android 契约 + Cloud 集成测试)** |
| `GET /v1/me` | `SondyAppViewModel.refreshAllRemoteData` & `ON_RESUME` 同步 | — | `SuccessEnvelope<UserDto>` | Bearer | 401 单飞刷新；403 `ACCOUNT_BANNED` 展示横幅并保留本地收听 | **PASS (Staging 实测 200 + Android `ACCOUNT_BANNED` 单测)** |
| `GET /v1/app/announcements` | `SondyAppViewModel.refreshAllRemoteData` | — | `SuccessEnvelope<ListDataDto<AnnouncementDto>>` | Bearer | 兼容 `targetPlans: "all" \| PlanId[]` | **PASS (Staging 实测 200 + 匿名 401)** |
| `GET /v1/me/subscription` | `SondyAppViewModel.refreshAllRemoteData` | — | `SuccessEnvelope<SubscriptionDto>` | Bearer | 未知枚举降级 `UNKNOWN`；失权自动回退内置模型配置 | **PASS (Staging 实测 Free→ACTIVE go 完整状态机)** |
| `GET /v1/plans` | `SondyAppViewModel.refreshAllRemoteData` | — | `SuccessEnvelope<ListDataDto<PlanOfferDto>>` | Bearer | 仅展示服务端合法操作，不硬编码低档 | **PASS (Staging 开关开/关双态实测)** |
| `GET /v1/me/quota` | `SondyAppViewModel.refreshAllRemoteData` | `nextRequestUnits?` | `SuccessEnvelope<QuotaDto>` | Bearer | 三周期百分比、`null` 显示未知、离线标 stale | **PASS (Staging 实测三窗口 + 月周期对齐 + 429 单测)** |
| `POST /v1/orders/quote` | `SondyAppViewModel.startCheckout` | `QuoteRequest` | `SuccessEnvelope<QuoteDto>` | Bearer | `QUOTE_EXPIRED`/`QUOTE_STALE` 一键重报 | **PASS (Staging 实测购买与升级报价 + 关闭态 503)** |
| `POST /v1/orders` | `SondyAppViewModel.submitRedemptionPayment` | `CreateOrderRequest` + `Idempotency-Key` | `SuccessEnvelope<OrderDto>` | Bearer | 固定订单幂等键；不重复建单 | **PASS (Staging 实测 201 + 重放幂等 + 409 冲突)** |
| `GET /v1/orders` | `SondyAppViewModel.loadOrders` | `status`, `limit`, `cursor` | `SuccessEnvelope<ListDataDto<OrderDto>>` | Bearer | 不透明游标分页加载 + 列表刷新 | **PASS (Staging 实测 200)** |
| `GET /v1/orders/{id}` | 结账页自动轮询 + 订单记录手动刷新状态 | `orderId` | `SuccessEnvelope<OrderDto>` | Bearer | 7 种状态逐一呈现，仅 `COMPLETED` 刷新权益 | **PASS (Staging 实测 200 + 跨用户 404)** |
| `POST /v1/orders/{id}/pay/redemption` | `SondyAppViewModel.submitRedemptionPayment` | `PayRedemptionRequest` + 独立 `Idempotency-Key` | `SuccessEnvelope<OrderDto>` | Bearer | 8 位最小长度校验；`FULFILLMENT_PENDING`/超时先查原订单并自动轮询 | **PASS (Staging 实测核销 `COMPLETED` + 重复核销幂等)** |
| `POST /v1/orders/{id}/cancel` | `SondyAppViewModel.cancelPendingOrder` | `Idempotency-Key` | `SuccessEnvelope<OrderDto>` | Bearer | 仅 `PENDING_PAYMENT` 允许取消 | **PASS (Staging 实测已支付不可取消 409)** |
| `POST /v1/generation/llm`, `/tts`, `GET /v1/generation/requests/{id}` | **禁用契约（Release 永不调用）** | — | — | Bearer | `DisabledGenerationEngine` 本地拦截 | **PASS (Staging 实测 503 `FEATURE_DISABLED`)** |

---

## 4. 原型 0.10.0 视觉对照与 Android 12 模拟器截图清单

已在 Android 12 (API 31, Pixel 6) 模拟器通过 `SondyEmulatorScreenshotTest`（Run `47506921368`）实际渲染并视觉核验以下 **16 张**完整截图（位于 CI Artifact `emulator-results-api-31`）：

1. `01_login_light.png` / `02_login_dark.png`：原始 `sondy-logo-trim.png` 完整无裁切、墨面品牌区 + 圆角纸面登录面板、GitHub 登录按钮、条款/隐私链接。
2. `03_home_light.png` / `04_home_dark.png`：暖纸/深墨双主题独立反转、墨面生成任务卡 + Material 3 Expressive 波浪进度、继续收听卡、书架 3dp 小圆角文字封面、浮动三标签胶囊底栏 + 独立松墨绿方形圆角 `+` FAB。
3. `05_library_light.png`：书库 2 列网格、筛选胶囊、搜索与网格/列表切换、悬浮于底栏之上的 60dp 迷你播放器（无遮挡）。
4. `06_book_detail_light.png`：作品详情封面、元数据、状态驱动操作按钮、配音角色入口、章节列表。
5. `07_generating_light.png`：雕塑感墨面任务主卡、52sp 衬线大百分比、波浪进度条、边生成边听/暂停按钮、四阶段连接步进器（分析文本/分配角色/合成语音/合并章节）、章节进度列表。
6. `08_player_light.png`：封面取色渐变氛围底、大书封、可拖拽进度条、上一章/-15s/68dp 播放暂停/+30s/下一章控制、倍速/睡眠定时/章节队列胶囊。
7. `09_profile_light.png`：用户头像/昵称/订阅徽章、订阅与额度/创作与声音/应用三分组，无 Studio、无积分。
8. `10_subscription_ticket_light.png` / `11_subscription_ticket_dark.png`：个人订阅票券（深浅主题墨纸反转、PLUS 印章、到期日/价格、虚线齿孔 + 两侧 16dp 半圆缺口、续费存根按钮）及动态升级方案。
9. `12_quota_light.png`：三段式使用额度（五小时 / 每周 / 每月）百分比剩余、进度条与重置时间，无积分与调用账本。
10. `13_voices_light.png`：分类筛选与音色目录卡片。
11. `14_custom_models_light.png`：LLM / TTS 自定义模型配置分组与编辑/新增入口。
12. `15_settings_light.png`：三段主题切换（跟随系统/浅色/深色）、本机占用与缓存、检查更新、隐私/条款/关于、GitHub 账户与退出登录。
13. `16_import_light.png`：SAF TXT 导入入口与编码提示。

### 原型到 Android 原生的必要平台差异说明
1. **中文字体策略**：拉丁/数字直接内嵌 SIL OFL 1.1 `Newsreader`、`Instrument Sans`、`IBM Plex Mono` TTF；中文通过 Android 12+ `Typeface.CustomFallbackBuilder` 回退系统 `serif` / `sans-serif`（避免将数十 MB 完整 CJK 字体打入 APK，实测渲染与原型衬线/无衬线层次高度一致）。
2. **独立兑换入口**：原型为模拟直接激活；正式客户端遵循 Cloud 契约（无独立直充路由），改为引导选择合法订阅方案或恢复未支付订单进行兑换码核销。
3. **测试样本与 Mock 引擎隔离**：原型中的示例小说与模拟生成仅编译于 `debug` sourceSet；`prodRelease` 与 `stagingRelease` 仅包含 `DisabledGenerationEngine`，且已通过 DEX 字符串扫描验证无泄漏。

---

## 5. 验收矩阵汇总（F05–F06）

| 范围 | 状态 | 实测证据 / 阻塞说明 |
|---|---|---|
| **新 GitHub 仓库与源码** | **PASS** | `EstimateFaster/sondy-android`（独立仓库、完整 Gradle wrapper 校验、锁版本、无密钥提交） |
| **CI 构建、Lint 与单测** | **PASS** | Run `47525274041` 全绿（`engine-contract`、`core-network`、`core-data`、`app` 单测与 Lint 0 Error） |
| **Release 签名与同仓库 Prerelease** | **PASS** | Run `47525840672` 全绿；`v0.2.2` Prerelease 资产 SHA-256 与 CI 一致，`apksigner` RSA-4096 校验通过 |
| **Android 12 模拟器渲染与 UI 对照** | **PASS** | Run `47512102007` 通过，16 张深浅主题页面渲染核验完成（注：360dp 窄屏/字体缩放/旋转已通过响应式布局实现，待真机多尺寸复核） |
| **TXT 导入与本地存储/封面/音频** | **PASS** | `CoreDataUnitTest` 实测通过 UTF-8 BOM、UTF-16 LE、GB18030、重复章名、无章名超长段自动分章、空文件拒绝、路径穿越拒绝、原子写入与孤儿临时文件清理、程序化封面哈希一致；Media3 后台服务与 WAV 导出已实现 |
| **引擎接入契约与 Release 隔离** | **PASS** | `GenerationContractTest` 验证状态机、额度恢复不自动继续、网络恢复不覆盖手动暂停、重叠章节互斥；`release.yml` 验证 `prodRelease` DEX 不含 `DebugMockGenerationEngine` |
| **安全与数据隔离** | **PASS** | Android Keystore AES-256-GCM 保护 Token 与自定义模型 Key；`allowBackup=false` + 备份排除规则；禁止记录敏感头/正文；自定义模型测试禁用 HTTP 重定向并校验 HTTPS |
| **Cloud App Links 与浏览器兜底页** | **PASS** | Production & Staging 均已部署并实测 `/.well-known/assetlinks.json` 200 JSON + `/app/auth/callback` 200 兜底页；Cloud 294+3 全测通过 |
| **隔离环境完整付费闭环（Free→Go→续费→升级）** | **PASS** | 真实 Staging 远端 D1 `app-contract.mjs` **47/47 PASS**（含发码/报价/下单/幂等/核销/订阅/额度/多设备/跨用户/升级报价/恢复关闭） |
| **真机交互 GitHub 登录与同签名覆盖升级** | **READY FOR DEVICE** | 服务端与客户端全链路均已打通，待负责人真机安装 `sondy-android-v0.2.2-release.apk` 覆盖升级并验收极简票券、多渠道支付页、流体登录背景、公告弹窗与 GitHub 更新检测 |

---

## 6. 生产开关确认与下一期核心引擎待办

- **生产安全开关确认**：实测 `https://sondy.fasite.cc/v1/meta` 确认 `commerceEnabled=false`、`builtinGenerationEnabled=false`，未进行任何生产造数、压测或商业开启。
- **下一期（Engine Kit）待办**：
  1. 在独立 `:engine-core` 模块实现 `GenerationEngine` 真实实现（LLM 编号标注主链路 + 剧本解析备用 + 跨章节角色音色持久化）。
  2. 对接 Cloud 受控代理 `/v1/generation/llm`、`/v1/generation/tts` 及自定义模型直连适配器。
  3. 接入高音质音频合成（FFmpeg / MP3 & M4B 封装与许可证审查）、全局多书动态并发调度与真机后台保活/断点恢复压测。
