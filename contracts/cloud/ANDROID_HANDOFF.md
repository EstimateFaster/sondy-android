# Sondy Cloud → Android 联调交接（无密钥）

> 本文件只包含最新 App 接口契约与联调所需的信息，**不含任何密钥、token、完整兑换码或生产数据库内容**。
> 机器可读契约：`docs/openapi.json`（OpenAPI 3.1，`npm run openapi:generate` 生成）与 `shared/api.ts`（TypeScript 类型）。
> Admin Web 契约另见 `docs/ADMIN_API_CONTRACT.md`；本文件面向 F05 Android 客户端。

## 1. 环境与地址

| 环境 | Base URL | 说明 |
|---|---|---|
| production | `https://sondy.fasite.cc` | 单 Worker 同源提供 `/v1` API 与 `/admin/`； commerce 与真实生成**关闭** |
| staging | `https://sondy-staging.fasite.cc` | 独立 D1/Secrets；commerce 默认关闭，可临时开启做隔离测试；**GitHub OAuth 未配置**（mobile 登录需另配 OAuth App 或仅在本地验证） |
| local | `http://127.0.0.1:8787` | `bash scripts/wr.sh dev --local` + `node tests/e2e/stub-github-oauth.mjs 8791` |

所有接口均为 HTTPS + JSON UTF-8；时间 ISO 8601 UTC；金额**人民币分整数**；额度内部单位非负整数（客户端只展示百分比）。

## 2. 公开接口（无需 Bearer）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/health/live` | 存活 |
| GET | `/v1/meta` | `apiVersion/serviceVersion/environment/serverTime/features{commerceEnabled,builtinGenerationEnabled,customLlmEnabled,customTtsEnabled,ownerAuthConfigured}` |
| GET | `/v1/app/config?versionCode=` | `configVersion/features/maintenance/defaultModels/defaultVoicePolicy/maintenanceNotice` |
| GET | `/v1/app/releases/latest?versionCode=` | `{release: null \| Release, updateRequired: bool}`；Release 含 `versionName/versionCode/minSupportedVersionCode/downloadUrl/releaseNotes[]/publishedAt` |
| GET | `/v1/voices?cursor&limit` | 仅启用音色：`voiceId/name/provider/providerVoiceId/locale/tags/previewUrl/narratorEligible/autoMatchEligible/sortOrder/enabled` |

`/v1/app/announcements` **需要 Bearer**（按订阅档位过滤）：`{items:[{id,title,body,startAt,endAt,targetPlans}]}`。

## 3. 需 Bearer 接口

请求头：`Authorization: Bearer <accessToken>`；access 15 分钟，refresh 30 天，refresh 轮换（CAS）——客户端必须 `single-flight`，
收到 401 `SESSION_EXPIRED` 时用 refresh 换取新 access（refresh 失败即重新走登录；禁止自动无限重试）。

| 方法 | 路径 | 请求/行为 |
|---|---|---|
| GET | `/v1/me` | `userId/githubId(字符串)/githubLogin/avatarUrl/status/createdAt` |
| GET | `/v1/me/subscription` | `plan(free/go/plus/pro)/status(FREE/ACTIVE/REVOKED)/periodStart/periodEnd/validUntil(nullable)/revision/entitlements{builtinLlm,builtinTts,customLlm,customTts}/availableActions[{action,targetPlan}]` |
| GET | `/v1/plans` | `items: PlanOffer[]`（`plan/action/monthlyPriceMinor/currency/entitlementSummary/planVersion`）；只包含**合法**动作，不返回低档购买项；commerce 关闭时为空 items |
| GET | `/v1/me/quota?nextRequestUnits=` | `plan/policyVersion/windows[3]`，每窗口 `kind(rolling_5h/week/month)/usedPercent/remainingPercent/windowStart/windowEnd/nextRecoveryAt(nullable)/eligibleAt(nullable)/blocked`；不返回内部单位 |
| POST | `/v1/orders/quote` | `{action:'purchase'\|'renew'\|'upgrade', targetPlan}` → `quoteId/amountMinor/currency/planVersion/subscriptionRevision/periodStart/periodEnd/expiresAt`（报价 10 分钟有效；变价/订阅变化需重新报价） |
| POST | `/v1/orders` | `{quoteId}` + `Idempotency-Key` → 201 `OrderView`（`orderId/action/targetPlan/amountMinor/currency/status/createdAt/expiresAt/paidAt/completedAt/quoteSnapshot/subscriptionRevision/paymentMethod:'redemption_code'/fulfillmentErrorCode`） |
| GET | `/v1/orders?status&limit&cursor` | `{items: OrderView[], nextCursor}` |
| GET | `/v1/orders/{id}` | OrderView（仅本账户，跨用户 404） |
| POST | `/v1/orders/{id}/pay/redemption` | `{code}` + `Idempotency-Key` → OrderView；`409 REDEMPTION_INVALID` = 码不可用；`409 FULFILLMENT_PENDING` = 已支付履约中，**先 GET 订单再决定**，不要新建订单 |
| POST | `/v1/orders/{id}/cancel` | 仅 `PENDING_PAYMENT`；已支付不可取消（409） |
| POST | `/v1/auth/logout` | 撤销当前 App 会话 → `{revoked:true}` |
| POST | `/v1/auth/mobile/refresh` | `{refreshToken}` → `{accessToken,refreshToken,accessExpiresAt,refreshExpiresAt,user}`（旧 refresh 立即失效；重放撤销 family） |
| POST | `/v1/generation/llm`、`/tts`、`GET /v1/generation/requests/{id}` | 本期始终 `503 FEATURE_DISABLED`（真实生成未开放，不产生费用/用量） |

