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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = user?.githubLogin ?: "未登录",
                            fontFamily = type.serifFamily,
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                        )
                        SondyBadge(
                            text = plan.displayName,
                            tone = if (plan == PlanId.FREE) BadgeTone.MUTED else BadgeTone.ACCENT,
                        )
                    }
                    Text(
                        text = if (user != null) "@${user.githubLogin}" else "",
                        style = type.caption,
                        color = colors.ink3,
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
    onOpenUsage: () -> Unit,
    onOpenOrders: () -> Unit,
    onStartCheckout: (SubscriptionActionType, PlanId) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val sub = uiState.subscription
    val plan = sub?.parsedPlan ?: PlanId.FREE
    val isActivePaid = plan != PlanId.FREE && sub?.parsedStatus == SubscriptionStatus.ACTIVE

    val renewOffer = uiState.plans.firstOrNull { it.parsedAction == SubscriptionActionType.RENEW && it.parsedPlan == plan }
    val upgradeOrBuyOffers = uiState.plans.filter {
        it.parsedAction == SubscriptionActionType.PURCHASE || it.parsedAction == SubscriptionActionType.UPGRADE
    }.sortedBy { it.parsedPlan.rank }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "订阅",
            onBack = onBack,
            trailing = {
                TextButton(onClick = onOpenOrders) {
                    Text("订单", color = colors.ink2, fontSize = 13.sp)
                }
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                if (plan == PlanId.FREE) {
                    Surface(
                        shape = RoundedCornerShape(SondyDimens.RadiusLg),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("当前计划", style = type.label, color = colors.ink3)
                                Text("免费", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                            }
                            Text("Free", fontFamily = type.serifFamily, fontSize = 38.sp, color = colors.ink)
                        }
                    }
                } else {
                    val priceLabel = renewOffer?.let { MoneyFormatter.formatMonthlyCny(it.monthlyPriceMinor) }
                        ?: when (plan) {
                            PlanId.GO -> "¥5 / 月"
                            PlanId.PLUS -> "¥15 / 月"
                            PlanId.PRO -> "¥25 / 月"
                            else -> "—"
                        }
                    SubscriptionTicketCard(
                        plan = plan,
                        isActive = isActivePaid,
                        expiryLabel = serverClock.formatDateCn(sub?.validUntil ?: sub?.periodEnd),
                        priceLabel = priceLabel,
                        canRenew = uiState.commerceEnabled && renewOffer != null,
                        onRenewClick = {
                            if (renewOffer != null) {
                                onStartCheckout(SubscriptionActionType.RENEW, renewOffer.parsedPlan)
                            }
                        },
                    )
                }
            }

            // Usage Quota Link Row
            item {
                Surface(
                    onClick = onOpenUsage,
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(colors.paper2),
                            contentAlignment = Alignment.Center,
                        ) {
                            SondyIcon(SondyIconName.Timer, size = 17.dp, tint = colors.ink2)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("使用额度", style = type.head.copy(fontSize = 15.sp), color = colors.ink)
                            Text("五小时 · 每周 · 每月独立周期", style = type.caption, color = colors.ink3)
                        }
                        SondyIcon(SondyIconName.Chevron, size = 16.dp, tint = colors.ink4)
                    }
                }
            }

            if (!uiState.commerceEnabled) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.paper2,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SondyIcon(SondyIconName.Info, size = 17.dp, tint = colors.ink2)
                            Text(
                                text = "当前环境未开放商业购买与续费升级，所有权益均以服务端返回为准。",
                                style = type.caption,
                                color = colors.ink2,
                            )
                        }
                    }
                }
            } else if (upgradeOrBuyOffers.isNotEmpty()) {
                item {
                    Text(
                        text = if (plan == PlanId.FREE) "订阅方案" else "升级方案",
                        style = type.sub.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink2,
                    )
                }
                items(upgradeOrBuyOffers, key = { "${it.action}_${it.plan}" }) { offer ->
                    Surface(
                        onClick = { onStartCheckout(offer.parsedAction, offer.parsedPlan) },
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = offer.parsedPlan.displayName,
                                    fontFamily = type.serifFamily,
                                    fontSize = 22.sp,
                                    color = colors.ink,
                                )
                                Text(
                                    text = MoneyFormatter.formatMonthlyCny(offer.monthlyPriceMinor),
                                    style = type.caption.copy(fontFeatureSettings = "tnum"),
                                    color = colors.ink3,
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = colors.paper,
                                border = BorderStroke(1.dp, colors.line2),
                            ) {
                                Text(
                                    text = offer.parsedAction.displayLabel,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.accent,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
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
    val session = uiState.checkout
    var showPaySheet by remember { mutableStateOf(false) }
    var completedOrder by remember { mutableStateOf<OrderDto?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = if (completedOrder != null) "订阅成功" else "确认订阅",
            onBack = onBack,
        )

        if (completedOrder != null) {
            val ord = completedOrder!!
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = SondyDimens.PagePad),
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.panelBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SondyIcon(SondyIconName.Check, size = 16.dp, tint = colors.panelAccent)
                            Text(
                                text = when (ord.parsedAction) {
                                    SubscriptionActionType.RENEW -> "已续费"
                                    SubscriptionActionType.UPGRADE -> "已升级"
                                    else -> "已开通"
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.panelAccent,
                            )
                        }
                        Text(
                            text = ord.parsedTargetPlan.displayName,
                            fontFamily = type.serifFamily,
                            fontSize = 34.sp,
                            color = colors.panelInk,
                        )
                        HorizontalDivider(color = colors.panelLine)
                        KvLine("金额", MoneyFormatter.formatMinorCny(ord.amountMinor), colors.panelInk2, colors.panelInk)
                        KvLine("订单号", ord.orderId, colors.panelInk2, colors.panelInk)
                        KvLine("到期日", serverClock.formatDateCn(uiState.subscription?.validUntil ?: uiState.subscription?.periodEnd), colors.panelInk2, colors.panelInk)
                    }
                }
                Spacer(Modifier.height(22.dp))
                SondyButton(text = "完成", style = ButtonStyle.ACCENT, onClick = onDone, modifier = Modifier.fillMaxWidth())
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
                CircularProgressIndicator(color = colors.accent)
            }
            return
        }

        val quote = session.quote
        val existingOrder = session.order

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = SondyDimens.PagePad, vertical = 12.dp),
        ) {
            Text(session.action.displayLabel, style = type.label, color = colors.ink3)
            Spacer(Modifier.height(6.dp))
            Text(
                text = session.targetPlan.displayName,
                fontFamily = type.serifFamily,
                fontSize = 34.sp,
                color = colors.ink,
            )
            Spacer(Modifier.height(20.dp))

            if (quote != null || existingOrder != null) {
                val amountMinor = quote?.amountMinor ?: existingOrder!!.amountMinor
                HorizontalDivider(color = colors.line)
                KvLine("商品", "${session.targetPlan.displayName} 订阅", colors.ink3, colors.ink)
                HorizontalDivider(color = colors.line)
                KvLine("金额", MoneyFormatter.formatMinorCny(amountMinor), colors.ink3, colors.ink)
                HorizontalDivider(color = colors.line)
                KvLine("支付方式", "兑换码支付", colors.ink3, colors.ink)
                HorizontalDivider(color = colors.line)
                if (quote != null) {
                    KvLine("服务周期", "${serverClock.formatDateCn(quote.periodStart)} – ${serverClock.formatDateCn(quote.periodEnd)}", colors.ink3, colors.ink)
                    HorizontalDivider(color = colors.line)
                }
                if (existingOrder != null) {
                    KvLine("订单状态", existingOrder.parsedStatus.displayLabel, colors.ink3, colors.ink)
                    HorizontalDivider(color = colors.line)
                }
            }

            if (session.errorMessage != null) {
                Spacer(Modifier.height(14.dp))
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

            Spacer(Modifier.weight(1f))

            val orderNeedsPolling = existingOrder != null && (
                existingOrder.parsedStatus == AppOrderStatus.PAYMENT_VERIFYING ||
                    existingOrder.parsedStatus == AppOrderStatus.PAID_PENDING_FULFILLMENT ||
                    existingOrder.parsedStatus == AppOrderStatus.FULFILLMENT_ERROR
                )
            val quoteExpired = quote != null && existingOrder == null &&
                (session.quoteNeedsRefresh || serverClock.isExpired(quote.expiresAt))

            if ((quote == null && existingOrder == null) || quoteExpired) {
                SondyButton(
                    text = "重新获取报价",
                    style = ButtonStyle.ACCENT,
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
                val amountMinor = quote?.amountMinor ?: existingOrder!!.amountMinor
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text("实付", style = type.sub, color = colors.ink2)
                    Text(
                        text = MoneyFormatter.formatMinorCny(amountMinor),
                        fontFamily = type.serifFamily,
                        fontSize = 24.sp,
                        color = colors.ink,
                    )
                }
                SondyButton(
                    text = "继续支付",
                    style = ButtonStyle.ACCENT,
                    height = 52.dp,
                    onClick = { showPaySheet = true },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                )
            }
        }

        if (showPaySheet) {
            var code by remember { mutableStateOf("") }
            ModalBottomSheet(
                onDismissRequest = { if (!session.submittingPayment) showPaySheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("兑换码支付", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    Text("兑换凭证由运营者提供，提交后将按当前订单实时核销。", style = type.caption, color = colors.ink3)
                    OutlinedTextField(
                        value = code,
                        onValueChange = { raw -> code = raw.uppercase().filter { it.isLetterOrDigit() || it == '-' } },
                        placeholder = { Text("输入兑换凭证", style = type.mono, color = colors.ink4) },
                        singleLine = true,
                        textStyle = type.mono.copy(fontSize = 16.sp, letterSpacing = 2.sp, textAlign = TextAlign.Center, color = colors.ink),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (session.errorMessage != null) {
                        Text(session.errorMessage, style = type.caption, color = colors.danger)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        SondyButton(
                            text = "取消",
                            style = ButtonStyle.GHOST,
                            enabled = !session.submittingPayment,
                            onClick = { showPaySheet = false },
                            modifier = Modifier.weight(1f),
                        )
                        SondyButton(
                            text = if (session.submittingPayment) "支付中" else "确认支付",
                            style = ButtonStyle.ACCENT,
                            loading = session.submittingPayment,
                            onClick = {
                                onSubmitRedemption(code) { ord ->
                                    showPaySheet = false
                                    completedOrder = ord
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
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
    onOpenSubscription: () -> Unit,
    onOpenOrderCheckout: (OrderDto) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val pendingOrders = uiState.orders.filter { it.parsedStatus == AppOrderStatus.PENDING_PAYMENT }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "兑换凭证", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = SondyDimens.PagePad, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "兑换凭证作为订单支付方式，需先选择合法订阅方案创建订单，或在下方继续支付未完成订单。",
                style = type.sub,
                color = colors.ink2,
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("当前订阅", style = type.caption, color = colors.ink3)
                    Text(
                        text = uiState.subscription?.parsedPlan?.displayName ?: "Free",
                        style = type.sub.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink,
                    )
                }
            }
            if (pendingOrders.isNotEmpty()) {
                Text("待支付订单", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                pendingOrders.forEach { ord ->
                    Surface(
                        onClick = { onOpenOrderCheckout(ord) },
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("${ord.parsedAction.displayLabel} · ${ord.parsedTargetPlan.displayName}", style = type.head.copy(fontSize = 15.sp), color = colors.ink)
                                Text(MoneyFormatter.formatMinorCny(ord.amountMinor), style = type.caption, color = colors.ink3)
                            }
                            SondyBadge("去核销", BadgeTone.ACCENT)
                        }
                    }
                }
            }
            SondyButton(
                text = "前往订阅选择方案",
                style = ButtonStyle.ACCENT,
                onClick = onOpenSubscription,
                modifier = Modifier.fillMaxWidth(),
            )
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
