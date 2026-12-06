# Sondy 核心有声书生成引擎集成报告（E01–E06）

> **报告日期**：2026-12-06
> **交付状态**：E01–E06 代码实现、Cloud 控制面、纯 Kotlin 原生引擎、Android UI 集成、GitHub Actions 正式签名构建与预发布已完成；**真实供应商在线联调与真机试听验证因当前环境无供应商 API Key 及未部署生产 Cloud 而列为待验收阻塞项（详见 §7 与 §8）**。严格遵守不虚报未执行测试、不开启生产商业/生成开关、不本地编译构建。

---

## 1. 交付总览与版本索引

| 项目 | 值 |
|---|---|
| **Android 仓库** | `EstimateFaster/sondy-android`（`main`） |
| **Android 核心提交** | `955ad3f`（E01–E05 核心引擎与 UI 集成）、`dbe5570`（Kotlin 2.1 语法适配）、`6c59338`（Release/Debug 编译修复） |
| **Android 预发布 Tag** | `v0.4.0-engine.1`（`versionCode = 8`, `versionName = "0.4.0-engine.1"`, 包名 `sondy.fasite.bluebridge`, `minSdk = 31`, `targetSdk = 35`） |
| **Android CI（Push）** | [Run `47597704756`](https://github.com/EstimateFaster/sondy-android/actions/runs/47597704756) — **PASS**（4m04s，安全检查 + 全部单元测试 + Android Lint + Debug APK） |
| **Android Release CI** | [Run `47598418249`](https://github.com/EstimateFaster/sondy-android/actions/runs/47598418249) — **PASS**（4m18s，全量 Release 测试 + `lintRelease` + 签名 APK + `apksigner` + `aapt2` + DEX Mock 隔离校验） |
| **GitHub Prerelease** | [v0.4.0-engine.1](https://github.com/EstimateFaster/sondy-android/releases/tag/v0.4.0-engine.1)（`isPrerelease = true`, `make_latest = false`） |
| **正式签名 APK** | `sondy-android-v0.4.0-engine.1-release.apk`（**6,620,942 bytes / 6.31 MB**，零 Python 运行时，零 FFmpeg 原生 `.so` 体积膨胀） |
| **APK SHA-256** | `286d753e257a217589baaf129ed234339ab8fdabe9a6a9f1a9716ccbc6904ac4`（与 `SHA256SUMS.txt` 及 GitHub Asset Digest 逐字节一致） |
| **Cloud 仓库** | `EstimateFaster/sondy-cloud`（`main`） |
| **Cloud 核心提交** | `07240d8994f308b594631c5b6cbe1a3c2596ab04`（E04 混合加密凭据租约控制面 + Story Forge 63 音色同步） |
| **Cloud CI** | [Run `47594201383`](https://github.com/EstimateFaster/sondy-cloud/actions/runs/47594201383) — **PASS**（329/329 Vitest + `npm run build` + `verify:secrets`） |
| **生产环境状态** | `https://sondy.fasite.cc` 保持安全默认（`builtinGenerationEnabled = false`、`commerceEnabled = false`；未擅自执行生产 D1 迁移或开启开关） |

---

## 2. 架构总览与核心技术决策

### 2.1 Android 直连供应商 + Cloud 零内容控制面（Trusted-Client Mode）

```
[Sondy Android App]
   ├──(HTTPS + 仅元数据，绝不含文本/剧本/音频)──▶ [Sondy Cloud (sondy.fasite.cc)]
   │     1. 生成临时 RSA-2048 密钥对，POST /v1/generation/leases（带 Idempotency-Key）
   │     2. Cloud 原子检查三窗口额度 & 并发，使用 RSA-OAEP-SHA256 + AES-256-GCM + AAD 加密下发凭据
   │     3. Android 仅在 RAM (EphemeralSecret) 中解密使用，完成后立即覆写清零
   │     4. POST /v1/generation/leases/:leaseId/settle（上报 token / UTF-8 字节 / 状态，TTS 成本恒为 ¥0）
   │     5. 异常/取消/退出登录 → POST /v1/generation/leases/:leaseId/release 并清零内存凭据
   │
   ├──(直连 HTTPS，内置租约或本地 Keystore 自定义 Key)──▶ [DeepSeek API: deepseek-flash]
   │     • 唯一正式剧本路线：稀疏标注 PROTOCOL_V1 + p2 提示词
   │     • thinking={"type":"disabled"}, temperature=0, max_tokens=8192, stream=false
   │
   └──(直连 HTTPS，内置租约或本地 Keystore 自定义 Key)──▶ [Fish Audio API: s3-pro-free / s2.1-pro-free]
         • 完整继承 Story Forge 63 类音色池（MIT, f1d262b9）
         • 片段 mp3 64k 44.1k mono → Android MediaCodec 解码 → 停顿拼接 → MP3 128k (jump3r) / M4B AAC 96k (chpl 章节目录)
```

### 2.2 纯 Kotlin 原生引擎模块（`:core-engine`）

新增纯 JVM Kotlin 模块 `core-engine/`（零 Android Framework 依赖，可在 CI 快速执行确定性单测）：

| 组件 | 职责 |
|---|---|
| `CharMap.kt` | 严格复刻 Unicode Code Point ↔ UTF-16 映射（完整通过 Engine Lab `text_vectors.json` 24 组金标准向量，严格拒绝低代理切分） |
| `SourceIngest.kt` | 不可变原文摄入（UTF-16 BOM / UTF-8 / GB18030 / Big5 检测、CRLF→LF 规范化、章节标题/正文 span 切分、稳定 SHA-256 哈希） |
| `Segmenter.kt` | 引号台词独立成段、叙述句 ≤80 字合并、无引号台词按言说动词子切、6000 字 core + 300 字只读 context chunk 切分 |
| `VoicePool.kt` & `Emotions.kt` | 逐字继承 Story Forge `f1d262b9` 全部 63 类音色（默认旁白 `narrator_male` = `59cb5986671546eaa6ca8ae6f29f6d22`、主角音色去重、`fallbackCategory`、10 种情绪前缀） |
| `PromptTemplates.kt` | 原样承载 Engine Lab `p2` 系统提示词、标注提示词与协议修复提示词 |
| `ProtocolV1.kt` & `ScriptIr.kt` | 严格解析 `@V1/@NEW/@ALIAS/@NO/@END`，兼容整型与 `s0007` 编号、`n`/`narr` 旁白情绪、对白优先于 `@NO` 告警、截断/重复检测；`IrValidator` 校验 **100% 原文字符保真、零 gap、零 overlap** |
| `CharacterRegistry.kt` | 按书隔离的跨章角色注册表、临时 ID→稳定 ID 映射、首次锁定音色、主角去重、支持用户手动覆盖音色（仅使未完成章节渲染计划失效） |
| `DeepSeekClient.kt` & `ChapterCompiler.kt` | 直连 DeepSeek `deepseek-flash` 编译，自动执行最多 1 次协议修复（`repair.md`）与指数退避重试，按 chunk 持久化检查点 |
| `RenderPlanner.kt` & `FishTtsClient.kt` | 同音色/情绪/说话人/类型 ≤200 字合并，内容寻址缓存键（协议版本 + 音色 + 情绪 + 语速 + 全文 SHA-256），`s3-pro-free` 自动回退 `s2.1-pro-free`，严格校验 MP3 可解码性后再写入成功缓存 |
| `LeaseCryptoClient.kt` | 客户端 RSA-2048 密钥对生成、AAD 绑定 AES-256-GCM 解密与 `EphemeralSecret`（`CharArray` 自动清零，不落盘、不入日志） |
| `AudioAssembler.kt`、`Jump3rMp3Encoder.kt`、`M4bChapterMuxer.kt` | 单次解码 44.1kHz mono PCM16 + 精确停顿插入（对白→旁白 350ms、旁白→旁白 700ms、对白→对白 250ms、旁白→对白 200ms、章末 300ms）→ `de.sciss:jump3r:1.0.5`（LGPL-2.1，纯 Java LAME）输出 MP3 128k；Android 原生 `MediaCodec`/`MediaMuxer` 编码 AAC-LC 96k 后由纯 Kotlin `M4bChapterMuxer` 写入 Nero `chpl` 章节目录 + Apple `meta/ilst` + `+faststart` (`moov` 前置与 `stco`/`co64` 偏移修正) |

### 2.3 Android 调度、后台与 UI 集成（`:app` / `:core-network` / `:core-data`）

- **Room 数据库无损升级（`v2 → v3`）**：`MIGRATION_2_3` 新增 `character_registry`（跨章角色音色锁）与 `chapter_artifacts`（章级 IR / RenderPlan / 音频路径与哈希校验），完整保留用户已有书架、进度、自定义模型与本地缓存。
- **并发与状态机（`RealGenerationEngine.kt` + `GenerationForegroundService.kt`）**：
  - 进程级全局并发闸：**LLM 并发上限 2、TTS 并发上限 4**。
  - 支持**多书并行**，同书内角色注册串行提交以保障跨章角色一致性，同时第 `i+1` 章剧本编译与第 `i` 章 TTS 合成流水线重叠，缩短首章可听等待时间。
  - 前台服务（`FOREGROUND_SERVICE_DATA_SYNC`）支撑切后台/锁屏连续运行；进程异常重启自动将未完成任务恢复为 `PAUSED`，支持一键续跑与**仅重试失败章节**。
  - 自定义 API Key 仅读取 Android Keystore，直连供应商、绕过 Cloud、消耗零内置额度；用户登出或租约到期立即清理内存中的 `EphemeralSecret`。
  - **Release 与 Debug 均默认绑定真实 `RealGenerationEngine`**，Release DEX 已由 CI 校验确认零 `DebugMockGenerationEngine` 残留。
- **UI 集成（保持已验收 Resonance 风格）**：
  - 书籍详情页新增「开始生成」主入口及整书 **M4B（含章节目录）/ MP3 导出**操作表；
  - 生成任务页支持 `WAITING_NETWORK` 一键继续、失败章定位与单章重试、逐章完成后立即播放（Media3）；
  - 额度页满额文案清晰真实，无虚假重置承诺；
  - 「关于与隐私」补充直连供应商隐私说明以及 Story Forge（MIT）与 jump3r（LGPL-2.1）开源许可声明。

---

## 3. Cloud 接口变更与数据库迁移（E04）

提交：`EstimateFaster/sondy-cloud@07240d8`（OpenAPI 同步至 `contracts/cloud/openapi.json`，共 104 路径 / 111 操作）。

### 3.1 新增与保留接口

| 路由 | 权限 | 说明 |
|---|---|---|
| `POST /v1/generation/leases` | `requireApp()` | 必带 `Idempotency-Key`；严格 Zod 校验拒绝任何正文/标题/剧本字段；原子检查三窗口额度与并发；使用客户端公钥执行 `RSA-OAEP-SHA256 + AES-256-GCM`（AAD=`sondy-lease-v1\|userId\|sessionId\|leaseId\|providerKind\|expiresAt`）返回加密凭据；`Cache-Control: no-store` |
| `POST /v1/generation/leases/:leaseId/settle` | `requireApp()` | 幂等结算；服务端按官方模型参数计算加权单位与成本（**TTS 采购成本恒为 0**）；`success` 状态最小防篡改下限 ≥1 unit；返回最新 `quota` 快照 |
| `POST /v1/generation/leases/:leaseId/release` | `requireApp()` | 客户端取消、网络超时或登出时显式释放并发占位与未结算预留 |
| `GET /v1/generation/leases/:leaseId` | `requireApp()` | 查询当前用户租约状态；跨账户查询严格返回 `404` |
| `POST /v1/admin/voices/sync-story-forge` | `requireAdmin()` | 幂等同步 Story Forge 63 类音色至云端目录（`INSERT OR IGNORE`） |
| `GET /v1/voices` | `requireApp()` | 默认分页上限由 `50` 调整为 `100`（最大 `200`），确保 63 类音色单页完整返回 |
| `POST /v1/generation/llm`、`/tts`、`GET /v1/generation/requests/:id` | 保留禁用 | 严格维持 `503 FEATURE_DISABLED`，禁止云端代理正文与音频 |

### 3.2 数据库迁移清单

- **Cloud D1**：`migrations/0010_story_forge_voices.sql`（`INSERT OR IGNORE` 导入 63 类 Story Forge 音色，`sort_order = 100..162`，不覆盖 Admin 既有配置）。
- **Android Room**：`SondyDatabase` `v2 → v3`（`MIGRATION_2_3`，新增 `character_registry` 与 `chapter_artifacts` 两张表，已通过升级迁移单测）。

---

## 4. 自动化测试清单与结果

所有测试均在真实 CI 环境执行并通过（无本地伪造结果）：

### 4.1 Sondy Cloud（Vitest — CI Run `47594201383`）

| 套件 | 结果 | 覆盖内容 |
|---|---|---|
| 既有全量业务套件 | **321 / 321 PASS** | 认证、订阅/兑换码商业系统、固定 5h/日/月三窗口额度、公告、Admin 管理面板 |
| 新增 `generation-leases.test.ts` | **8 / 8 PASS** | 租约 RSA+AES-GCM 混合加密/AAD 解密、三窗口原子预留、幂等结算、TTS 成本恒为 ¥0、篡改 0-usage 强制下限、跨用户 `404` 隔离、内容字段拒绝校验、63 音色幂等同步与单页返回 |
| 安全与构建检查 | **PASS** | `npm run build` + `npm run verify:secrets` 零密钥泄漏 |

### 4.2 Sondy Android（JUnit + Lint + Release 校验 — CI Run `47597704756` & `47598418249`）

| 模块 | 测试数 | 结果 | 覆盖内容 |
|---|---|---|---|
| `:engine-contract` | 4 | **PASS** | 生成任务契约与状态流转 |
| `:core-engine` | 14 | **PASS** | `CharMap` 24 组 Engine Lab 金标准向量（含 BMP/代理对/CRLF/低代理拒绝）、`SourceIngest` 编码/分章、`Segmenter` 引号/无引号/长段切分、`ProtocolV1` 正常/截断/`@NO`/对白优先/注入回归、`IrValidator` 100% 原文还原零 gap/overlap、`CharacterRegistry` 跨章锁音色与去重、`ChapterCompiler` 失败自动修复、`RenderPlanner` 200 字合并与缓存键、`FishTtsClient` MockWebServer 合成与 `s3-pro-free → s2.1-pro-free` 回退、`LeaseCryptoClient` 混合加解密与内存清零、`Jump3rMp3Encoder` 真实 MP3 128k 帧生成、`M4bChapterMuxer` `chpl` 章节目录与 `+faststart` 偏移验证 |
| `:core-network` | 18 | **PASS** | OpenAPI 104 路径契约、租约申请/结算/释放/查询 MockWebServer 联调、错误码映射、订阅与更新器接口 |
| `:core-data` | 7 | **PASS** | Room `v2 → v3` 无损迁移、书架与排序持久化、本地产物目录与缓存读写 |
| `:app` | 2 | **PASS** | 应用级 ViewModel / 配置回归 |
| Android Lint（Debug & Release） | 全量 | **PASS** | 零阻断级错误（含前台服务权限声明、ProGuard 规则） |
| Release APK 完整性验证 | 全量 | **PASS** | `apksigner verify` 签名有效；`aapt2` 确认 `sondy.fasite.bluebridge` / `minSdk=31` / 非 debuggable；DEX 扫描确认零 `DebugMockGenerationEngine` |

> **本地二进制额外交叉验证**：`M4bChapterMuxer` 生成的 MP4/M4B 字节流规范（Nero `chpl` version=1 布局、100ns 时间单位、`moov` 前置）在实现阶段已由本机 `ffmpeg` / `ffprobe` 对照验证通过。

---

## 5. 隐私边界与 Trusted-Client 安全审计

| 审计项 | 验证状态 | 结论与边界说明 |
|---|---|---|
| 小说原文 / 提示词 / 剧本 IR / 音频流向 | **代码与契约已验证** | `SondyApiClient` 仅向 Cloud 发送 `{bookHash, chapterHash, providerKind, clientPublicKeySpkiBase64, usage}` 等元数据；Cloud Zod Schema 显式拒绝 `text/prompt/script/audio/title` 等内容字段；原文仅由 `DeepSeekClient` / `FishTtsClient` 直连模型供应商 |
| 内置 API Key 生命周期 | **代码与单测已验证** | 永不硬编码于 APK、不写入 SharedPreferences/Room/磁盘/日志/备份；仅在 `EphemeralSecret`（RAM `CharArray`）中存活，租约完成、取消、超时或登出时立即覆写清零 |
| 自定义 API Key 隔离 | **代码已验证** | 保留于 Android Keystore（`ModelKeyStore`），直连供应商，完全绕过 Cloud 租约与额度扣减 |
| Trusted-Client 保证边界（明确声明） | **已文档化** | 直连架构下 Cloud 无法拦截终端发往供应商的真实报文，因此依赖服务端租约有效期 + 并发闸 + 成功结算最小单位防篡改（≥1 unit）+ 异常行为风控；但**客户端租约到期后无法撤回尚未过期的第三方上游静态供应商 Key 本身的能力**，需在运营侧配合定期轮换供应商 Key 或接入上游子密钥/限额控制 |

---

## 6. 参考基线指标与音频样本说明

### 6.1 Engine Lab 实测基线（来自已验收实验包 `Sondy_Engine_Lab`，真实 DeepSeek V4.1 Flash + Fish Audio `s3-pro-free`）

> 以下指标来源于 `Sondy_Engine_Lab/ENGINE_LAB_REPORT.md` 与 `results/summary_metrics.json`，作为运营额度配置参考；**非本次 Android 真机重新实测结果**（原因见 §7）。

| 维度 | 实测基线（Engine Lab, `p2` + `deepseek-flash` + `s3-pro-free`） | 备注 |
|---|---|---|
| 对白检测 P / R / F1 | L1 dev: 100% / 99.2% / 99.6%；L1 holdout: 100% / **92.5%** / 96.1%；L3 (3万字): 98.6% / 99.1% / 98.8% | holdout 召回 92.5% 为已知待改进基线（无引号对白召回 90.0%） |
| 说话人归因（strict / aligned） | L1 holdout: 97.2% / 97.2%；L3 (3万字): **94.6%** / 97.3% | L3 strict 94.6% 略低于 95% 目标（主要来自匿名→实名跨章合并案例） |
| 原文保真 & 协议一次通过率 | 100% 原文逐字符还原（gaps/overlaps = 0）；首次通过率 100% | Kotlin `IrValidator` 与 `ProtocolV1` 已 1:1 承接 |
| LLM 成本 / 万原文字 | ¥0.016 – ¥0.023 / 万字（`thinking=disabled`, `temperature=0`） | 按 DeepSeek 官方 off-peak 价测算 |
| TTS 采购成本 | **¥0**（`s3-pro-free` / `s2.1-pro-free` 免费档） | 付费 `s3-pro` 未开通（HTTP 402）；商业授权待核验 |
| 编译与合成速度 | 3 万字 LLM 编译 26.2s（p50 2.1s/chunk）；3 千字单章 TTS ≈ 67s 产出 638s 音频（RTF 9.5） | 仅供运营参考 |
| 参考音频样本位置 | 实验包本地 `Sondy_Engine_Lab/samples/`（`chapters/`、`voices/`、`emotions/`、`stitch/`、`pipeline/`） | 遵循仓库卫生规范，不将音频样本提交入 Git 仓库 |

---

## 7. 未执行 / 阻塞项清单（如实披露）

遵循「禁止把未执行测试写成通过」原则，以下验收项因当前环境条件限制尚未在真实外网/真机上执行：

1. **真实 DeepSeek V4.1 Flash + Fish Audio 在线端到端跑测（含 10 万字长文稳定性与 Kotlin 侧质量复测）**
   - **阻塞原因**：当前执行环境未注入 `DEEPSEEK_API_KEY` / `FISH_API_KEY`，且生产 Cloud 保持 `builtinGenerationEnabled = false`。
   - **已完成的替代验证**：本地/CI 已用 `MockWebServer` 完整验证 `DeepSeekClient`、`ChapterCompiler`、`FishTtsClient`、`LeaseCryptoClient`、`Jump3rMp3Encoder`、`M4bChapterMuxer` 及全部协议/回归向量。
2. **Android 12–15 物理真机实测（Media3 逐章试听、M4B 章节跳转、后台锁屏/断网/强杀进程恢复、内存/耗时/电量采集）**
   - **阻塞原因**：本阶段无接入物理真机设备，且遵循产品要求不进行模拟器测试。
   - **已交付的真机验证包**：已通过 GitHub Actions 构建并发布正式签名包 [`sondy-android-v0.4.0-engine.1-release.apk`](https://github.com/EstimateFaster/sondy-android/releases/tag/v0.4.0-engine.1)，可直接安装至真机验收。
3. **Sondy Cloud 生产/预发环境部署与 D1 迁移 `0010_story_forge_voices.sql`**
   - **阻塞原因**：遵循不擅自变更生产环境配置及开关的约束；Cloud 代码已推送至 `EstimateFaster/sondy-cloud@main` 且 CI 全绿，等待产品负责人确认后执行部署。

---

## 8. 产品负责人上线配置清单

在安装 `v0.4.0-engine.1` 签名 APK 进行真机联调前，请按以下顺序完成 Cloud 侧配置：

1. **部署 Sondy Cloud 最新 `main`（`07240d8`）并执行 D1 迁移**：
   - 应用 `migrations/0010_story_forge_voices.sql`（或在 Admin 面板调用 `POST /v1/admin/voices/sync-story-forge`），确认 `GET /v1/voices` 返回 63 类 Story Forge 音色。
2. **在 Cloud Admin 面板配置内置供应商凭据**：
   - **LLM**：Provider = DeepSeek，Base URL = `https://api.deepseek.com/v1`，Model = `deepseek-flash`，填入有效 API Key 并测试连通。
   - **TTS**：Provider = Fish Audio，Base URL = `https://api.fish.audio`，Model = `s3-pro-free`（备用 `s2.1-pro-free`），填入有效 API Key 并测试连通（同时核实 Fish Audio 商业使用授权）。
3. **灰度验证内置生成开关**：
   - 确认测试账号额度配置合理后，临时将 `builtinGenerationEnabled` 置为 `true`；
   - 或直接保持 `builtinGenerationEnabled = false`，在 App「设置 → 自定义模型」填入个人 DeepSeek / Fish Audio Key 即可立即开始零 Cloud 依赖的真机全流程试听验收。
4. **真机重点验收路径**：
   - 导入中文小说（含多角色对白/无引号对白）→ 点击「开始生成」→ 观察逐章编译与合成进度 → 第一章完成后立即在播放器试听角色音色与停顿 → 切后台/锁屏与断网重连验证 → 在书籍详情页导出 **M4B** 与 **MP3** 并验证章节目录跳转。