## 4. Android 登录流程（后端负责 OAuth；App 不接触 GitHub token）

1. `POST /v1/auth/mobile/start` `{codeChallenge}`（App 生成独立随机 verifier 并本地加密保存，`codeChallenge=S256(verifier)`）
   → `{loginId, authorizationUrl, expiresAt}`（10 分钟有效）。
2. 用系统浏览器/Custom Tabs 打开 `authorizationUrl`（禁止内嵌 WebView 输入账号密码）。
3. GitHub 授权后回调后端 `https://<域名>/v1/auth/github/callback`（由后端校验 state + 上游 PKCE）。
4. 成功：后端 302 到**固定** `APP_LINK_BASE?loginId=…&handoffCode=…`（handoff 2 分钟有效、一次性；**不含长期 token**）。
   App Link 需注册为 Android verified App Link，并在 F05 提供真实 package name 与签名证书 SHA-256 后配置
   `ANDROID_ASSETLINKS_JSON`（`/.well-known/assetlinks.json`；未配置前该路径明确 404，不伪造）。
5. App 拦截 App Link → `POST /v1/auth/mobile/exchange` `{loginId, handoffCode, codeVerifier}` →
   `{accessToken, refreshToken, accessExpiresAt, refreshExpiresAt, user}`。
6. 失败：后端 302 到固定 `APP_LINK_BASE?sondy_error=oauth_failed`（白名单单参数，无 state/code/token）；
   `APP_LINK_BASE` 未配置/非法时返回安全 HTML 错误页。**APP 授权失败绝不会跳转 `/admin/`**；
   客户端应展示可重试错误并允许重新发起登录。
7. 会话保存：access/refresh 加密存储（Keystore），退出登录撤销服务端会话并清理本地认证状态（不删除本地作品）。

服务端配置要求（由部署方提供，不在本文件内）：`APP_LINK_BASE`（固定回调 URL，production 必须 https）、
真实 Android package name、签名证书 SHA-256、以及 GitHub OAuth App（同一 App 的 callback 指向本 Worker）。

## 5. 错误与状态语义

统一错误 envelope：`{ error: { code, message, details }, requestId, serverTime }`；程序分支以 `code` 为准，`message` 可展示。

| HTTP | code | App 处置 |
|---|---|---|
| 400 | VALIDATION_ERROR | 表单/参数错误，不重试 |
| 401 | AUTH_REQUIRED / SESSION_EXPIRED | 单次 refresh；失败重新登录 |
| 403 | ACCOUNT_BANNED | 停止远端操作，保留本地作品 |
| 403 | ENTITLEMENT_REQUIRED | 显示订阅入口（不自动跳转） |
| 404 | NOT_FOUND | 资源不存在/不属于本账户 |
| 409 | IDEMPOTENCY_CONFLICT | 不重复提交，查询原请求 |
| 409 | INVALID_ORDER_STATE / QUOTE_EXPIRED / QUOTE_STALE / PLAN_NOT_AVAILABLE / REDEMPTION_INVALID | 重新拉取订阅/商品/订单后由用户确认；`payment` 网络超时先 GET 订单状态 |
| 429 | QUOTA_EXHAUSTED | `details.blockedWindows/nextRecoveryAt/eligibleAt`；保存任务进度，**额度恢复后用户手动继续**，禁止自动恢复 |
| 429 | RATE_LIMITED | 退避重试 |
| 503 | FEATURE_DISABLED | 本期真实生成/购买未开放 |
| 503 | MAINTENANCE | 展示维护范围（本地播放/已生成内容不受 LLM/TTS 维护影响） |
| 502 | PROVIDER_ERROR | 模型连接失败（Admin 场景） |

## 6. 分页、幂等与时间

- 列表：`limit` 默认 25、最大 100（Admin 另有限制）；`cursor` 不透明；筛选变化清空游标；响应 `{items,nextCursor}`。
- 写交易（下单/核销/取消）必须带 `Idempotency-Key`（8–200 字符，客户端生成 UUID）；
  同 key 同请求体返回原结果；不同请求体 409 `IDEMPOTENCY_CONFLICT`；并发同 key 另一请求可能返回 409（稍后重试/查询即可）。
- 时间：服务端 `serverTime` 与时间戳均 ISO 8601 UTC ms；客户端用 `serverTime` 计算偏移展示相对时间；不信任设备时间。

## 7. 契约一致性与实测

- `docs/openapi.json` 覆盖全部 98 个 operation（含本文件所有 App 接口）。`shared/api.ts` 为 TS 类型事实源。
- 实测脚本：`tests/e2e/app-contract.mjs`（隔离环境）覆盖公开/需 Bearer 接口、错误 envelope、单位、分页、
  幂等、开关语义、报价→下单→核销→订阅→重复核销/取消/跨用户、多设备共享、mobile start→callback→exchange→refresh→logout。
  运行：`BASE_URL=<staging|local> TEST_HARNESS_KEY=<隔离环境 key> node tests/e2e/app-contract.mjs`。
- 实测结果见 `CLOUD_CLOSEOUT.md`（不虚构；staging 的 mobile 流程需真实 OAuth 配置，本地以隔离 stub 验证）。
