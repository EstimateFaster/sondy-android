package sondy.fasite.bluebridge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.designsystem.*

data class LegalSection(
    val number: String,
    val title: String,
    val paragraphs: List<String>,
)

data class LegalDocument(
    val title: String,
    val subtitle: String,
    val version: String,
    val effectiveDate: String,
    val summaryHighlight: String,
    val sections: List<LegalSection>,
)

/**
 * Formal commercial-grade Terms of Service & Privacy Policy for Sondy.
 * Shared consistently between unauthenticated WelcomeAuthScreen and Settings/About screens.
 */
object SondyLegalDocuments {

    val termsOfService = LegalDocument(
        title = "Sondy 用户服务协议",
        subtitle = "适用于 Sondy Android 客户端及 Sondy Cloud 相关服务",
        version = "v1.0",
        effectiveDate = "2026 年 12 月 5 日",
        summaryHighlight = "Sondy 采用「本地优先」架构：您导入的小说文本、章节结构、剧本与合成音频默认仅保存在您的设备本地；账户身份、订阅权益、订单及三段式使用额度由 Sondy Cloud 服务端提供并实时同步。",
        sections = listOf(
            LegalSection(
                number = "第一条",
                title = "导言与协议确认",
                paragraphs = listOf(
                    "欢迎使用由 Sondy 团队提供的 Sondy Android 客户端及 Sondy Cloud 在线服务（以下统称「本服务」）。在您登录、访问、订阅或使用本服务前，请仔细阅读并充分理解本协议全部条款，特别是涉及费用结算、使用额度、知识产权与责任限制的条款。",
                    "当您点击「使用 GitHub 登录」、激活兑换凭证或实际使用本服务的任一功能，即视为您已阅读、理解并同意接受本协议的约束。如您不同意本协议任何内容，请立即停止使用本服务。",
                ),
            ),
            LegalSection(
                number = "第二条",
                title = "服务内容与本地优先架构",
                paragraphs = listOf(
                    "Sondy 是一款面向个人阅读与听书场景的原生 Android 客户端，提供本地 TXT 文本导入、章节结构识别、书库管理、个性化封面、音频播放与导出，以及配套的云端账户、订阅管理、三段式额度查询与精选音色目录服务。",
                    "本服务遵循「本地优先」原则：您导入的小说原文、生成的中间剧本、音频文件及本地封面仅存储于您的 Android 设备私有目录中，Sondy 不会自动将其上传或提供云端同步备份。如您卸载应用、清除应用数据或更换设备，请提前导出重要音频文件。",
                ),
            ),
            LegalSection(
                number = "第三条",
                title = "账户授权与会话安全",
                paragraphs = listOf(
                    "您需通过 GitHub OAuth 授权登录本服务。登录过程采用 PKCE 校验与 Android Verified App Links，本服务仅获取您的公开账户标识（GitHub ID、用户名与头像链接）用于创建和维护您的 Sondy 账户，不会请求或访问您的代码仓库、Issue 或私有数据。",
                    "您应妥善保管您的设备与 GitHub 账号权限。如发现账号存在未授权登录或异常使用，可通过应用内「退出登录」及时撤销当前会话，或通过 GitHub 账号设置解除 OAuth 授权。",
                ),
            ),
            LegalSection(
                number = "第四条",
                title = "订阅服务、兑换凭证与使用额度规则",
                paragraphs = listOf(
                    "本服务提供 Free（免费）、Go、Plus 与 Pro 等不同档位的订阅方案。现阶段付费开通、续费及升级统一通过合法订单与运营方核发的「兑换凭证（兑换码）」完成实时核销，所有方案价格、周期起止及升级差价均以 Sondy Cloud 服务端实时返回的报价为准。",
                    "订阅规则说明：单次开通或续费均按单月周期计算；有效期内由低档位升级至高档位时，系统按当前周期剩余时长折算差价，升级后立即提升额度上限与可用权益，但不会延长当前订阅到期日；暂不支持主动降级或自动续费。",
                    "三段式使用额度说明：各档位对应的五小时滚动窗口、每周窗口及每月窗口额度，是衡量内置模型服务可用容量的配额指标，并非预付现金、虚拟代币或可提现/可转让余额。订阅到期或失效后，您已生成并保存在本机的音频仍可永久免费收听与导出。",
                    "兑换凭证一经在合法订单中核销成功并完成履约即不可撤销、不可退换；如因网络中断导致支付状态待确认，请在「订单记录」中刷新原订单状态，切勿重复提交新订单。",
                ),
            ),
            LegalSection(
                number = "第五条",
                title = "用户内容与知识产权责任",
                paragraphs = listOf(
                    "您导入至本应用的 TXT 文本、自定义封面图片及其他素材，均由您自行取得并保有相应权利。您应确保上述内容来源合法，不侵犯任何第三方的著作权、商标权、隐私权或其他合法权益，且不包含法律法规禁止传播的内容。",
                    "本服务仅作为个人本地听书与创作工具，不对您导入或导出的文本与音频进行内容审查或云端留存；因您导入受版权保护的第三方作品而产生的任何版权争议或法律责任，由您自行承担。",
                ),
            ),
            LegalSection(
                number = "第六条",
                title = "AI 模型服务与自定义模型边界",
                paragraphs = listOf(
                    "当您启用内置模型生成能力时，待处理的文本片段会通过加密传输发送至服务端或受控上游模型供应商完成推理与合成，请勿将其视为完全离线过程。",
                    "Go 及以上有效订阅用户可配置自定义 LLM / TTS 服务商。您填写的第三方 API 密钥仅通过 Android Keystore（AES-256-GCM）加密保存在本机，不会上传至 Sondy 服务端。连接测试与模型调用由您的设备直连对应第三方服务商，所产生的接口费用、服务可用性及合规责任均由您与该第三方服务商自行约定并承担。",
                ),
            ),
            LegalSection(
                number = "第七条",
                title = "合规使用与账户限制",
                paragraphs = listOf(
                    "您不得对本服务进行逆向工程、恶意抓取、绕过额度与幂等校验、滥用兑换凭证、批量注册或发起任何影响 Sondy Cloud 稳定性的攻击行为。",
                    "如经核实存在严重违约或滥用情形，Sondy 有权暂停或限制您的云端账户访问（`ACCOUNT_BANNED`）。账户受限期间，您仍可继续在本地访问、播放及导出此前已保存于设备上的作品与音频。",
                ),
            ),
            LegalSection(
                number = "第八条",
                title = "协议修订、免责与争议解决",
                paragraphs = listOf(
                    "Sondy 保留随业务发展与法规变化适时修订本协议的权利。重大变更将通过应用内公告或版本更新说明向您提示；变更生效后您继续使用本服务即视为接受更新后的条款。",
                    "本服务按「现状」与「可用」状态提供。在法律允许的最大范围内，因不可抗力、基础网络故障、第三方模型服务中断或用户自行清除本机数据所致的损失，Sondy 不承担间接或附带赔偿责任。",
                ),
            ),
        ),
    )

