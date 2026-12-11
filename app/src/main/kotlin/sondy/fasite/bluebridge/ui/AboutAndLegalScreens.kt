package sondy.fasite.bluebridge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.network.AppUpdateInfo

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

data class OpenSourceCreditItem(
    val name: String,
    val license: String,
    val role: String,
    val url: String,
)

data class OpenSourceCreditGroup(
    val category: String,
    val items: List<OpenSourceCreditItem>,
)

object SondyOpenSourceCatalog {

    val creditGroups: List<OpenSourceCreditGroup> = listOf(
        OpenSourceCreditGroup(
            category = "排版字体",
            items = listOf(
                OpenSourceCreditItem(
                    name = "Newsreader",
                    license = "SIL OFL 1.1",
                    role = "衬线展示与正文排版字体（Production Type）",
                    url = "https://github.com/productiontype/Newsreader",
                ),
                OpenSourceCreditItem(
                    name = "Instrument Sans",
                    license = "SIL OFL 1.1",
                    role = "界面无衬线字体（Instrument）",
                    url = "https://github.com/Instrument/instrument-sans",
                ),
                OpenSourceCreditItem(
                    name = "IBM Plex Mono",
                    license = "SIL OFL 1.1",
                    role = "等宽数字与技术标识字体（IBM Corp.）",
                    url = "https://github.com/IBM/plex",
                ),
            ),
        ),
        OpenSourceCreditGroup(
            category = "有声书引擎与音频处理",
            items = listOf(
                OpenSourceCreditItem(
                    name = "jump3r",
                    license = "LGPL-2.1",
                    role = "纯 Java/Kotlin 本地 MP3 编码库（基于 LAME 移植）",
                    url = "https://github.com/Sciss/jump3r",
                ),
                OpenSourceCreditItem(
                    name = "AndroidX Media3 / ExoPlayer",
                    license = "Apache-2.0",
                    role = "本地有声书播放、后台 MediaSession 与倍速控制",
                    url = "https://github.com/androidx/media",
                ),
                OpenSourceCreditItem(
                    name = "Story Forge（选角分类参考）",
                    license = "MIT",
                    role = "多角色有声书角色音色分类体系设计参考",
                    url = "https://github.com/EstimateFaster/sondy-android",
                ),
            ),
        ),
        OpenSourceCreditGroup(
            category = "Android 与基础设施",
            items = listOf(
                OpenSourceCreditItem(
                    name = "Kotlin / Coroutines / Serialization",
                    license = "Apache-2.0",
                    role = "核心开发语言、异步并发调度与 JSON 序列化（JetBrains）",
                    url = "https://github.com/JetBrains/kotlin",
                ),
                OpenSourceCreditItem(
                    name = "Jetpack Compose & Material 3",
                    license = "Apache-2.0",
                    role = "声明式原生界面与动效框架（AndroidX）",
                    url = "https://developer.android.com/jetpack/compose",
                ),
                OpenSourceCreditItem(
                    name = "AndroidX Room & DataStore",
                    license = "Apache-2.0",
                    role = "本机书库持久化、断点状态与偏好存储",
                    url = "https://developer.android.com/jetpack/androidx/releases/room",
                ),
                OpenSourceCreditItem(
                    name = "AndroidX Navigation & Browser",
                    license = "Apache-2.0",
                    role = "应用内路由导航与外部链接安全跳转",
                    url = "https://developer.android.com/jetpack/androidx/releases/navigation",
                ),
                OpenSourceCreditItem(
                    name = "OkHttp",
                    license = "Apache-2.0",
                    role = "直连模型服务商 API 与 GitHub Releases 更新检查（Square）",
                    url = "https://github.com/square/okhttp",
                ),
                OpenSourceCreditItem(
                    name = "Coil",
                    license = "Apache-2.0",
                    role = "本机自定义封面图片加载与裁剪预览",
                    url = "https://github.com/coil-kt/coil",
                ),
            ),
        ),
        OpenSourceCreditGroup(
            category = "测试组件（仅开发与 CI）",
            items = listOf(
                OpenSourceCreditItem(
                    name = "JUnit 4",
                    license = "EPL-1.0",
                    role = "JVM 单元测试框架",
                    url = "https://github.com/junit-team/junit4",
                ),
            ),
        ),
    )

