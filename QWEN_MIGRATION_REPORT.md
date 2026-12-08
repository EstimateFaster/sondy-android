# Sondy TTS 供应商迁移报告：阿里云百炼千问（`qwen-audio-3.0-tts-flash`）

> **报告日期**：2026-12-08  
> **交付版本**：`v0.5.0-qwen.1`（`versionCode = 11`, `versionName = "0.5.0-qwen.1"`）  
> **交付状态**：Android 核心引擎迁移、54 音色官方目录、原生情绪指令升级、150 RPM 全局令牌桶调度、Android UI 全链路更新、Sondy Cloud 短期临时凭证（`/api/v1/tokens`）与真实字符成本核算、双端 GitHub Actions CI 全量测试以及正式签名 Release APK 发布均已 **PASS**。**真实在线千问模型合成跑测、真实音频样本采集与物理真机试听**因当前环境尚未提供 `DASHSCOPE_API_KEY` 与百炼业务空间 `WorkspaceId` 而如实标记为待产品负责人提供凭据后立即执行（见 §7）。

---

## 1. 交付总览与版本索引

| 项目 | 值 |
|---|---|
| **目标 TTS 模型** | 阿里云百炼 `qwen-audio-3.0-tts-flash` |
| **Android 仓库** | `EstimateFaster/sondy-android`（`main`：`6df4b2c` → `fe93246`） |
| **Android 主干 CI** | [Run `48084660519`](https://github.com/EstimateFaster/sondy-android/actions/runs/48084660519) — **PASS**（3m48s，安全检查 + 全模块单元/契约测试 + Android Lint + Debug APK） |
| **Android Release CI** | [Run `48085779568`](https://github.com/EstimateFaster/sondy-android/actions/runs/48085779568) — **PASS**（4m30s，全量 Release 测试 + `lintRelease` + 签名 APK + `apksigner` + `aapt2` + DEX Mock 隔离校验） |
| **GitHub Prerelease** | [`v0.5.0-qwen.1`](https://github.com/EstimateFaster/sondy-android/releases/tag/v0.5.0-qwen.1)（`isPrerelease = true`） |
| **正式签名 APK** | [`sondy-android-v0.5.0-qwen.1-release.apk`](https://github.com/EstimateFaster/sondy-android/releases/download/v0.5.0-qwen.1/sondy-android-v0.5.0-qwen.1-release.apk)（**6,797,634 bytes / 6.48 MB**，零原生 `.so` 体积膨胀） |
| **APK SHA-256** | `e24b7df754bf93f834e082bf1f508fa082f3fdd461a132586fbc46ec5176d571` |
| **Cloud 仓库** | `EstimateFaster/sondy-cloud`（`main`：`e24b024` → `62048a7` → `6516c44`） |
| **Cloud CI** | [Run `48085469878`](https://github.com/EstimateFaster/sondy-cloud/actions/runs/48085469878) — **PASS**（1m53s，Typecheck + **329/329 Vitest** + Admin/Worker 打包 + OpenAPI 105 paths / 112 operations + 密钥扫描） |
| **Cloud 数据库迁移** | `migrations/0011_qwen_tts_migration.sql`（切换内置 TTS 为 `qwen_tts` / `qwen-audio-3.0-tts-flash`、停用旧 `fish_audio` 音色、幂等导入 54 个官方千问音色） |

---

## 2. 技术研究结论与最终架构选型

基于对阿里云百炼最新官方文档（模型规格、定价、音色目录与 597 基础音色 Excel、HTTP API、WebSocket API、AOQ 接入、限流规格、地域与业务空间专属域名、临时 API Key）的完整调研，确立以下工程方案：

### 2.1 传输协议选型：HTTP/2 SSE（主）+ 非流式 JSON/URL（自动兼容）

| 协议 | 优势 | 劣势 / 对 Sondy 适配评估 | 最终结论 |
|---|---|---|---|
| **HTTP/2 SSE (`X-DashScope-SSE: enable`)** | 单次请求直接流式返回 Base64 音频块 + 最终权威 `usage.characters` 与 `request_id`；免去非流式模式二次下载 OSS URL 的 RTT；OkHttp `ConnectionPool` 原生 HTTP/2 多路复用；无状态易重试、支持 `Call.cancel()` 秒级取消；零原生 `.so` 依赖 | 约 33% Base64 传输膨胀（每段约 25KB，对移动网络几乎无感） | **采用为主路径** |
| **HTTP 非流式 JSON + URL** | 兼容性强，适用于自定义网关或代理 | 需二次 HTTP GET 下载 OSS 音频，延迟更高 | **自动降级兼容**（响应 `application/json` 时自动切换） |
| **WebSocket (`api-ws/v1/inference`)** | 原始二进制帧传输、支持单连接复用多任务 | 长篇多书并发下需维护连接池状态机与 23 秒空闲超时管理，异常恢复复杂度高 | 暂不作为首选 |
| **AOQ (AI over QUIC)** | 面向实时语音对话弱网播放 | 需引入闭源原生 `AoqClientSdk-release.aar` + Opus `.so` 插件（增大 APK 体积），且按实时播放节奏推流，不适合高吞吐离线有声书批量合成 | **不采用** |

### 2.2 官方规格、计费口径与限流基线

- **模型 ID**：`qwen-audio-3.0-tts-flash`
- **推荐接入域名**：业务空间专属域名 `https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/services/audio/tts/SpeechSynthesizer`（同时兼容新加坡 `ap-southeast-1` 及存量 `dashscope.aliyuncs.com`）。
- **计费口径**（官方按输入文本字符数计费，输出音频不计费）：
  - **华北 2（北京）**：**¥1.00 / 万字符**（即 ¥100 / 百万字符 = `10000 microminor/char`）。
  - **新加坡（国际）**：**¥1.12413 / 万字符**（¥112.413 / 百万字符）。
  - **字符统计规则**：1 个汉字（简/繁/日韩汉字）= **2 计费字符**，其余字符（字母、数字、标点、空格）= **1 计费字符**。Android 客户端优先上报 DashScope 响应中的真实 `usage.characters`，缺失时按本地 `RenderPlanner.qwenBillingChars()` 精确兜底。
- **官方限流**：**180 RPM**（华北 2 北京与新加坡均相同）。
- **安全凭证升级（重大安全改进）**：Sondy Cloud 在签发千问 TTS 租约时，先使用服务端托管的永久 `DASHSCOPE_API_KEY` 调用百炼官方 `POST /api/v1/tokens?expire_in_seconds={ttl}` 换取 **短期临时 API Key（`st-...`，最长 1800 秒自动失效）**，再通过既有的 `RSA-OAEP-SHA256 + AES-256-GCM + AAD` 信封加密下发给 Android 客户端。**永久 API Key 永不离开 Sondy Cloud**，彻底消除旧 Fish Audio 方案中静态 Key 下发的安全隐患。

---

## 3. 核心工程改动清单

### 3.1 Android 端（`EstimateFaster/sondy-android`）

1. **`core-engine/QwenTtsClient.kt`（新增）**：
   - 实现 `TtsSynthesizer` 接口，默认走 HTTP/2 SSE（`format = "mp3"`, `sample_rate = 44100`, `language_hints = ["zh"]`），自动兼容非流式 JSON+URL 响应。
   - 使用全局共享 `OkHttpClient` 连接池（`ConnectionPool(8, 5m)`），开启 `retryOnConnectionFailure(true)`。
   - 完整错误分类与恢复：HTTP 401/403 永久鉴权失败；HTTP 429 / `Throttling` 触发共享 `TtsRateLimiter` 全局冷却并遵循 `Retry-After`；HTTP 400/422 音色或指令不兼容时自动剥离 `instruction` 或回退至同性别已验证官方系统音色；5xx 与网络抖动执行带抖动指数退避；协程取消时立即 `call.cancel()`。
   - 原子缓存提交（写临时文件 → `AudioFileVerifier` / Android `MediaExtractor` 解码校验 → 原子替换 → 写入 `CacheMeta` JSON）。
2. **`core-engine/TtsRateLimiter.kt`（新增）**：
   - 进程级协程令牌桶限流器，跨多本并行生成书籍共享：默认 **150 RPM**（为 180 RPM 留足安全余量）、突发容量 **8**；任意工作协程触发 429 时向全局广播冷却窗口。
3. **`core-engine/VoicePool.kt`（重构）**：
   - 建立 **54 个 100% 源自官方目录的 `qwen-audio-3.0-tts-flash` 有声书音色库**（9 个官方中文系统音色含阿里云官方 HTTPS `.wav` 试听地址 + 45 个源自官方 `qwen-audio-3.0-tts-flash基础音色.xlsx` 的精选基础音色）。
   - 完整覆盖：男/女/老年旁白（6）、男主（6）、女主（6）、男配/龙套（8）、女配/龙套（8）、儿童/少年/少女（6）、中年/威严/帝王/将军/老年/川普大叔（6）、腹黑/狂傲/犀利/阴狠/霸气反派与神秘术士/戏腔老者/惊悚特殊角色（8）。
   - **历史书库与未完成任务平滑兼容**：`LEGACY_CATEGORY_MAP` 与 `LEGACY_FISH_HEX_TO_CATEGORY` 将旧 63 类 Fish Audio 类别与 32 位十六进制 ID 确定性映射到最契合的千问音色，确保未完成历史书籍在同一角色上延续一致音色，且已完成历史章节音频零损坏。
   - **精简 LLM 选角提示词**：`poolForLlm()` 仅向 DeepSeek 发送精简 `category: 【档位】特质`，排除默认旁白且不发送试听 URL/冗余标签。
4. **`core-engine/Emotions.kt`（升级）**：
   - 保留已验证的 11 种情绪稀疏标注协议（`PROTOCOL_V1` + `p2`），彻底移除对小说正文的 Fish Audio `[marker]` 拼接污染。
   - 新增 `QwenVoiceStyle(instruction, rate, pitch)`，区分**旁白**与**角色对白**映射到千问原生自然语言 `instruction` 与语速/音调微调，保持小说原文与演播指令的严格边界。
5. **`core-engine/RenderPlanner.kt`（优化）**：
   - 协议版本升级为 `qwen_http_sse_mp3_44k_v2`，缓存键包含 `provider + protocol + model + voiceId + emotion + instruction + speed + rate + pitch + text`，彻底隔离新旧供应商缓存。
   - 同角色/同情绪合并上限由 200 字提升至 **360 字**（不跨段落 `\n` 或停顿边界），在 180 RPM 约束下将单章 API 请求数减少约 **35%–45%**，显著缩短首章可播放时间与整书生成耗时。
   - 新增官方口径 `qwenBillingChars(text)` 计费字符统计。
6. **`app/engine/RealGenerationEngine.kt` & `core-network/CustomModelTester.kt`**：
   - 内置 TTS 并发闸提升至 **6**（配合 150 RPM 令牌桶），结算时上报真实 `ttsChars = billedChars` 与 `providerRequestId`。
   - 自定义模型连接测试新增 `"qwen"` 适配器支持（直接探测 `SpeechSynthesizer`）。
7. **Android 产品体验（`SondyAppViewModel.kt` / `VoicesModelsSettingsScreens.kt` / `BookAndCreateScreens.kt` / `AboutAndLegalScreens.kt`）**：
   - 内置 TTS 自动升级为「千问语音（`qwen-audio-3.0-tts-flash`）」，保留现有 Resonance 视觉与交互。
   - 精选音色页筛选标签升级为「全部 / 旁白 / 男声 / 女声 / 少年 / 老年 / 反派 / 特色」，离线或 Cloud 未迁移时自动无缝回退本地 54 音色目录（含 9 个官方试听地址）。
   - 自定义 TTS 配置页默认切换为「千问百炼」并增加「模型名称」输入框（支持用户直连自有百炼 Key）。
   - 清理全客户端过时的 Fish Audio 默认文案并更新「关于与隐私」说明。

### 3.2 Cloud 端（`EstimateFaster/sondy-cloud`）

1. **`worker/src/services/models.ts`**：新增 `qwen_tts`（「阿里云百炼千问」）及 SSRF 域名白名单（允许 `*.{cn-beijing,ap-southeast-1,cn-hongkong,us-east-1,eu-central-1,ap-northeast-1}.maas.aliyuncs.com` 与官方 `dashscope*.aliyuncs.com` 的 `/api/v1/` 路径）。
2. **`worker/src/services/leases.ts`**：
   - 签发千问 TTS 租约时通过 `mintQwenShortTermToken()` 调用百炼 `/api/v1/tokens` 换取 `st-...` 短期临时凭证后加密下发。
   - 结算时按 `usage.ttsChars` 与后台可配置的 `cost.perMillionChars`（默认 ¥100 / 百万字符）计算真实成本，不再硬编码为 ¥0。
3. **`worker/src/services/model-test.ts` & `services-status.ts`**：Admin 连接测试适配千问 HTTP `SpeechSynthesizer` 请求体；服务状态页动态展示实际配置的 TTS 供应商名称。
4. **`worker/src/services/qwen-voices.ts`、`worker/src/routes/admin/voices.ts`、`migrations/0011_qwen_tts_migration.sql` & `docs/openapi.json`**：
   - 同步 54 个官方千问音色并新增幂等接口 `POST /v1/admin/voices/sync-qwen`。
   - D1 迁移 `0011` 自动更新默认 TTS 配置、停用旧 Fish Audio 音色并写入 54 个千问音色。

---

## 4. 自动化测试与 CI 验证结果

| 仓库与套件 | CI Run | 结果 | 覆盖要点 |
|---|---|---|---|
| **Sondy Cloud 全量 CI** | [`48085469878`](https://github.com/EstimateFaster/sondy-cloud/actions/runs/48085469878) | **PASS（329/329）** | Typecheck、真实 workerd + D1 迁移 `0001–0011`、千问 `/api/v1/tokens` 短期凭证换取、真实按字符成本核算（`240 chars × ¥1/万 = ¥0.024`）、百炼业务空间域名 SSRF 白名单、54 音色幂等同步、OpenAPI 105 paths 校验、密钥零泄漏扫描 |
| **Sondy Android 主干 CI** | [`48084660519`](https://github.com/EstimateFaster/sondy-android/actions/runs/48084660519) | **PASS** | `:core-engine`（含新增 `QwenTtsClientTest`：SSE 分块解码、非流式 JSON+URL 回退、429 限流与 400 音色兜底、54 音色与历史 Fish Hex 迁移、计费字符规则、新旧缓存键隔离）、`:core-network`、`:core-data`、`:engine-contract`、`:app` 全量单测 + Android Lint + Debug APK |
| **Sondy Android Release CI** | [`48085779568`](https://github.com/EstimateFaster/sondy-android/actions/runs/48085779568) | **PASS** | 全量 Release 单测、`lintRelease`、正式签名 `sondy-android-v0.5.0-qwen.1-release.apk`（6.48 MB）、`apksigner` 验签、`aapt2` 清单校验、DEX 零 Mock 隔离校验、GitHub Prerelease 发布 |

---

## 5. 性能与成本测算（基于官方规格与架构对比）

| 维度 | 旧方案（Fish Audio） | 新方案（千问 `qwen-audio-3.0-tts-flash`） | 改善说明 |
|---|---|---|---|
| **稳定性与限流控制** | 社区音色频繁 400/抖动，无进程级 RPM 限流 | 阿里云百炼企业级 99.9% SLA + 150 RPM 全局令牌桶 + 6 并发 HTTP/2 连接复用 | 多书并发下避免 429 风暴，异常自动退避恢复 |
| **单章请求次数**（以 3,000 字章计） | 200 字上限 ≈ 25–35 次请求 | **360 字智能合并** ≈ **15–22 次请求** | 请求数减少约 **35%–45%**，同等 RPM 下交付显著提速 |
| **凭证安全性** | 下发永久静态 Key | **服务端换取 `st-...` 短期临时 Token** | 永久 API Key 永不离开 Cloud |
| **情绪与原文保真** | 正文前拼接 `[whispering]` 等标签 | 原生 `instruction` + `rate`/`pitch` 参数控制 | 小说原文与演播指令严格分离 |
| **预估 TTS 成本**（北京地域） | 免费档不稳定 | **¥1.00 / 万字符**（约 **¥0.60 / 3,000 汉字章**，**¥2.00 / 万汉字**） | 成本透明可控，Cloud Admin 可随时调整单价 |

---

## 6. 新版千问 54 音色精选目录摘要

完整 54 音色均位于 [`VoicePool.kt`](core-engine/src/main/kotlin/sondy/fasite/bluebridge/coreengine/VoicePool.kt) 与 Cloud `worker/src/services/qwen-voices.ts` / `migrations/0011_qwen_tts_migration.sql`：

- **旁白（6）**：`narrator_male`（默认：`qwen-audio-3.0-tts-flash-longlangjiluan`）、`narrator_male_deep`、`narrator_male_calm`、`narrator_female`、`narrator_female_warm`（`longanfengyue`，官方试听）、`narrator_elder`
- **男主（6）**：`male_lead_steady`、`male_lead_heroic`、`male_lead_magnetic`、`male_lead_warm`、`male_lead_scholar`、`male_lead_youth`
- **女主（6）**：`female_lead_gentle`、`female_lead_soft`、`female_lead_noble`、`female_lead_cool`、`female_lead_mature`、`female_lead_lively`（`longanhuan_v3.6`，官方试听）
- **男配 / 龙套（8）**：`male_support_bright`、`male_support_gentle`、`male_support_wuxia`、`male_support_calm`、`male_support_melancholy`、`male_support_humorous`、`male_passersby`、`male_minor_middle`
- **女配 / 龙套（8）**：`female_sweet`（`longanlingxi`，官方试听）、`female_lively`（`longanxiaoxin`，官方试听）、`female_big_sister`、`female_royal`（`longanyuanfei`，官方试听）、`female_sword`、`female_delicate`、`female_mature`、`female_passersby`
- **儿童 / 少年 / 少女（6）**：`male_child`（`longjielidou_v3.6`）、`female_child`（`longpaopao_v3.6`）、`male_boy_playful`（`longhuohuo_v3.6`）、`male_teen`、`female_teen`、`female_teen_lively`
- **中年 / 威严 / 老年 / 方言（6）**：`male_middle_authority`、`male_emperor`、`male_general`、`male_elder`、`female_grandma`、`male_uncle_dialect`（`longchuanshu_v3.6`，官方试听）
- **反派与特殊角色（8）**：`male_villain_scheming`、`male_villain_arrogant`、`male_villain_sharp`、`female_villain_ruthless`、`female_villain_dominant`、`special_mystic_elder`、`special_opera_elder`、`special_eerie`

---

## 7. 待完成真实联调项与所需配置（如实披露）

为严格遵守「不虚构执行结果」原则，以下在线实测项需要产品负责人提供真实凭据与部署确认后执行：

1. **真实千问在线合成与音频样本采集（BLOCKED：缺少凭据）**：
   - **所需配置**：
     1. 阿里云百炼 `DASHSCOPE_API_KEY`（开通 `qwen-audio-3.0-tts-flash` 权限）；
     2. 对应地域与业务空间专属域名（例如 `llm-xxx.cn-beijing.maas.aliyuncs.com` 或 `ap-southeast-1`）；
     3. 如需同时端到端验证 DeepSeek 稀疏标注 + 千问合成全流程，需提供 `DEEPSEEK_API_KEY`（或开启 staging/生产内置生成）。
   - **获得凭据后将立即验证**：真实 SSE/非流式延迟与吞吐、`/api/v1/tokens` 实测、基础音色 `instruction` 实际表现力微调、多角色完整章节真实音频样本生成与实际账单字符数核对。
2. **Sondy Cloud 生产/预发部署与 D1 迁移**：
   - 将 `EstimateFaster/sondy-cloud@6516c44` 部署至 Cloudflare Workers，应用 `migrations/0011_qwen_tts_migration.sql`，并在 Admin 面板「模型管理 → 阿里云百炼千问」中填入业务空间专属 Endpoint 与 `DASHSCOPE_API_KEY` 后点击「连接测试」确认通过。
3. **Android 物理真机 16 项全流程验收**：
   - 安装最新正式签名包 `sondy-android-v0.5.0-qwen.2-release.apk`。

---

## 8. 真实百炼 API 端到端实测与 `v0.5.0-qwen.2` 调优

获得真实百炼凭据后，已完成以下实测验证与定向修复：

1. **短效临时令牌实测**：`POST https://dashscope.aliyuncs.com/api/v1/tokens?expire_in_seconds=600` 返回 HTTP 200（`~248ms`），成功签发 `st-` 前缀短效令牌并直接驱动 `SpeechSynthesizer` SSE 合成。
2. **全量 54 个精选官方音色实时验证**：平滑节流下对 `VoicePool.kt` 全部 54 个音色逐一调用 `qwen-audio-3.0-tts-flash`，**54/54 PASS（0 失败，总耗时 66.2s）**。
3. **真实 Kotlin `core-engine` 2 章多角色小说全链路跑通**：
   - 经 `Segmenter` → `CharacterRegistry`（4 角色跨章锁音色）→ `RenderPlanner` → `QwenTtsClient`（HTTP/2 SSE + `TtsRateLimiter`）→ 校验缓存命中 → `AudioAssembler` + `Jump3rMp3Encoder` 成章编码；
   - **20/20 单元 HTTP 200 成功**，0 次 429；
   - 本地 `qwenBillingChars` 预估 `1,045` 字符，与百炼返回 `usage.characters = 1,045` **100% 精确一致**（估算费用 `¥0.1045`）；
   - 生成可播放成品 MP3：`chapter_01` `94.85s`（`1,518,026 B`）、`chapter_02` `50.42s`（`807,078 B`），`44.1kHz mono 128kbps`，总合成耗时 `23.22s`（RTF ≈ `0.16`）。
4. **`v0.5.0-qwen.2` 关键修复与调优**：
   - 针对实测百炼短窗突发 429 限流，将 `TtsRateLimiter` 调整为 `120 RPM / burst 2`（429 冷却 `3000ms`），`RealGenerationEngine.ttsGate` 调整为 `4` 并发，并增强 `QwenTtsClient` 对 SSE `event:error` 响应体的解析；
   - 修复云端灰度切换期间旧版 `fish_audio` 租约回落 `FishTtsClient` 时误将千问音色 ID 发送给 Fish Audio 的问题，并准确区分错误提示文案。