    val privacyPolicy = LegalDocument(
        title = "Sondy 隐私政策",
        subtitle = "透明说明我们如何收集、使用与保护您的个人信息",
        version = "v1.0",
        effectiveDate = "2026 年 12 月 5 日",
        summaryHighlight = "我们坚持「最小化收集」与「作品不出本机」原则：您的小说原文、本地书库、播放进度和自定义 API 密钥全部仅留存在您的手机本地；Sondy Cloud 仅处理维持账号登录、订阅履约与额度统计所必需的最少业务数据。",
        sections = listOf(
            LegalSection(
                number = "第一条",
                title = "我们收集哪些信息",
                paragraphs = listOf(
                    "1. 账户身份信息：当您通过 GitHub OAuth 登录时，我们仅获取您的 GitHub 数字 ID、公开登录名及头像 URL，用于建立您的 Sondy 账户档案并在客户端展示。",
                    "2. 订阅与交易履约信息：当您发起订阅报价、创建订单或使用兑换凭证支付时，Sondy Cloud 会记录订单编号、目标档位、报价快照、支付核销状态、订阅周期起止与三段式使用额度统计。",
                    "3. 基础服务与诊断日志：为保障 API 安全、防重放与限流，服务端会记录请求 ID、接口路径、响应状态、脱敏后的网络来源及客户端版本号（User-Agent），绝不记录您的 Access Token、Refresh Token、完整兑换码或作品文本。",
                ),
            ),
            LegalSection(
                number = "第二条",
                title = "哪些数据绝不上传至 Sondy",
                paragraphs = listOf(
                    "• 您导入的本地 TXT 小说原文、章节切分结果与本地书库索引（Room 数据库）；",
                    "• 您的自定义封面图片、本机音频文件、播放队列与收听进度；",
                    "• 您在「自定义模型」中填写的第三方 API 密钥、模型地址及直连测试请求。",
                    "上述数据均严格隔离存储于本机应用私有目录，且本应用已关闭 Android 系统云端自动备份（allowBackup=false），防止敏感凭据随系统备份外泄。",
                ),
            ),
            LegalSection(
                number = "第三条",
                title = "本机安全存储与加密措施",
                paragraphs = listOf(
                    "您的登录会话令牌（Access Token / Refresh Token）、OAuth PKCE 临时校验状态及自定义模型 API 密钥，均使用硬件级 Android Keystore 托管密钥进行 AES-256-GCM 认证加密后再落盘存储。",
                    "本客户端强制使用 HTTPS 与 Sondy Cloud 通信，严格校验服务端域名与 App Links 签名指纹，并对令牌刷新实施单飞（Single-Flight）与重放撤销机制；自定义模型连接测试禁止 HTTP 自动重定向，防止 API 密钥跨域名泄漏。",
                ),
            ),
            LegalSection(
                number = "第四条",
                title = "系统权限使用说明",
                paragraphs = listOf(
                    "• 网络访问（INTERNET / ACCESS_NETWORK_STATE）：用于 GitHub 授权登录、同步订阅与额度、获取音色目录及检查应用更新。",
                    "• 前台媒体播放服务（FOREGROUND_SERVICE_MEDIA_PLAYBACK）：用于在锁屏或切换后台时持续稳定播放有声书音频并展示媒体通知控制。",
                    "• 通知权限（POST_NOTIFICATIONS，可选）：用于展示后台播放媒体通知或生成进度状态；拒绝该权限不会影响正常导入与本地播放。",
                    "• 文件导入与导出：全程调用 Android 系统存储访问框架（SAF），仅读取您主动选中的单个 TXT 或图片文件，无需申请宽泛的「所有文件访问权限」。",
                ),
            ),
            LegalSection(
                number = "第五条",
                title = "第三方服务与外部链接",
                paragraphs = listOf(
                    "• GitHub OAuth：用于身份认证，受 GitHub 隐私声明约束。",
                    "• 第三方模型服务商（仅在您主动配置自定义模型并触发测试或调用时）：请求将由本机直接发送至您填写的接口地址，请您自行查阅对应服务商的隐私政策。",
                    "• GitHub Releases：当您点击检查更新并确认下载新版本时，应用仅通过系统浏览器打开受信任的 HTTPS 发布页，由您自行确认安装。",
                ),
            ),
            LegalSection(
                number = "第六条",
                title = "信息共享、转让与公开披露",
                paragraphs = listOf(
                    "我们不会向任何第三方出售、出租或交易您的个人信息，也不接入商业广告追踪 SDK 或第三方行为画像分析工具。",
                    "仅在获得您的明确授权，或依据法律法规、司法机关/行政主管部门的合法强制要求时，我们才会在必要范围内依法配合提供相关信息。",
                ),
            ),
            LegalSection(
                number = "第七条",
                title = "您的权利与数据自主管理",
                paragraphs = listOf(
                    "• 随时清理或删除本地数据：您可在「设置 → 存储与缓存」中一键清理缓存或删除全部本地作品，也可在「自定义模型」中删除任一配置及其 Keystore 密钥。",
                    "• 退出登录与会话撤销：在「设置 → 退出登录」可立即向云端发起会话撤销并清除本机加密令牌，同时完整保留您的本地书库与音频。",
                    "• 卸载清除：卸载本应用后，Android 系统将彻底清除应用私有目录中的所有本地数据与加密密钥。",
                ),
            ),
            LegalSection(
                number = "第八条",
                title = "未成年人保护与政策更新",
                paragraphs = listOf(
                    "本服务主要面向具备完全民事行为能力的成年用户。若您为未满 18 周岁的未成年人，请在监护人阅读并同意本政策后，在监护人指导下使用本服务。",
                    "如本隐私政策发生实质性变更，我们将通过应用内公告或更新弹窗清晰告知您。您随时可在「设置 → 隐私政策」或「设置 → 关于 Sondy」中查阅最新版本。",
                ),
            ),
        ),
    )
}

