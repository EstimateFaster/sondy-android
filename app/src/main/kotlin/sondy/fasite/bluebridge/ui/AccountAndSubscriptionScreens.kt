package sondy.fasite.bluebridge.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.network.MoneyFormatter
import sondy.fasite.bluebridge.network.ServerClock
import sondy.fasite.bluebridge.network.dto.*

@Composable
fun ProfileScreen(
    uiState: SondyUiState,
    serverClock: ServerClock,
    onOpenSubscription: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenRedeem: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenVoices: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val user = uiState.user
    val sub = uiState.subscription
    val plan = sub?.parsedPlan ?: PlanId.FREE
    val subStatus = sub?.parsedStatus ?: SubscriptionStatus.FREE

    val subSummary = when {
        plan == PlanId.FREE || subStatus == SubscriptionStatus.FREE -> "Free · 免费"
        subStatus == SubscriptionStatus.ACTIVE -> "${plan.displayName} · ${serverClock.formatDateCn(sub?.validUntil ?: sub?.periodEnd)}到期"
        subStatus == SubscriptionStatus.REVOKED -> "${plan.displayName} 已失效"
        else -> plan.displayName
    }

    val quotaSummary = when {
        uiState.quotaStale && uiState.quota == null -> "暂未同步"
        uiState.exhaustedQuotaWindows.size > 1 -> "${uiState.exhaustedQuotaWindows.size} 项额度已耗尽"
        uiState.exhaustedQuotaWindows.size == 1 -> "${uiState.exhaustedQuotaWindows.first().parsedKind.displayLabel}额度已耗尽"
        uiState.lowQuotaWindows.isNotEmpty() -> "${uiState.lowQuotaWindows.first().parsedKind.displayLabel}额度即将耗尽"
        uiState.quota != null -> "正常"
        else -> "点击查看"
    }

    val pendingOrderCount = uiState.orders.count { it.parsedStatus == AppOrderStatus.PENDING_PAYMENT }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = SondyDimens.PagePad,
            end = SondyDimens.PagePad,
            top = 14.dp,
            bottom = 116.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // User Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(colors.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!user?.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = user?.avatarUrl,
                            contentDescription = user?.githubLogin,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = (user?.githubLogin?.take(1) ?: "S").uppercase(),
                            fontFamily = type.serifFamily,
                            fontSize = 25.sp,
                            color = colors.accent,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = user?.githubLogin ?: "未登录",
                            fontFamily = type.serifFamily,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val tierBadgeTone = when (plan) {
                            PlanId.PRO -> BadgeTone.OCHRE
                            PlanId.PLUS -> BadgeTone.ACCENT
                            PlanId.GO -> BadgeTone.OK
                            PlanId.FREE, PlanId.UNKNOWN -> BadgeTone.MUTED
                        }
                        SondyBadge(
                            text = plan.displayName,
                            tone = tierBadgeTone,
                        )
                    }
                    Text(
                        text = if (user != null) "@${user.githubLogin}" else "",
                        style = type.caption,
                        color = colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onRefresh) {
                    SondyIcon(SondyIconName.Refresh, size = 18.dp, tint = colors.ink3)
                }
            }
        }

        if (uiState.isAccountBanned) {
            item { SondyOfflineBanner("当前账户已被限制访问，本地作品与音频仍可继续收听与导出") }
        } else if (uiState.isOffline) {
            item { SondyOfflineBanner("离线状态 · 权益与额度暂未刷新") }
        }

        // Group 1: Subscription & Quota
        item {
            Column {
                Text("订阅与额度", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = colors.line)
                SondyRow(
                    title = "订阅",
                    icon = SondyIconName.Star,
                    subtitle = subSummary,
                    subtitleColor = if (subStatus == SubscriptionStatus.REVOKED) colors.danger else null,
                    onClick = onOpenSubscription,
                )
                SondyRow(
                    title = "使用额度",
                    icon = SondyIconName.Timer,
                    subtitle = quotaSummary,
                    subtitleColor = if (uiState.exhaustedQuotaWindows.isNotEmpty()) colors.danger else null,
                    onClick = onOpenUsage,
                )
                SondyRow(title = "兑换码", icon = SondyIconName.Gift, onClick = onOpenRedeem)
                SondyRow(
                    title = "订单记录",
                    icon = SondyIconName.FileIcon,
                    subtitle = if (pendingOrderCount > 0) "有 $pendingOrderCount 笔待支付订单" else null,
                    subtitleColor = if (pendingOrderCount > 0) colors.warn else null,
                    onClick = onOpenOrders,
                )
            }
        }

        // Group 2: Creation & Voices
        item {
            Column {
                Text("创作与声音", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = colors.line)
                SondyRow(
                    title = "自定义模型",
                    icon = SondyIconName.Model,
                    onClick = onOpenModels,
                )
                SondyRow(
                    title = "精选音色",
                    icon = SondyIconName.Mic,
                    value = if (uiState.voices.isNotEmpty()) "${uiState.voices.size} 个" else null,
                    onClick = onOpenVoices,
                )
            }
        }

        // Group 3: App
        item {
            Column {
                Text("应用", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = colors.line)
                if (uiState.announcements.isNotEmpty()) {
                    SondyRow(
                        title = "公告通知",
                        icon = SondyIconName.Bell,
                        value = "${uiState.announcements.size} 条",
                        onClick = onOpenAnnouncements,
                    )
                }
                SondyRow(title = "设置", icon = SondyIconName.Settings, onClick = onOpenSettings)
            }
        }
    }
}

