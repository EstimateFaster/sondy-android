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
        subtitle = "适用于 Sondy 客户端及相关在线服务",
        version = "v1.0",
        effectiveDate = "2026 年 12 月 5 日",
        summaryHighlight = "Sondy 坚持「本地优先」理念：您导入的小说文本、章节、封面与音频默认仅保存在您的手机本地；账户信息、订阅权益、订单及使用额度通过安全网络实时同步。",
        sections = listOf(
            LegalSection(
                number = "第一条",
                title = "导言与协议确认",
                paragraphs = listOf(
                    "欢迎使用 Sondy 客户端及相关在线服务（以下统称「本服务」）。在您登录、订阅或使用本服务前，请仔细阅读并充分理解本协议全部条款，特别是涉及订阅费用、使用额度、知识产权与责任限制的条款。",
                    "当您点击「使用 GitHub 登录」、开通或续费订阅方案，或实际使用本服务的任一功能，即视为您已阅读、理解并同意接受本协议的约束。如您不同意本协议任何内容，请立即停止使用本服务。",
                ),
            ),
            LegalSection(
                number = "第二条",
                title = "服务内容与本地存储原则",
                paragraphs = listOf(
                    "Sondy 是一款面向个人阅读与听书场景的原生有声书应用，提供本地 TXT 文本导入、章节自动识别、书库管理、个性化封面、音频播放与导出，以及配套的账户登录、订阅管理、额度查询与精选音色目录服务。",
                    "本服务遵循「本地优先」原则：您导入的小说原文、音频文件及本地封面仅存储于您的设备本地空间，Sondy 不会自动将其上传或同步备份。如您卸载应用、清除应用数据或更换设备，请提前导出重要音频文件。",
                ),
            ),
            LegalSection(
                number = "第三条",
                title = "账户授权与使用安全",
                paragraphs = listOf(
                    "您可通过 GitHub 账号授权登录本服务。我们仅获取您的公开账户标识（用户名与头像）用于创建和维护您的 Sondy 账户，不会请求或访问您的代码仓库或私有数据。",
                    "您应妥善保管您的设备与账号权限。如发现账号存在未授权登录或异常使用，可随时在应用「设置 → 退出登录」中注销当前设备，或前往 GitHub 账号设置取消授权。",
                ),
            ),
            LegalSection(
                number = "第四条",
                title = "订阅服务、支付方式与使用额度",
                paragraphs = listOf(
                    "本服务提供 Free（免费）、Go、Plus 与 Pro 等不同档位的订阅方案。您可根据当前开放的支付渠道（包括兑换码及陆续支持的微信支付、支付宝等方式）完成开通、续费或升级，具体价格与周期均以支付确认页展示为准。",
                    "订阅规则说明：单次开通或续费均按单月周期计算，无自动续费扣款；有效期内由低档位升级至高档位时，系统将按当前周期剩余天数折算差价，升级后立即提升额度与可用权益，但不会延长当前到期日。",
                    "使用额度说明：各档位对应的五小时、每周及每月使用额度，是衡量内置生成能力可用容量的配额指标，并非预付现金、虚拟代币或可提现/可转让余额。订阅到期后，您已保存在本机的音频仍可永久免费收听与导出。",
                    "订阅支付或兑换码使用完成并开通权益后，如无特别约定不支持撤销或退换；如因网络波动导致订单状态暂未更新，请在「订单记录」中刷新查看，切勿重复支付。",
                ),
            ),
            LegalSection(
                number = "第五条",
                title = "用户内容与知识产权责任",
                paragraphs = listOf(
                    "您导入至本应用的文本、封面图片及其他素材，均由您自行取得并保有相应权利。您应确保上述内容来源合法，不侵犯任何第三方的著作权、商标权、隐私权或其他合法权益，且不包含法律法规禁止传播的内容。",
                    "本服务仅作为个人本地听书与创作工具，不对您导入或导出的文本与音频进行内容留存；因您导入受版权保护的第三方作品而产生的任何版权争议或法律责任，由您自行承担。",
                ),
            ),
            LegalSection(
                number = "第六条",
                title = "智能模型与自定义模型说明",
                paragraphs = listOf(
                    "当您使用内置智能语音合成能力时，待处理的文本片段会经由加密连接发送至模型服务完成处理与合成。",
                    "Go 及以上有效订阅用户可自行配置第三方语言或语音模型服务。您填写的第三方密钥仅加密保存在本机，不会上传至 Sondy；相关连接与调用由您的设备直接与对应服务商通信，所产生的费用及合规责任由您与该服务商自行约定并承担。",
                ),
            ),
            LegalSection(
                number = "第七条",
                title = "合理使用与账户限制",
                paragraphs = listOf(
                    "您不得对本服务进行逆向工程、恶意抓取、绕过额度限制、滥用兑换码、批量注册或发起任何影响服务正常运行的攻击行为。",
                    "如经核实存在严重违约或滥用情形，Sondy 有权暂停或限制您的在线账户访问。账户受限期间，您仍可继续在本地访问、播放及导出此前已保存于设备上的作品与音频。",
                ),
            ),
            LegalSection(
                number = "第八条",
                title = "协议修订与免责声明",
                paragraphs = listOf(
                    "Sondy 保留随产品演进与法规变化适时修订本协议的权利。重要变更将通过应用内公告或版本更新向您提示；变更生效后您继续使用本服务即视为接受更新后的条款。",
                    "本服务按「现状」与「可用」状态提供。在法律允许的最大范围内，因不可抗力、基础网络故障、第三方服务中断或用户自行清除本机数据所致的损失，Sondy 不承担间接或附带赔偿责任。",
                ),
            ),
        ),
    )

    val privacyPolicy = LegalDocument(
        title = "Sondy 隐私政策",
        subtitle = "透明说明我们如何收集、使用与保护您的个人信息",
        version = "v1.0",
        effectiveDate = "2026 年 12 月 5 日",
        summaryHighlight = "我们坚持「最小化收集」与「作品不出本机」原则：您的小说原文、本地书库、播放进度和自定义模型密钥全部仅留存在您的设备本地；我们仅处理维持账号登录、订阅服务与额度统计所必需的最少信息。",
        sections = listOf(
            LegalSection(
                number = "第一条",
                title = "我们收集哪些信息",
                paragraphs = listOf(
                    "1. 账户基本信息：当您通过 GitHub 登录时，我们仅获取您的公开账户标识、用户名及头像，用于建立您的 Sondy 账户并在客户端展示。",
                    "2. 订阅与订单信息：当您发起订阅、续费、升级或使用兑换码时，我们会记录订单编号、订阅档位、支付状态、服务周期与使用额度，用于为您开通并维护对应权益。",
                    "3. 基础运行日志：为保障服务稳定与防止异常访问，系统仅保留脱敏后的基础请求日志与客户端版本号，绝不记录您的登录凭据、完整兑换码或作品文本。",
                ),
            ),
            LegalSection(
                number = "第二条",
                title = "哪些数据绝不上传",
                paragraphs = listOf(
                    "• 您导入的本地 TXT 小说原文、章节切分结果与本地书库索引；",
                    "• 您的自定义封面图片、本机音频文件、播放队列与收听进度；",
                    "• 您在「自定义模型」中填写的第三方密钥、接口地址及直连测试内容。",
                    "上述数据均严格隔离存储于本机应用私有空间，且已禁止系统云端自动备份，防止敏感信息外泄。",
                ),
            ),
            LegalSection(
                number = "第三条",
                title = "本机安全存储与传输加密",
                paragraphs = listOf(
                    "您的登录凭据、本机账户缓存与自定义模型密钥，均采用设备硬件级安全加密后存储于本机。",
                    "客户端全程使用 HTTPS 加密通信，严格校验连接安全性，防止凭据或账户信息在传输过程中被窃取或篡改。",
                ),
            ),
            LegalSection(
                number = "第四条",
                title = "系统权限使用说明",
                paragraphs = listOf(
                    "• 网络访问：用于账号登录、同步订阅与额度、获取音色目录及检查版本更新。",
                    "• 后台媒体播放：用于在锁屏或切换后台时持续稳定播放音频并展示媒体播放控制。",
                    "• 通知权限（可选）：用于展示后台播放控制或任务进度；关闭该权限不影响正常导入与本地播放。",
                    "• 文件导入与导出：全程通过系统文件选择器完成，仅访问您主动选中的单个文件，不申请整机存储读取权限。",
                ),
            ),
            LegalSection(
                number = "第五条",
                title = "第三方服务与外部链接",
                paragraphs = listOf(
                    "• GitHub：用于账号授权登录，受 GitHub 隐私声明约束。",
                    "• 第三方模型服务商（仅在您主动配置自定义模型并使用时）：请求将由本机直接发送至您配置的服务商，请查阅对应服务商的隐私政策。",
                    "• 应用更新下载：当您确认下载新版本时，应用将通过系统浏览器打开官方 GitHub 发布页，由您自行确认安装。",
                ),
            ),
            LegalSection(
                number = "第六条",
                title = "信息共享与披露",
                paragraphs = listOf(
                    "我们不会向任何第三方出售、出租或交易您的个人信息，也不接入商业广告追踪或第三方用户画像工具。",
                    "仅在获得您的明确授权，或依据法律法规及主管部门合法要求时，我们才会在必要范围内依法配合提供相关信息。",
                ),
            ),
            LegalSection(
                number = "第七条",
                title = "您的权利与数据自主管理",
                paragraphs = listOf(
                    "• 随时清理或删除本地数据：您可在「设置 → 存储与缓存」中一键清理缓存或删除全部本地作品，也可随时删除任一自定义模型配置及其本机密钥。",
                    "• 退出登录：在「设置 → 退出登录」可立即退出当前账号并清除本机登录凭据与账户缓存，同时完整保留您的本地书库与音频。",
                    "• 卸载清除：卸载本应用后，系统将彻底清除应用私有空间中的所有本地数据。",
                ),
            ),
            LegalSection(
                number = "第八条",
                title = "未成年人保护与政策更新",
                paragraphs = listOf(
                    "本服务主要面向具备完全民事行为能力的成年用户。若您为未满 18 周岁的未成年人，请在监护人阅读并同意本政策后，在监护人指导下使用本服务。",
                    "如本隐私政策发生实质性变更，我们将通过应用内公告清晰告知您。您随时可在「设置 → 隐私政策」或「设置 → 关于 Sondy」中查阅最新版本。",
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
    val connectionLabel = if (uiState.isOffline) "当前离线" else "连接正常"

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
                            title = "本机加密",
                            desc = "设备硬件级凭据保护",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // App & Service Info
            item {
                Column {
                    Text("应用信息", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "当前版本",
                        icon = SondyIconName.Book,
                        value = "v${BuildConfig.VERSION_NAME}",
                        showChevron = false,
                    )
                    SondyRow(
                        title = "服务状态",
                        icon = SondyIconName.Layers,
                        value = connectionLabel,
                        showChevron = false,
                    )
                    SondyRow(
                        title = "系统要求",
                        icon = SondyIconName.System,
                        value = "Android 12 及以上",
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
                        subtitle = "服务范围、订阅与支付规则、知识产权",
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