@Composable
fun AboutScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val heroStart = Color(0xFF191510)
    val heroEnd = Color(0xFF2B231B)
    val cloudVer = uiState.meta?.serviceVersion?.takeIf { it.isNotBlank() } ?: "已就绪"
    val onlineLabel = if (uiState.isOffline) "离线模式" else "在线 · $cloudVer"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(title = "关于 Sondy", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = SondyDimens.PagePad,
                end = SondyDimens.PagePad,
                top = 8.dp,
                bottom = 44.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // Editorial Brand Showcase Card
            item {
                SondyRevealBlock(delayMillis = 20) {
                    val shape = RoundedCornerShape(26.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(elevation = 10.dp, shape = shape, clip = false)
                            .clip(shape)
                            .background(Brush.linearGradient(listOf(heroStart, heroEnd)))
                            .border(1.dp, Color(0x2EF4F0E7), shape),
                    ) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val center = Offset(size.width * 0.88f, size.height * 0.24f)
                            listOf(64.dp.toPx(), 112.dp.toPx(), 162.dp.toPx()).forEachIndexed { i, r ->
                                drawCircle(
                                    color = Color(0xFFD98B6A).copy(alpha = 0.14f - i * 0.035f),
                                    radius = r,
                                    center = center,
                                    style = Stroke(width = 1.dp.toPx()),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SondyWordmark(width = 152.dp, forceLightInk = true)
                            Text(
                                text = "把小说，读给你听。",
                                fontFamily = type.serifFamily,
                                fontSize = 20.sp,
                                color = Color(0xFFF4F0E7),
                            )
                            Text(
                                text = "以 Resonance 纸墨阅读美学打造的原生 Android 有声书客户端。导入本地小说、留存私有书库，让每一次聆听都安静而有质感。",
                                style = type.caption.copy(lineHeight = 19.sp),
                                color = Color(0xB8F4F0E7),
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0x24F4F0E7),
                                    border = BorderStroke(0.75.dp, Color(0x36F4F0E7)),
                                ) {
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        style = type.mono.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                                        color = Color(0xFFF4F0E7),
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0x26D98B6A),
                                ) {
                                    Text(
                                        text = "Build ${BuildConfig.VERSION_CODE}",
                                        style = type.mono.copy(fontSize = 11.5.sp),
                                        color = Color(0xFFF2B394),
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Product Pillars
            item {
                SondyRevealBlock(delayMillis = 60) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AboutPillarChip(
                            icon = SondyIconName.Shield,
                            title = "本地优先",
                            desc = "原文与音频不出本机",
                            modifier = Modifier.weight(1f),
                        )
                        AboutPillarChip(
                            icon = SondyIconName.Lock,
                            title = "硬件加密",
                            desc = "Keystore 托管凭据",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Runtime & Cloud Info
            item {
                Column {
                    Text("运行与服务", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "应用包名",
                        icon = SondyIconName.Book,
                        value = BuildConfig.APPLICATION_ID,
                        showChevron = false,
                    )
                    SondyRow(
                        title = "云端服务",
                        icon = SondyIconName.Layers,
                        value = BuildConfig.APP_LINK_HOST,
                        subtitle = onlineLabel,
                        showChevron = false,
                    )
                    SondyRow(
                        title = "系统要求",
                        icon = SondyIconName.System,
                        value = "Android 12+",
                        showChevron = false,
                    )
                }
            }

            // Legal & Compliance
            item {
                Column {
                    Text("条款与合规", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "用户服务协议",
                        icon = SondyIconName.FileIcon,
                        subtitle = "服务范围、订阅与兑换规则、知识产权边界",
                        onClick = onOpenTerms,
                    )
                    SondyRow(
                        title = "隐私政策",
                        icon = SondyIconName.Shield,
                        subtitle = "最小化收集、本机加密存储与数据权利",
                        onClick = onOpenPrivacy,
                    )
                }
            }

            // Craft & Open-Source Credits
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "排版与开源致谢",
                            style = type.head.copy(fontSize = 15.sp),
                            color = colors.ink,
                        )
                        Text(
                            text = "界面字体采用 SIL OFL 1.1 开源许可的 Newsreader、Instrument Sans 与 IBM Plex Mono；应用基于 Kotlin、Jetpack Compose、Material 3、AndroidX Media3 与 Room 原生构建。",
                            style = type.caption.copy(lineHeight = 19.sp),
                            color = colors.ink2,
                        )
                    }
                }
            }

            // Footer Colophon
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "© 2026 Sondy. All rights reserved.",
                        style = type.mono.copy(fontSize = 11.5.sp),
                        color = colors.ink3,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Resonance Editorial Edition",
                        style = type.caption,
                        color = colors.ink4,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutPillarChip(
    icon: SondyIconName,
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                SondyIcon(icon, size = 16.dp, tint = colors.accent)
            }
            Text(title, style = type.head.copy(fontSize = 14.5.sp), color = colors.ink)
            Text(desc, style = type.caption, color = colors.ink3)
        }
    }
}

