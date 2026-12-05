package sondy.fasite.bluebridge.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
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

    val llmName = uiState.modelProfiles.firstOrNull { it.kind == "LLM" && it.selected }?.name ?: "DeepSeek"
    val ttsName = uiState.modelProfiles.firstOrNull { it.kind == "TTS" && it.selected }?.name ?: "Fish Audio"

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
                SondyRow(title = "兑换凭证", icon = SondyIconName.Gift, onClick = onOpenRedeem)
                SondyRow(title = "订单记录", icon = SondyIconName.FileIcon, onClick = onOpenOrders)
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
                    subtitle = if (uiState.canCustomModels) "LLM $llmName · TTS $ttsName" else "Go 及以上有效订阅可用",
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
    val upgradeOrBuyOffers = uiState.plans.filter {
        it.parsedAction == SubscriptionActionType.PURCHASE || it.parsedAction == SubscriptionActionType.UPGRADE
    }.sortedBy { it.parsedPlan.rank }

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
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Tier-specific collectible Subscription Ticket (Free / Go / Plus / Pro)
            item {
                val priceLabel = if (plan == PlanId.FREE) {
                    "¥0 / 月"
                } else {
                    renewOffer?.let { MoneyFormatter.formatMonthlyCny(it.monthlyPriceMinor) }
                        ?: when (plan) {
                            PlanId.GO -> "¥5 / 月"
                            PlanId.PLUS -> "¥15 / 月"
                            PlanId.PRO -> "¥25 / 月"
                            else -> "—"
                        }
                }
                val expiryLabel = if (plan == PlanId.FREE) {
                    "内置基础额度 · 长期有效"
                } else {
                    serverClock.formatDateCn(sub?.validUntil ?: sub?.periodEnd)
                }
                val firstBuyOffer = if (plan == PlanId.FREE) upgradeOrBuyOffers.firstOrNull() else null
                SubscriptionTicketCard(
                    plan = plan,
                    isActive = if (plan == PlanId.FREE) true else isActivePaid,
                    expiryLabel = expiryLabel,
                    priceLabel = priceLabel,
                    canRenew = if (plan == PlanId.FREE) {
                        uiState.commerceEnabled && firstBuyOffer != null
                    } else {
                        uiState.commerceEnabled && renewOffer != null
                    },
                    actionLabel = if (plan == PlanId.FREE) "升级档位" else "续费 1 个月",
                    footnoteText = if (plan == PlanId.FREE) "基础免费" else "单月周期 · 兑换码核销",
                    onRenewClick = {
                        if (plan == PlanId.FREE && firstBuyOffer != null) {
                            onStartCheckout(firstBuyOffer.parsedAction, firstBuyOffer.parsedPlan)
                        } else if (renewOffer != null) {
                            onStartCheckout(SubscriptionActionType.RENEW, renewOffer.parsedPlan)
                        }
                    },
                )
            }

            // Usage Quota + Redeem Entry Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier
                            .weight(1f)
                            .sondyBouncyClick { onOpenUsage() },
                    ) {
                        Row(
                            modifier = Modifier.padding(13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier.size(32.dp).clip(CircleShape).background(colors.paper2),
                                contentAlignment = Alignment.Center,
                            ) {
                                SondyIcon(SondyIconName.Timer, size = 16.dp, tint = colors.ink2)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("使用额度", style = type.head.copy(fontSize = 14.sp), color = colors.ink, maxLines = 1)
                                Text("三段独立周期", style = type.caption.copy(fontSize = 11.sp), color = colors.ink3, maxLines = 1)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier
                            .weight(1f)
                            .sondyBouncyClick { onOpenRedeem() },
                    ) {
                        Row(
                            modifier = Modifier.padding(13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier.size(32.dp).clip(CircleShape).background(colors.accentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                SondyIcon(SondyIconName.Gift, size = 16.dp, tint = colors.accent)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("兑换凭证", style = type.head.copy(fontSize = 14.sp), color = colors.ink, maxLines = 1)
                                Text("使用兑换码", style = type.caption.copy(fontSize = 11.sp), color = colors.ink3, maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (!uiState.commerceEnabled) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.paper2,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SondyIcon(SondyIconName.Info, size = 17.dp, tint = colors.ink2)
                                Text(
                                    text = "服务端当前暂未开放商业购买开关（commerceEnabled = false），开启后即可通过兑换码实时开通、续费或补差价升级。",
                                    style = type.caption.copy(lineHeight = 18.sp),
                                    color = colors.ink2,
                                )
                            }
                            SondyButton(
                                text = "刷新云端状态",
                                icon = SondyIconName.Refresh,
                                style = ButtonStyle.GHOST,
                                height = 38.dp,
                                onClick = onRefresh,
                            )
                        }
                    }
                }
            } else if (upgradeOrBuyOffers.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (plan == PlanId.FREE) "可选订阅方案" else "补差价升级方案",
                            style = type.sub.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.ink,
                        )
                        Text(
                            text = if (plan == PlanId.FREE) {
                                "所有方案统一通过兑换凭证实时核销，单月周期，无自动扣款。"
                            } else {
                                "按当前周期剩余天数补差价升级，立即提升额度与权益，不延长到期日。"
                            },
                            style = type.caption,
                            color = colors.ink3,
                        )
                    }
                }
                items(upgradeOrBuyOffers, key = { "${it.action}_${it.plan}" }) { offer ->
                    PlanOfferTierCard(
                        offer = offer,
                        onClick = { onStartCheckout(offer.parsedAction, offer.parsedPlan) },
                    )
                }
            } else {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SondyIcon(SondyIconName.Check, size = 17.dp, tint = colors.ok)
                            Text(
                                text = "你当前已处于最高可用档位或暂无更多可升级方案，可在上方通行证直接续费。",
                                style = type.caption,
                                color = colors.ink2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanOfferTierCard(
    offer: PlanOfferDto,
    onClick: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val tier = offer.parsedPlan
    val (tierAccent, tierSoft, tierTag) = when (tier) {
        PlanId.GO -> Triple(Color(0xFF286B52), Color(0x18286B52), "松墨苍绿 · 轻量畅听")
        PlanId.PLUS -> Triple(Color(0xFFA65233), Color(0x1AA65233), "暖陶赭金 · 进阶创作")
        PlanId.PRO -> Triple(Color(0xFF9B7634), Color(0x1E9B7634), "黑曜曜金 · 旗舰高配")
        PlanId.FREE, PlanId.UNKNOWN -> Triple(colors.ink2, colors.paper2, "基础免费")
    }
    val ctaLabel = when (offer.parsedAction) {
        SubscriptionActionType.UPGRADE -> "补差价升级"
        SubscriptionActionType.RENEW -> "立即续费"
        else -> "兑换开通"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, tierAccent.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .sondyBouncyClick(pressedScale = 0.975f) { onClick() },
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = tierTag,
                        style = type.caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                        color = tierAccent,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = tier.displayName,
                            fontFamily = type.serifFamily,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                        )
                        Text(
                            text = MoneyFormatter.formatMonthlyCny(offer.monthlyPriceMinor),
                            style = type.mono.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            color = colors.ink2,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = tierAccent,
                ) {
                    Text(
                        text = ctaLabel,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFFFBF4),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp),
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (offer.entitlementSummary.builtinLlm || offer.entitlementSummary.builtinTts) {
                    Surface(shape = CircleShape, color = tierSoft) {
                        Text(
                            text = "更高内置额度",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = tierAccent,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
                if (offer.entitlementSummary.canUseCustomModels) {
                    Surface(shape = CircleShape, color = tierSoft) {
                        Text(
                            text = "自定义 LLM / TTS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = tierAccent,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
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
    var redemptionCode by remember(session?.order?.orderId, session?.quote?.quoteId) { mutableStateOf("") }
    var completedOrder by remember { mutableStateOf<OrderDto?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = if (completedOrder != null) "订阅已生效" else "兑换码核销支付",
            onBack = onBack,
        )

        if (completedOrder != null) {
            val ord = completedOrder!!
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = SondyDimens.PagePad, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier.size(28.dp).clip(CircleShape).background(colors.okSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        SondyIcon(SondyIconName.Check, size = 15.dp, tint = colors.ok)
                    }
                    Text(
                        text = when (ord.parsedAction) {
                            SubscriptionActionType.RENEW -> "续费已完成 · 新周期已入账"
                            SubscriptionActionType.UPGRADE -> "升级已生效 · 权益与额度已即时提升"
                            else -> "订阅已开通 · 欢迎体验完整权益"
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
                    footnoteText = "订单号 ${ord.orderId}",
                    onRenewClick = {},
                )
                SondyButton(
                    text = "完成并返回",
                    style = ButtonStyle.ACCENT,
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
                    CircularProgressIndicator(color = colors.accent)
                    Text("正在从服务端获取实时报价…", style = type.caption, color = colors.ink3)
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

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SondyBadge(
                    text = when (session.action) {
                        SubscriptionActionType.UPGRADE -> "补差价升级"
                        SubscriptionActionType.RENEW -> "续费 1 个月"
                        else -> "新购订阅"
                    },
                    tone = BadgeTone.ACCENT,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${session.targetPlan.displayName} 订阅",
                    fontFamily = type.serifFamily,
                    fontSize = 32.sp,
                    color = colors.ink,
                )
                if (session.action == SubscriptionActionType.UPGRADE) {
                    Text(
                        text = "按当前订阅剩余时长折算差价，升级后立即提升额度与自定义模型权限，不延长到期日。",
                        style = type.caption,
                        color = colors.ink3,
                    )
                }
            }

            if (quote != null || existingOrder != null) {
                val amountMinor = quote?.amountMinor ?: existingOrder!!.amountMinor
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        KvLine("商品方案", "${session.targetPlan.displayName} · ${session.action.displayLabel}", colors.ink3, colors.ink)
                        HorizontalDivider(color = colors.line)
                        KvLine("应付金额", MoneyFormatter.formatMinorCny(amountMinor), colors.ink3, colors.ink)
                        HorizontalDivider(color = colors.line)
                        KvLine("核销方式", "兑换凭证（兑换码）", colors.ink3, colors.ink)
                        if (quote != null) {
                            HorizontalDivider(color = colors.line)
                            KvLine("服务周期", "${serverClock.formatDateCn(quote.periodStart)} – ${serverClock.formatDateCn(quote.periodEnd)}", colors.ink3, colors.ink)
                            HorizontalDivider(color = colors.line)
                            KvLine("报价有效期", serverClock.formatResetLabel(quote.expiresAt), colors.ink3, colors.ink2)
                        }
                        if (existingOrder != null) {
                            HorizontalDivider(color = colors.line)
                            KvLine("订单号", existingOrder.orderId, colors.ink3, colors.ink2)
                            HorizontalDivider(color = colors.line)
                            KvLine("订单状态", existingOrder.parsedStatus.displayLabel, colors.ink3, colors.ink)
                        }
                    }
                }
            }

            // Inline Redemption Code Input Card (available whenever order/quote is payable)
            if ((quote != null || existingOrder != null) && !orderNeedsPolling && !quoteExpired) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line2),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("输入兑换凭证", style = type.head.copy(fontSize = 15.sp), color = colors.ink)
                            TextButton(
                                onClick = {
                                    val pasted = clipboard.getText()?.text.orEmpty()
                                        .uppercase()
                                        .filter { it.isLetterOrDigit() || it == '-' }
                                    if (pasted.isNotEmpty()) redemptionCode = pasted
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("粘贴兑换码", fontSize = 12.5.sp, color = colors.accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedTextField(
                            value = redemptionCode,
                            onValueChange = { raw ->
                                redemptionCode = raw.uppercase().filter { it.isLetterOrDigit() || it == '-' }
                            },
                            placeholder = { Text("例如：SONDY-XXXX-XXXX", style = type.mono, color = colors.ink4) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            textStyle = type.mono.copy(
                                fontSize = 15.5.sp,
                                letterSpacing = 1.6.sp,
                                textAlign = TextAlign.Center,
                                color = colors.ink,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "提交后将按当前订单由服务端原子核销并即时履约；重复点击不会重复扣减同一兑换码。",
                            style = type.caption,
                            color = colors.ink3,
                        )
                    }
                }
            }

            if (session.errorMessage != null) {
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

            Spacer(Modifier.height(6.dp))

            if ((quote == null && existingOrder == null) || quoteExpired || session.quoteNeedsRefresh) {
                SondyButton(
                    text = "重新获取最新报价",
                    icon = SondyIconName.Refresh,
                    style = ButtonStyle.ACCENT,
                    height = 52.dp,
                    onClick = onRetryQuote,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                )
            } else if (orderNeedsPolling) {
                SondyButton(
                    text = if (session.refreshingOrder) "正在查询…" else "刷新订单状态",
                    style = ButtonStyle.ACCENT,
                    loading = session.refreshingOrder,
                    height = 52.dp,
                    onClick = {
                        onRefreshOrderStatus { ord ->
                            completedOrder = ord
                        }
                    },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                )
            } else {
                SondyButton(
                    text = if (session.submittingPayment) "正在核销兑换码…" else "验证兑换码并完成支付",
                    icon = SondyIconName.Check,
                    style = ButtonStyle.ACCENT,
                    loading = session.submittingPayment,
                    enabled = redemptionCode.trim().length >= 8,
                    height = 52.dp,
                    onClick = {
                        onSubmitRedemption(redemptionCode) { ord ->
                            completedOrder = ord
                        }
                    },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                )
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
    val pendingOrders = uiState.orders.filter { it.parsedStatus == AppOrderStatus.PENDING_PAYMENT }
    val offers = uiState.plans.sortedWith(
        compareBy<PlanOfferDto> {
            when (it.parsedAction) {
                SubscriptionActionType.RENEW -> 0
                SubscriptionActionType.PURCHASE -> 1
                SubscriptionActionType.UPGRADE -> 2
                else -> 3
            }
        }.thenBy { it.parsedPlan.rank },
    )

    LaunchedEffect(Unit) {
        onRefresh()
    }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "兑换凭证",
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    text = "现阶段订阅开通、续费与补差价升级统一使用兑换凭证核销。请选择对应的订阅动作，或直接继续完成下方待支付订单。",
                    style = type.sub,
                    color = colors.ink2,
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(15.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("当前订阅档位", style = type.caption, color = colors.ink3)
                        SondyBadge(
                            text = uiState.subscription?.parsedPlan?.displayName ?: "Free",
                            tone = BadgeTone.ACCENT,
                        )
                    }
                }
            }

            if (pendingOrders.isNotEmpty()) {
                item {
                    Text("待核销订单", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                }
                items(pendingOrders, key = { it.orderId }) { ord ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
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
                                        "${MoneyFormatter.formatMinorCny(ord.amountMinor)} · ${ord.orderId}",
                                        style = type.caption,
                                        color = colors.ink3,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                SondyBadge("待支付", BadgeTone.OCHRE)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SondyButton(
                                    text = "输入兑换码核销",
                                    style = ButtonStyle.ACCENT,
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
                        color = colors.paper2,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "当前云端暂未开启商业购买（commerceEnabled = false），开启后此处将实时显示你可兑换开通、续费或升级的全部方案。",
                                style = type.caption.copy(lineHeight = 18.sp),
                                color = colors.ink2,
                            )
                            SondyButton(
                                text = "刷新云端状态",
                                icon = SondyIconName.Refresh,
                                style = ButtonStyle.GHOST,
                                height = 38.dp,
                                onClick = onRefresh,
                            )
                        }
                    }
                }
            } else if (offers.isNotEmpty()) {
                item {
                    Text("选择要核销的订阅方案", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                }
                items(offers, key = { "redeem_${it.action}_${it.plan}" }) { offer ->
                    PlanOfferTierCard(
                        offer = offer,
                        onClick = { onStartCheckout(offer.parsedAction, offer.parsedPlan) },
                    )
                }
            } else {
                item {
                    SondyButton(
                        text = "前往订阅中心查看",
                        style = ButtonStyle.ACCENT,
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
                SondyEmptyState(title = "暂无订单", body = "订阅购买、续费或升级记录会显示在这里。")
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
