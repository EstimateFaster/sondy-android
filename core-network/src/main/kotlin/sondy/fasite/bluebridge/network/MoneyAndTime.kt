package sondy.fasite.bluebridge.network

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure integer minor-unit (CNY fen) formatter. Avoids floating-point math for prices.
 */
object MoneyFormatter {
    fun formatMinorCny(amountMinor: Long): String {
        val negative = amountMinor < 0
        val abs = kotlin.math.abs(amountMinor)
        val yuan = abs / 100
        val fen = abs % 100
        val prefix = if (negative) "-¥" else "¥"
        return when {
            fen == 0L -> "$prefix$yuan"
            fen % 10L == 0L -> "$prefix$yuan.${fen / 10}"
            else -> "$prefix$yuan.${fen.toString().padStart(2, '0')}"
        }
    }

    fun formatMonthlyCny(monthlyPriceMinor: Long): String =
        if (monthlyPriceMinor <= 0L) "免费" else "${formatMinorCny(monthlyPriceMinor)} / 月"
}

/**
 * Tracks offset between Sondy Cloud serverTime and local wall clock so device clock tampering
 * does not distort relative recovery labels.
 */
class ServerClock(
    private val localNowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val offsetMillis = AtomicLong(0L)

    fun syncFromIso(serverTimeIso: String?) {
        if (serverTimeIso.isNullOrBlank()) return
        val serverInstant = runCatching { Instant.parse(serverTimeIso) }.getOrNull() ?: return
        offsetMillis.set(serverInstant.toEpochMilli() - localNowMillis())
    }

    fun nowInstant(): Instant = Instant.ofEpochMilli(localNowMillis() + offsetMillis.get())

    fun formatResetLabel(iso: String?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (iso.isNullOrBlank()) return "恢复时间未知"
        val target = runCatching { Instant.parse(iso).atZone(zone) }.getOrNull() ?: return "恢复时间未知"
        val now = nowInstant().atZone(zone)
        val startToday = now.truncatedTo(ChronoUnit.DAYS)
        val startTarget = target.truncatedTo(ChronoUnit.DAYS)
        val diffDays = ChronoUnit.DAYS.between(startToday, startTarget)
        val hm = "${target.hour.toString().padStart(2, '0')}:${target.minute.toString().padStart(2, '0')}"
        return when (diffDays) {
            0L -> "今天 $hm"
            1L -> "明天 $hm"
            else -> "${target.monthValue} 月 ${target.dayOfMonth} 日 $hm"
        }
    }

    fun formatDateCn(iso: String?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (iso.isNullOrBlank()) return "—"
        val target = runCatching { Instant.parse(iso).atZone(zone) }.getOrNull() ?: return "—"
        val now = nowInstant().atZone(zone)
        return if (target.year != now.year) {
            "${target.year} 年 ${target.monthValue} 月 ${target.dayOfMonth} 日"
        } else {
            "${target.monthValue} 月 ${target.dayOfMonth} 日"
        }
    }

    fun isExpired(iso: String?): Boolean {
        if (iso.isNullOrBlank()) return true
        val target = runCatching { Instant.parse(iso) }.getOrNull() ?: return true
        return !target.isAfter(nowInstant())
    }
}