@Composable
fun SubscriptionCenterScreen(
    uiState: SondyUiState,
    serverClock: ServerClock,
    onBack: () -> Unit,
    onRefresh: () -> Unit = {},
    onOpenUsage: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenRedeem: () -> Unit = {},
    onStartCheckout: (SubscriptionActionType, PlanId) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val sub = uiState.subscription
    val plan = sub?.parsedPlan ?: PlanId.FREE
    val isActivePaid = plan != PlanId.FREE && sub?.parsedStatus == SubscriptionStatus.ACTIVE

    LaunchedEffect(Unit) {
        onRefresh()
    }

    val renewOffer = uiState.plans.firstOrNull { it.parsedAction == SubscriptionActionType.RENEW && it.parsedPlan == plan }
    val otherPlanOffers = uiState.plans.filter {
        it.parsedAction == SubscriptionActionType.PURCHASE
    }.sortedBy { it.parsedPlan.rank }

    // Default to recommended middle/second tier when multiple options exist
    var selectedOfferIdx by remember(otherPlanOffers.size) {
        mutableIntStateOf(if (otherPlanOffers.size >= 2) 1 else 0)
    }
    val safeOfferIdx = selectedOfferIdx.coerceIn(0, (otherPlanOffers.size - 1).coerceAtLeast(0))

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "订阅",
            onBack = onBack,
            trailing = {
                IconButton(onClick = onRefresh) {
                    SondyIcon(SondyIconName.Refresh, size = 18.dp, tint = colors.ink2)
                }
                TextButton(onClick = onOpenOrders) {
                    Text("订单", color = colors.ink2, fontSize = 13.sp)
                }
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = SondyDimens.PagePad,
                end = SondyDimens.PagePad,
                top = 12.dp,
                bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // Minimalist Tier Subscription Ticket (pure material & color differentiation)
            item {
                val priceLabel = if (plan == PlanId.FREE) {
                    ""
                } else {
                    renewOffer?.let { MoneyFormatter.formatMonthlyCny(it.monthlyPriceMinor) }
                        ?: when (plan) {
                            PlanId.GO -> "¥5 / 月"
                            PlanId.PLUS -> "¥15 / 月"
                            PlanId.PRO -> "¥25 / 月"
                            else -> ""
                        }
                }
                val expiryLabel = if (plan == PlanId.FREE) {
                    "免费使用"
                } else {
                    serverClock.formatDateCn(sub?.validUntil ?: sub?.periodEnd)
                }
                val canRenewCurrent = plan != PlanId.FREE && uiState.commerceEnabled && renewOffer != null
                SubscriptionTicketCard(
                    plan = plan,
                    isActive = if (plan == PlanId.FREE) true else isActivePaid,
                    expiryLabel = expiryLabel,
                    priceLabel = priceLabel,
                    canRenew = canRenewCurrent,
                    actionLabel = "续费",
                    footnoteText = if (plan == PlanId.FREE) "基础方案" else "单月周期",
                    onRenewClick = {
                        if (renewOffer != null) {
                            onStartCheckout(SubscriptionActionType.RENEW, renewOffer.parsedPlan)
                        }
                    },
                )
            }

            // Grok-inspired Minimalist Plan Selector & Full-Price Replacement Card
            if (uiState.commerceEnabled && otherPlanOffers.isNotEmpty()) {
                val activeOffer = otherPlanOffers[safeOfferIdx]
                val isReplacingCurrent = isActivePaid && activeOffer.parsedPlan != plan
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = if (!isActivePaid) "选择订阅方案" else "更换订阅方案",
                            style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.ink3,
                        )

                        // Spring-animated sliding pill tier selector (mirrors the bottom dock capsule)
                        if (otherPlanOffers.size > 1) {
                            SondySlidingSegmentedControl(
                                items = otherPlanOffers.map { SegmentedTabItem(label = it.parsedPlan.displayName) },
                                selectedIndex = safeOfferIdx,
                                onSelect = { selectedOfferIdx = it },
                                height = 46.dp,
                                activePillColor = colors.ink,
                                activeContentColor = colors.paper,
                                inactiveContentColor = colors.ink2,
                            )
                        }

                        GrokStylePlanDetailCard(
                            offer = activeOffer,
                            isReplacingCurrent = isReplacingCurrent,
                            onSelectAction = { onStartCheckout(SubscriptionActionType.PURCHASE, activeOffer.parsedPlan) },
                        )
                    }
                }
            } else if (!uiState.commerceEnabled) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "订阅购买暂未开放",
                                    style = type.sub.copy(fontWeight = FontWeight.Medium),
                                    color = colors.ink,
                                )
                                Text(
                                    text = "当前已生效的权益与本地功能均可正常使用",
                                    style = type.caption,
                                    color = colors.ink3,
                                )
                            }
                            IconButton(onClick = onRefresh) {
                                SondyIcon(SondyIconName.Refresh, size = 16.dp, tint = colors.ink3)
                            }
                        }
                    }
                }
            }

            // Minimalist Navigation Rows (Quota / Redeem / Orders)
            item {
                Column {
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "使用额度",
                        icon = SondyIconName.Timer,
                        onClick = onOpenUsage,
                    )
                    SondyRow(
                        title = "兑换码",
                        icon = SondyIconName.Gift,
                        onClick = onOpenRedeem,
                    )
                    SondyRow(
                        title = "订单记录",
                        icon = SondyIconName.FileIcon,
                        onClick = onOpenOrders,
                    )
                }
            }
        }
    }
}