    val privacyDocument = LegalDocument(
        title = "隐私说明",
        subtitle = "Sondy 开源版坚持纯本地运行、零账号、零遥测原则",
        version = "v2.0",
        effectiveDate = "2026 年 12 月 11 日",
        summaryHighlight = "Sondy 不设开发者服务器，不要求登录账号，不收集任何使用统计、设备标识或用户行为数据。您导入的小说、生成的音频和配置的 API 密钥全部保存在本机。",
        sections = listOf(
            LegalSection(
                number = "01",
                title = "完全本地的数据存储",
                paragraphs = listOf(
                    "您导入的 TXT 小说原文、章节切分、剧本标注、角色绑定、封面图片、音色包及生成的有声书音频均保存在本机应用私有空间中，已禁用系统自动云备份。",
                    "您在「模型管理」中填写的第三方 API 密钥使用 Android Keystore（AES-256-GCM）在设备本地加密保存，不会以明文存储，也不会随任何分享文件或音色包导出。",
                ),
            ),
            LegalSection(
                number = "02",
                title = "网络请求去向完全透明",
                paragraphs = listOf(
                    "1. 您配置的模型服务商：仅当您主动发起生成、逐句试听或连接测试时，应用会由本机直接向您填写的 LLM / TTS 接口地址发送必要文本，不经过任何中转服务器。",
                    "2. 在线音色试听：当您试听内置音色包的预设试听音频时，应用直接请求对应官方公开试听文件地址。",
                    "3. 版本更新检查：应用启动或您手动点击「检查更新」时，仅向 GitHub Releases 公开接口查询最新版本号，不携带任何个人身份信息。",
                ),
            ),
            LegalSection(
                number = "03",
                title = "系统权限说明",
                paragraphs = listOf(
                    "• 网络访问：用于直连您配置的模型服务商、试听音频及检查 GitHub 版本更新。",
                    "• 后台媒体与数据同步服务：用于在锁屏或切至后台时持续播放有声书或完成章节合成任务。",
                    "• 通知权限（可选）：用于展示后台播放控制或任务进度提示。",
                    "• 文件读写：全程通过系统文件选择器（SAF）访问您主动选中的单个文件，不申请整机存储权限。",
                ),
            ),
            LegalSection(
                number = "04",
                title = "数据自主控制",
                paragraphs = listOf(
                    "您可随时在「工坊 → 存储与缓存」中清理临时缓存或删除全部本地作品，也可以在「模型管理」中随时移除任意配置及其加密密钥。卸载应用将彻底清除所有本机数据。",
                ),
            ),
        ),
    )
}

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenCredits: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onCheckUpdates: ((AppUpdateInfo?, String?) -> Unit) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val heroStart = Color(0xFF191510)
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<Pair<AppUpdateInfo?, String?>?>(null) }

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
                            .background(heroStart)
                            .border(1.dp, Color(0x2EF4F0E7), shape),
                    ) {
                        ResonanceFluidBackground(
                            palette = SondyFluidPalettes.AboutInk,
                            modifier = Modifier.matchParentSize(),
                        )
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
                                text = "开源、免费、无需登录、本地优先的 AI 多角色有声书生成工具。书库与音频保存在本机，直接与您配置的模型服务交互。",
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
                                        text = "Open Source",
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
                            title = "自主可控",
                            desc = "无登录 · 密钥本机加密",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Open Source & Updates
            item {
                Column {
                    Text("项目与更新", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "GitHub 开源仓库",
                        icon = SondyIconName.Github,
                        subtitle = "查看源码、提交 PR 或参与讨论",
                        onClick = { onOpenExternalUrl(BuildConfig.GITHUB_REPO_URL) },
                    )
                    SondyRow(
                        title = "问题反馈与建议",
                        icon = SondyIconName.Info,
                        subtitle = "在 GitHub Issues 提交 Bug 或功能建议",
                        onClick = { onOpenExternalUrl(BuildConfig.GITHUB_ISSUES_URL) },
                    )
                    SondyRow(
                        title = if (checkingUpdate) "正在检查更新…" else "检查版本更新",
                        icon = SondyIconName.Refresh,
                        value = "v${BuildConfig.VERSION_NAME}",
                        onClick = {
                            if (!checkingUpdate) {
                                checkingUpdate = true
                                onCheckUpdates { rel, err ->
                                    checkingUpdate = false
                                    updateResult = rel to err
                                }
                            }
                        },
                    )
                }
            }

            // Credits & Privacy
            item {
                Column {
                    Text("致谢与隐私", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "开源致谢",
                        icon = SondyIconName.Layers,
                        subtitle = "字体、核心音频引擎与第三方依赖许可",
                        onClick = onOpenCredits,
                    )
                    SondyRow(
                        title = "隐私说明",
                        icon = SondyIconName.Shield,
                        subtitle = "纯本地运行，零账号与零数据收集",
                        onClick = onOpenPrivacy,
                    )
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
                        text = "© 2026 Sondy Contributors",
                        style = type.mono.copy(fontSize = 11.5.sp),
                        color = colors.ink3,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Resonance Open Source Edition · Android 12+",
                        style = type.caption,
                        color = colors.ink4,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    if (updateResult != null) {
        val (updateInfo, err) = updateResult!!
        val hasNewer = updateInfo != null && updateInfo.hasUpdate
        AlertDialog(
            onDismissRequest = { updateResult = null },
            containerColor = colors.surface2,
            title = {
                Text(
                    text = when {
                        err != null -> "检查更新失败"
                        hasNewer -> "发现新版本 v${updateInfo!!.versionName}"
                        else -> "已是最新版本"
                    },
                    fontFamily = type.serifFamily,
                    fontSize = 21.sp,
                    color = colors.ink,
                )
            },
            text = {
                Text(
                    text = when {
                        err != null -> err
                        hasNewer -> updateInfo!!.releaseNotes.joinToString("\n") { "• $it" }
                            .ifBlank { "新版本已发布，前往 GitHub Releases 下载更新。" }
                        else -> "当前版本 v${BuildConfig.VERSION_NAME} 已是最新。"
                    },
                    style = type.sub,
                    color = colors.ink2,
                )
            },
            dismissButton = if (hasNewer) {
                { TextButton(onClick = { updateResult = null }) { Text("稍后再说", color = colors.ink2) } }
            } else null,
            confirmButton = {
                TextButton(onClick = {
                    val url = updateInfo?.downloadUrl
                    updateResult = null
                    if (hasNewer && !url.isNullOrBlank() && url.startsWith("https://")) {
                        onOpenExternalUrl(url)
                    }
                }) {
                    Text(if (hasNewer) "前往下载" else "好的", color = colors.accent, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}

@Composable
fun OpenSourceCreditsScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(title = "开源致谢", onBack = onBack)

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
            item {
                Text(
                    text = "Sondy 得益于以下优秀开源项目与字体的支持。点击任意条目可访问对应的开源项目主页。",
                    style = type.sub.copy(lineHeight = 21.sp),
                    color = colors.ink2,
                )
            }

            SondyOpenSourceCatalog.creditGroups.forEach { group ->
                item(key = "header_${group.category}") {
                    Text(
                        text = group.category,
                        style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink3,
                    )
                }
                items(group.items, key = { "${group.category}_${it.name}" }) { item ->
                    Surface(
                        onClick = { onOpenUrl(item.url) },
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = item.name,
                                        style = type.head.copy(fontSize = 15.sp),
                                        color = colors.ink,
                                    )
                                    SondyBadge(text = item.license, tone = BadgeTone.MUTED)
                                }
                                Text(
                                    text = item.role,
                                    style = type.caption.copy(lineHeight = 18.sp),
                                    color = colors.ink2,
                                )
                            }
                            SondyIcon(SondyIconName.Chevron, size = 16.dp, tint = colors.ink4)
                        }
                    }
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
                        SondyBadge(text = "更新：${document.effectiveDate}", tone = BadgeTone.OUTLINE)
                    }
                }
            }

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
                                text = "核心原则",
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
        }
    }
}