@Composable
fun LegalDocumentScreen(
    document: LegalDocument,
    onBack: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(title = document.title, onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = SondyDimens.PagePad,
                end = SondyDimens.PagePad,
                top = 8.dp,
                bottom = 48.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Document Title & Metadata Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = document.title,
                        fontFamily = type.serifFamily,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.ink,
                    )
                    Text(
                        text = document.subtitle,
                        style = type.sub,
                        color = colors.ink2,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SondyBadge(text = "版本 ${document.version}", tone = BadgeTone.MUTED)
                        SondyBadge(text = "生效：${document.effectiveDate}", tone = BadgeTone.OUTLINE)
                    }
                }
            }

            // Key Summary Box
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.accentSoft,
                    border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.22f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SondyIcon(SondyIconName.Info, size = 15.dp, tint = colors.accent)
                            Text(
                                text = "核心要点提示",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent,
                            )
                        }
                        Text(
                            text = document.summaryHighlight,
                            style = type.sub.copy(lineHeight = 21.sp),
                            color = colors.ink,
                        )
                    }
                }
            }

            // Numbered Legal Chapters
            itemsIndexed(document.sections) { index, section ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = section.number,
                            style = type.mono.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                        )
                        Text(
                            text = section.title,
                            fontFamily = type.serifFamily,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                        )
                    }
                    section.paragraphs.forEach { para ->
                        Text(
                            text = para,
                            style = type.body.copy(fontSize = 14.5.sp, lineHeight = 23.sp),
                            color = colors.ink2,
                        )
                    }
                    if (index < document.sections.lastIndex) {
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = colors.line)
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                SondyButton(
                    text = "我已阅读并了解",
                    style = ButtonStyle.PRIMARY,
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