@Composable
private fun GrokStylePlanDetailCard(
    offer: PlanOfferDto,
    isReplacingCurrent: Boolean = false,
    onSelectAction: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val tier = offer.parsedPlan

    val perks = buildList {
        when (tier) {
            PlanId.PRO -> add("最高档位五小时 / 每周 / 每月使用额度")
            PlanId.PLUS -> add("进阶充裕的五小时 / 每周 / 每月使用额度")
            else -> add("更充裕的五小时 / 每周 / 每月使用额度")
        }
        if (offer.entitlementSummary.builtinLlm || offer.entitlementSummary.builtinTts) {
            add("内置语音合成与全部精选音色")
        }
        if (offer.entitlementSummary.canUseCustomModels) {
            add("支持接入自定义语言与语音模型")
        }
        add("单月有效，无自动续费扣款")
    }

    val ctaText = when {
        offer.parsedAction == SubscriptionActionType.RENEW -> "续费 ${tier.displayName}"
        isReplacingCurrent -> "更换为 ${tier.displayName}"
        else -> "开通 ${tier.displayName}"
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line2),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = tier.displayName,
                    fontFamily = type.serifFamily,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = MoneyFormatter.formatMinorCny(offer.monthlyPriceMinor),
                        fontFamily = type.serifFamily,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.ink,
                    )
                    Text(
                        text = " / 月",
                        style = type.caption,
                        color = colors.ink3,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }

            HorizontalDivider(color = colors.line)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                perks.forEach { perk ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SondyIcon(SondyIconName.Check, size = 15.dp, tint = colors.accent)
                        Text(
                            text = perk,
                            style = type.sub,
                            color = colors.ink2,
                        )
                    }
                }
            }

            if (isReplacingCurrent) {
                Text(
                    text = "按目标方案原价购买，支付成功后立即替代当前订阅并开启全新单月周期。",
                    style = type.caption,
                    color = colors.ink3,
                )
            }

            SondyButton(
                text = ctaText,
                style = ButtonStyle.PRIMARY,
                height = 50.dp,
                onClick = onSelectAction,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private enum class PaymentMethodOption(
    val label: String,
    val subtitle: String,
    val available: Boolean,
) {
    WECHAT("微信支付", "即将支持", false),
    ALIPAY("支付宝", "即将支持", false),
    UNIONPAY("云闪付", "即将支持", false),
    REDEMPTION("兑换码", "输入兑换码立即生效", true),
}

private fun sanitizeRedemptionInput(raw: String): String {
    val normalized = raw
        .replace(Regex("[\\u200B-\\u200D\\uFEFF\\s]"), "")
        .replace(Regex("[–—−‐‑‒﹣－]"), "-")
        .uppercase()
    val tokenMatch = Regex("SONDY-[A-Z0-9-]{6,}").find(normalized)
    val candidate = tokenMatch?.value ?: normalized
    return candidate.filter { it.isLetterOrDigit() || it == '-' }
}

@Composable
private fun PaymentBrandIcon(
    method: PaymentMethodOption,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    when (method) {
        PaymentMethodOption.WECHAT -> {
            Box(
                modifier = modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF07C160)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(22.dp)) {
                    val w = size.width
                    val h = size.height
                    // Back (larger) chat bubble
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(w * 0.06f, h * 0.12f),
                        size = Size(w * 0.64f, h * 0.52f),
                    )
                    // Front (smaller) chat bubble with subtle outline separation
                    drawOval(
                        color = Color(0xFF07C160),
                        topLeft = Offset(w * 0.34f, h * 0.36f),
                        size = Size(w * 0.62f, h * 0.50f),
                    )
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(w * 0.38f, h * 0.40f),
                        size = Size(w * 0.54f, h * 0.43f),
                    )
                    // Back bubble eyes
                    drawCircle(color = Color(0xFF07C160), radius = w * 0.048f, center = Offset(w * 0.28f, h * 0.33f))
                    drawCircle(color = Color(0xFF07C160), radius = w * 0.048f, center = Offset(w * 0.48f, h * 0.33f))
                    // Front bubble eyes
                    drawCircle(color = Color(0xFF07C160), radius = w * 0.04f, center = Offset(w * 0.56f, h * 0.58f))
                    drawCircle(color = Color(0xFF07C160), radius = w * 0.04f, center = Offset(w * 0.74f, h * 0.58f))
                }
            }
        }

        PaymentMethodOption.ALIPAY -> {
            Box(
                modifier = modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1677FF)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(21.dp)) {
                    val w = size.width
                    val h = size.height
                    val sw = w * 0.115f
                    val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    // Top horizontal stroke + center vertical stem
                    drawLine(Color.White, Offset(w * 0.22f, h * 0.25f), Offset(w * 0.78f, h * 0.25f), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(w * 0.50f, h * 0.12f), Offset(w * 0.50f, h * 0.42f), strokeWidth = sw, cap = StrokeCap.Round)
                    // Secondary horizontal bar
                    drawLine(Color.White, Offset(w * 0.26f, h * 0.44f), Offset(w * 0.74f, h * 0.44f), strokeWidth = sw, cap = StrokeCap.Round)
                    // Signature sweeping curve of Alipay emblem
                    val sweep = Path().apply {
                        moveTo(w * 0.68f, h * 0.45f)
                        cubicTo(w * 0.58f, h * 0.72f, w * 0.30f, h * 0.86f, w * 0.18f, h * 0.72f)
                        cubicTo(w * 0.12f, h * 0.62f, w * 0.24f, h * 0.52f, w * 0.46f, h * 0.62f)
                        lineTo(w * 0.86f, h * 0.78f)
                    }
                    drawPath(sweep, color = Color.White, style = st)
                }
            }
        }

        PaymentMethodOption.UNIONPAY -> {
            Box(
                modifier = modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (colors.isDark) Color(0xFF2B2722) else Color.White)
                    .border(1.dp, colors.line, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(width = 24.dp, height = 16.dp)) {
                    val w = size.width
                    val h = size.height
                    val slant = w * 0.14f
                    val segW = w * 0.34f
                    // Red card band
                    val p1 = Path().apply {
                        moveTo(slant, 0f)
                        lineTo(slant + segW, 0f)
                        lineTo(segW, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(p1, Color(0xFFE60012))
                    // Navy card band
                    val x2 = w * 0.28f
                    val p2 = Path().apply {
                        moveTo(x2 + slant, 0f)
                        lineTo(x2 + slant + segW, 0f)
                        lineTo(x2 + segW, h)
                        lineTo(x2, h)
                        close()
                    }
                    drawPath(p2, Color(0xFF00447C))
                    // Teal card band
                    val x3 = w * 0.56f
                    val p3 = Path().apply {
                        moveTo(x3 + slant, 0f)
                        lineTo(w, 0f)
                        lineTo(w - slant, h)
                        lineTo(x3, h)
                        close()
                    }
                    drawPath(p3, Color(0xFF007B84))
                }
            }
        }

        PaymentMethodOption.REDEMPTION -> {
            Box(
                modifier = modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                SondyIcon(
                    SondyIconName.Gift,
                    size = 18.dp,
                    tint = colors.accent,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    uiState: SondyUiState,
    serverClock: ServerClock,
    onBack: () -> Unit,
    onRetryQuote: () -> Unit,
    onSubmitRedemption: (String, (OrderDto) -> Unit) -> Unit,
    onRefreshOrderStatus: ((OrderDto) -> Unit) -> Unit = {},
    onDone: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val clipboard = LocalClipboardManager.current
    val session = uiState.checkout
    val currentSub = uiState.subscription
    val currentPlan = currentSub?.parsedPlan ?: PlanId.FREE
    val isActivePaid = currentPlan != PlanId.FREE && currentSub?.parsedStatus == SubscriptionStatus.ACTIVE

    var selectedMethod by remember { mutableStateOf(PaymentMethodOption.REDEMPTION) }
    var methodHint by remember { mutableStateOf<String?>(null) }
    var redemptionCode by remember(session?.order?.orderId, session?.quote?.quoteId) { mutableStateOf("") }
    var showRedeemSheet by remember(session?.order?.orderId, session?.quote?.quoteId) { mutableStateOf(false) }
    var completedOrder by remember { mutableStateOf<OrderDto?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = if (completedOrder != null) "订阅已生效" else "确认支付",
            onBack = onBack,
        )

        if (completedOrder != null) {
            val ord = completedOrder!!
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = SondyDimens.PagePad, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier.size(26.dp).clip(CircleShape).background(colors.okSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        SondyIcon(SondyIconName.Check, size = 14.dp, tint = colors.ok)
                    }
                    Text(
                        text = when (ord.parsedAction) {
                            SubscriptionActionType.RENEW -> "续费成功"
                            else -> "订阅已生效"
                        },
                        style = type.sub.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ok,
                    )
                }
                SubscriptionTicketCard(
                    plan = ord.parsedTargetPlan,
                    isActive = true,
                    expiryLabel = serverClock.formatDateCn(uiState.subscription?.validUntil ?: uiState.subscription?.periodEnd),
                    priceLabel = MoneyFormatter.formatMinorCny(ord.amountMinor),
                    canRenew = false,
                    footnoteText = "单月周期",
                    onRenewClick = {},
                )
                SondyButton(
                    text = "完成",
                    style = ButtonStyle.PRIMARY,
                    height = 52.dp,
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                )
            }
            return
        }

        if (session == null) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyButton(text = "返回", style = ButtonStyle.GHOST, onClick = onBack)
            }
            return
        }

        if (session.loadingQuote) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
                    Text("正在确认价格…", style = type.caption, color = colors.ink3)
                }
            }
            return
        }

        val quote = session.quote
        val existingOrder = session.order
        val orderNeedsPolling = existingOrder != null && (
            existingOrder.parsedStatus == AppOrderStatus.PAYMENT_VERIFYING ||
                existingOrder.parsedStatus == AppOrderStatus.PAID_PENDING_FULFILLMENT ||
                existingOrder.parsedStatus == AppOrderStatus.FULFILLMENT_ERROR
            )
        val quoteExpired = quote != null && existingOrder == null &&
            (session.quoteNeedsRefresh || serverClock.isExpired(quote.expiresAt))
        val isReplacing = session.action == SubscriptionActionType.PURCHASE && isActivePaid && session.targetPlan != currentPlan
        val actionTitle = when {
            session.action == SubscriptionActionType.RENEW -> "续费 ${session.targetPlan.displayName}"
            isReplacing -> "更换为 ${session.targetPlan.displayName}"
            else -> "开通 ${session.targetPlan.displayName}"
        }
        val amountMinor = quote?.amountMinor ?: existingOrder?.amountMinor

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SondyDimens.PagePad, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Centered Clean Price Summary Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.paper2,
                    ) {
                        Text(
                            text = actionTitle,
                            style = type.caption.copy(fontWeight = FontWeight.Medium),
                            color = colors.ink2,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                    if (amountMinor != null) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = MoneyFormatter.formatMinorCny(amountMinor),
                                fontFamily = type.serifFamily,
                                fontSize = 44.sp,
                                lineHeight = 46.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.ink,
                            )
                            Text(
                                text = "/ 月",
                                style = type.caption,
                                color = colors.ink3,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }
                    if (quote != null) {
                        Text(
                            text = "${serverClock.formatDateCn(quote.periodStart)} – ${serverClock.formatDateCn(quote.periodEnd)}",
                            style = type.caption.copy(fontFeatureSettings = "tnum"),
                            color = colors.ink3,
                        )
                    }
                    if (isReplacing) {
                        Spacer(Modifier.height(2.dp))
                        HorizontalDivider(color = colors.line)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "按原价购买，支付成功后立即替代当前订阅并开启全新单月周期",
                            style = type.caption,
                            color = colors.ink3,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            // Payment Channel List: WeChat Pay, Alipay, UnionPay, Redemption Code
            if ((quote != null || existingOrder != null) && !orderNeedsPolling && !quoteExpired) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "选择支付方式",
                        style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink3,
                    )
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            PaymentMethodOption.entries.forEachIndexed { idx, method ->
                                val selected = selectedMethod == method
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (method.available) {
                                                selectedMethod = method
                                                methodHint = null
                                            } else {
                                                methodHint = "${method.label}即将开放，当前可选择兑换码完成支付"
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                                ) {
                                    PaymentBrandIcon(method = method)
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = method.label,
                                            style = type.sub.copy(fontWeight = FontWeight.Medium, fontSize = 14.5.sp),
                                            color = if (method.available) colors.ink else colors.ink3,
                                        )
                                        Text(
                                            text = method.subtitle,
                                            style = type.caption,
                                            color = if (method.available) colors.ink3 else colors.ink4,
                                        )
                                    }
                                    if (method.available) {
                                        Box(
                                            modifier = Modifier
                                                .size(21.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) colors.ink else Color.Transparent)
                                                .border(
                                                    width = 1.5.dp,
                                                    color = if (selected) colors.ink else colors.line2,
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (selected) {
                                                SondyIcon(SondyIconName.Check, size = 12.dp, tint = colors.paper)
                                            }
                                        }
                                    }
                                }
                                if (idx < PaymentMethodOption.entries.lastIndex) {
                                    HorizontalDivider(color = colors.line, modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }

                    if (methodHint != null) {
                        Text(
                            text = methodHint!!,
                            style = type.caption,
                            color = colors.ink3,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            if (existingOrder != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.paper2,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        KvLine("订单号", existingOrder.orderId, colors.ink3, colors.ink2)
                        HorizontalDivider(color = colors.line)
                        KvLine("订单状态", existingOrder.parsedStatus.displayLabel, colors.ink3, colors.ink)
                    }
                }
            }

            if (session.errorMessage != null && !showRedeemSheet) {
                Surface(shape = RoundedCornerShape(14.dp), color = colors.dangerSoft) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SondyIcon(SondyIconName.Alert, size = 16.dp, tint = colors.danger)
                        Text(session.errorMessage, style = type.caption, color = colors.danger)
                    }
                }
            }
        }

        // Clean Pinned Bottom Pay Bar
        Surface(
            color = colors.paper,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = SondyDimens.PagePad, vertical = 14.dp),
            ) {
                if ((quote == null && existingOrder == null) || quoteExpired || session.quoteNeedsRefresh) {
                    SondyButton(
                        text = "重新确认价格",
                        icon = SondyIconName.Refresh,
                        style = ButtonStyle.PRIMARY,
                        height = 52.dp,
                        onClick = onRetryQuote,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (orderNeedsPolling) {
                    SondyButton(
                        text = if (session.refreshingOrder) "正在查询…" else "刷新状态",
                        style = ButtonStyle.PRIMARY,
                        loading = session.refreshingOrder,
                        height = 52.dp,
                        onClick = {
                            onRefreshOrderStatus { ord ->
                                completedOrder = ord
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    val payLabel = buildString {
                        append("立即支付")
                        if (amountMinor != null) {
                            append(" · ")
                            append(MoneyFormatter.formatMinorCny(amountMinor))
                        }
                    }
                    SondyButton(
                        text = if (session.submittingPayment) "正在确认支付…" else payLabel,
                        style = ButtonStyle.PRIMARY,
                        loading = session.submittingPayment,
                        enabled = selectedMethod.available && !session.submittingPayment,
                        height = 52.dp,
                        onClick = {
                            if (selectedMethod == PaymentMethodOption.REDEMPTION) {
                                showRedeemSheet = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    // Redemption Code Entry Bottom Sheet (only revealed when user chooses to pay with a redemption code)
    if (showRedeemSheet && session != null && completedOrder == null) {
        val sheetAmount = session.quote?.amountMinor ?: session.order?.amountMinor
        ModalBottomSheet(
            onDismissRequest = { if (!session.submittingPayment) showRedeemSheet = false },
            containerColor = colors.surface2,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "输入兑换码",
                            fontFamily = type.serifFamily,
                            fontSize = 22.sp,
                            color = colors.ink,
                        )
                        if (sheetAmount != null) {
                            Text(
                                text = "${session.targetPlan.displayName} · ${MoneyFormatter.formatMinorCny(sheetAmount)}",
                                style = type.caption,
                                color = colors.ink3,
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            val pasted = sanitizeRedemptionInput(clipboard.getText()?.text.orEmpty())
                            if (pasted.isNotEmpty()) redemptionCode = pasted
                        },
                        shape = CircleShape,
                        color = colors.accentSoft,
                    ) {
                        Text(
                            text = "粘贴",
                            style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = redemptionCode,
                    onValueChange = { raw -> redemptionCode = sanitizeRedemptionInput(raw) },
                    placeholder = {
                        Text(
                            text = "SONDY-XXXX-XXXX",
                            style = type.mono.copy(
                                fontSize = 15.sp,
                                letterSpacing = 1.4.sp,
                                textAlign = TextAlign.Center,
                            ),
                            color = colors.ink4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    textStyle = type.mono.copy(
                        fontSize = 15.5.sp,
                        letterSpacing = 1.4.sp,
                        textAlign = TextAlign.Center,
                        color = colors.ink,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (session.errorMessage != null) {
                    Surface(shape = RoundedCornerShape(12.dp), color = colors.dangerSoft) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SondyIcon(SondyIconName.Alert, size = 15.dp, tint = colors.danger)
                            Text(session.errorMessage, style = type.caption, color = colors.danger)
                        }
                    }
                }

                SondyButton(
                    text = if (session.submittingPayment) "正在验证兑换码…" else "确认支付",
                    style = ButtonStyle.PRIMARY,
                    loading = session.submittingPayment,
                    enabled = redemptionCode.trim().length >= 8 && !session.submittingPayment,
                    height = 50.dp,
                    onClick = {
                        onSubmitRedemption(redemptionCode) { ord ->
                            showRedeemSheet = false
                            completedOrder = ord
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun KvLine(label: String, value: String, labelColor: androidx.compose.ui.graphics.Color, valueColor: androidx.compose.ui.graphics.Color) {
    val type = SondyTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = type.sub, color = labelColor)
        Text(value, style = type.sub.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"), color = valueColor)
    }
}

@Composable
fun UsageQuotaScreen(
    uiState: SondyUiState,
    serverClock: ServerClock,
    onBack: () -> Unit,
    onOpenSubscription: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val sub = uiState.subscription
    val plan = sub?.parsedPlan ?: uiState.quota?.parsedPlan ?: PlanId.FREE

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "使用额度",
            onBack = onBack,
            trailing = {
                IconButton(onClick = onRefresh) {
                    SondyIcon(SondyIconName.Refresh, size = 18.dp, tint = colors.ink2)
                }
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("当前计划", style = type.label, color = colors.ink3)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(plan.displayName, fontFamily = type.serifFamily, fontSize = 36.sp, color = colors.ink)
                        SondyButton(text = "订阅管理", style = ButtonStyle.SOFT, height = 38.dp, onClick = onOpenSubscription)
                    }
                    Text(
                        text = if (plan == PlanId.FREE) "免费" else "${serverClock.formatDateCn(sub?.validUntil ?: sub?.periodEnd)}到期",
                        style = type.caption,
                        color = colors.ink3,
                    )
                }
            }

            if (uiState.quotaStale) {
                item { SondyOfflineBanner("额度数据暂未更新，联网后请点击右上角刷新") }
            }

            val windows = uiState.quota?.windows.orEmpty()
            if (windows.isEmpty()) {
                item {
                    SondyEmptyState(
                        title = "暂无额度数据",
                        body = "请确保网络畅通并刷新以同步最新使用额度。",
                    ) {
                        SondyButton(text = "刷新", style = ButtonStyle.GHOST, onClick = onRefresh)
                    }
                }
            } else {
                items(windows, key = { it.kind }) { win ->
                    val rem = win.remainingIntPercent
                    val animatedRem by animateIntAsState(
                        targetValue = rem,
                        animationSpec = tween(320, easing = SondyMotion.Emphasized),
                        label = "quotaPct",
                    )
                    val animatedFill by animateFloatAsState(
                        targetValue = (rem / 100f).coerceIn(0f, 1f),
                        animationSpec = SondyMotion.snappySpring(),
                        label = "quotaFill",
                    )
                    val isBlocked = win.blocked || rem <= 0
                    val isLow = !isBlocked && rem <= 20
                    val barColor = when {
                        isBlocked -> colors.danger
                        isLow -> colors.warn
                        else -> colors.accent
                    }
                    val (badgeText, badgeTone) = when {
                        isBlocked -> "已耗尽" to BadgeTone.DANGER
                        isLow -> "即将耗尽" to BadgeTone.OCHRE
                        else -> "正常" to BadgeTone.MUTED
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(win.parsedKind.displayLabel, style = type.sub.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
                            SondyBadge(text = badgeText, tone = badgeTone)
                        }
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "$animatedRem",
                                fontFamily = type.serifFamily,
                                fontSize = 38.sp,
                                lineHeight = 40.sp,
                                color = if (isBlocked || isLow) barColor else colors.ink,
                            )
                            Text(
                                text = "% 剩余",
                                style = type.caption,
                                color = colors.ink3,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.paper2),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedFill)
                                    .fillMaxHeight()
                                    .background(barColor),
                            )
                        }
                        val recoveryIso = win.eligibleAt ?: win.nextRecoveryAt ?: win.windowEnd.takeIf { it.isNotBlank() }
                        val footerText = if (win.parsedKind == QuotaWindowKind.ROLLING_5H && win.eligibleAt != null) {
                            "预计 ${serverClock.formatResetLabel(win.eligibleAt)} 可继续 · 下次部分恢复 ${serverClock.formatResetLabel(win.nextRecoveryAt)}"
                        } else if (recoveryIso != null) {
                            "${serverClock.formatResetLabel(recoveryIso)} 重置"
                        } else {
                            "恢复时间未知"
                        }
                        Text(footerText, style = type.caption, color = colors.ink3)
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = colors.line)
                    }
                }
            }
        }
    }
}

@Composable
fun RedeemEntryScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit = {},
    onOpenSubscription: () -> Unit,
    onStartCheckout: (SubscriptionActionType, PlanId) -> Unit = { _, _ -> },
    onOpenOrderCheckout: (OrderDto) -> Unit,
    onCancelOrder: (String) -> Unit = {},
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val currentSub = uiState.subscription
    val currentPlan = currentSub?.parsedPlan ?: PlanId.FREE
    val isActivePaid = currentPlan != PlanId.FREE && currentSub?.parsedStatus == SubscriptionStatus.ACTIVE
    val pendingOrders = uiState.orders.filter { it.parsedStatus == AppOrderStatus.PENDING_PAYMENT }
    val offers = uiState.plans.filter {
        it.parsedAction == SubscriptionActionType.RENEW || it.parsedAction == SubscriptionActionType.PURCHASE
    }.sortedWith(
        compareBy<PlanOfferDto> {
            when (it.parsedAction) {
                SubscriptionActionType.RENEW -> 0
                else -> 1
            }
        }.thenBy { it.parsedPlan.rank },
    )

    LaunchedEffect(Unit) {
        onRefresh()
    }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "兑换码",
            onBack = onBack,
            trailing = {
                IconButton(onClick = onRefresh) {
                    SondyIcon(SondyIconName.Refresh, size = 18.dp, tint = colors.ink2)
                }
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Text(
                    text = "选择对应订阅方案或继续未支付订单，在支付页输入兑换码即可完成。",
                    style = type.sub,
                    color = colors.ink2,
                )
            }

            if (pendingOrders.isNotEmpty()) {
                item {
                    Text("待支付订单", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                }
                items(pendingOrders, key = { it.orderId }) { ord ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${ord.parsedAction.displayLabel} · ${ord.parsedTargetPlan.displayName}",
                                        style = type.head.copy(fontSize = 15.sp),
                                        color = colors.ink,
                                    )
                                    Text(
                                        MoneyFormatter.formatMinorCny(ord.amountMinor),
                                        style = type.caption,
                                        color = colors.ink3,
                                    )
                                }
                                SondyBadge("待支付", BadgeTone.OCHRE)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SondyButton(
                                    text = "去支付",
                                    style = ButtonStyle.PRIMARY,
                                    height = 36.dp,
                                    onClick = { onOpenOrderCheckout(ord) },
                                )
                                SondyButton(
                                    text = "取消",
                                    style = ButtonStyle.GHOST,
                                    height = 36.dp,
                                    onClick = { onCancelOrder(ord.orderId) },
                                )
                            }
                        }
                    }
                }
            }

            if (!uiState.commerceEnabled) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "兑换功能暂未开放，请稍后再试。",
                                style = type.sub,
                                color = colors.ink2,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onRefresh) {
                                SondyIcon(SondyIconName.Refresh, size = 16.dp, tint = colors.ink3)
                            }
                        }
                    }
                }
            } else if (offers.isNotEmpty()) {
                item {
                    Column {
                        Text("可用方案", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = colors.line)
                        offers.forEach { offer ->
                            val actionLabel = when {
                                offer.parsedAction == SubscriptionActionType.RENEW -> "续费"
                                isActivePaid && offer.parsedPlan != currentPlan -> "更换方案"
                                else -> "开通"
                            }
                            SondyRow(
                                title = "${offer.parsedPlan.displayName} · $actionLabel",
                                value = MoneyFormatter.formatMonthlyCny(offer.monthlyPriceMinor),
                                onClick = { onStartCheckout(offer.parsedAction, offer.parsedPlan) },
                            )
                        }
                    }
                }
            } else {
                item {
                    SondyButton(
                        text = "前往订阅页",
                        style = ButtonStyle.PRIMARY,
                        onClick = onOpenSubscription,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
fun OrdersHistoryScreen(
    uiState: SondyUiState,
    serverClock: ServerClock,
    onBack: () -> Unit,
    onRefresh: () -> Unit = {},
    onLoadMore: () -> Unit,
    onResumeOrder: (OrderDto) -> Unit,
    onRefreshOrder: (String) -> Unit = {},
    onCancelOrder: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "订单记录",
            onBack = onBack,
            trailing = {
                IconButton(onClick = onRefresh) {
                    SondyIcon(SondyIconName.Refresh, size = 18.dp, tint = colors.ink2)
                }
            },
        )
        if (uiState.orders.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyEmptyState(title = "暂无订单", body = "订阅购买、续费或更换方案记录会显示在这里。")
            }
            return
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(uiState.orders, key = { it.orderId }) { ord ->
                val status = ord.parsedStatus
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${ord.parsedAction.displayLabel} · ${ord.parsedTargetPlan.displayName}",
                                style = type.head.copy(fontSize = 15.5.sp),
                                color = colors.ink,
                            )
                            val tone = when (status) {
                                AppOrderStatus.COMPLETED -> BadgeTone.OK
                                AppOrderStatus.PENDING_PAYMENT -> BadgeTone.OCHRE
                                AppOrderStatus.FULFILLMENT_ERROR -> BadgeTone.DANGER
                                else -> BadgeTone.MUTED
                            }
                            SondyBadge(status.displayLabel, tone)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(serverClock.formatDateCn(ord.createdAt), style = type.caption, color = colors.ink3)
                            Text(MoneyFormatter.formatMinorCny(ord.amountMinor), style = type.mono, color = colors.ink)
                        }
                        if (status == AppOrderStatus.PENDING_PAYMENT) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SondyButton(text = "去支付", style = ButtonStyle.ACCENT, height = 36.dp, onClick = { onResumeOrder(ord) })
                                SondyButton(text = "取消订单", style = ButtonStyle.GHOST, height = 36.dp, onClick = { onCancelOrder(ord.orderId) })
                            }
                        } else if (status == AppOrderStatus.PAYMENT_VERIFYING ||
                            status == AppOrderStatus.PAID_PENDING_FULFILLMENT ||
                            status == AppOrderStatus.FULFILLMENT_ERROR
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SondyButton(text = "刷新状态", style = ButtonStyle.GHOST, height = 36.dp, onClick = { onRefreshOrder(ord.orderId) })
                            }
                        }
                    }
                }
            }
            if (!uiState.ordersNextCursor.isNullOrBlank()) {
                item {
                    SondyButton(text = "加载更多", style = ButtonStyle.GHOST, onClick = onLoadMore, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
