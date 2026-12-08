package sondy.fasite.bluebridge.coreengine

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-wide coroutine-friendly Token Bucket rate limiter shared across all concurrent books.
 *
 * Official `qwen-audio-3.0-tts-flash` rate limit is 180 RPM (3 req/s).
 * Default budget is 150 RPM (burst 8) to keep comfortable safety headroom and prevent 429 storms
 * when multiple books synthesize in parallel, plus adaptive global cooldown when any worker
 * receives HTTP 429 / `Throttling`.
 */
class TtsRateLimiter(
    private val requestsPerMinute: Int = DEFAULT_RPM,
    private val maxBurst: Int = DEFAULT_BURST,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val mutex = Mutex()
    private val refillPerMs: Double = requestsPerMinute.coerceAtLeast(1) / 60_000.0
    private var tokens: Double = maxBurst.coerceAtLeast(1).toDouble()
    private var lastRefillMs: Long = clockMs()
    private var cooldownUntilMs: Long = 0L

    suspend fun acquire() {
        while (true) {
            val waitMs: Long = mutex.withLock {
                val now = clockMs()
                if (now < cooldownUntilMs) {
                    return@withLock (cooldownUntilMs - now).coerceAtLeast(50L)
                }
                refillLocked(now)
                if (tokens >= 1.0) {
                    tokens -= 1.0
                    0L
                } else {
                    val needed = 1.0 - tokens
                    ((needed / refillPerMs).toLong() + 10L).coerceAtLeast(25L)
                }
            }
            if (waitMs <= 0L) return
            delay(waitMs)
        }
    }

    /**
     * Pushes a shared cooldown window across all in-flight synthesis workers after a 429 response.
     */
    suspend fun notifyRateLimited(retryAfterSeconds: Long? = null) {
        val backoffMs = if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            (retryAfterSeconds * 1000L).coerceIn(1_000L, 30_000L)
        } else {
            2_500L
        }
        mutex.withLock {
            val target = clockMs() + backoffMs
            if (target > cooldownUntilMs) {
                cooldownUntilMs = target
            }
            tokens = 0.0
        }
    }

    private fun refillLocked(now: Long) {
        val elapsed = (now - lastRefillMs).coerceAtLeast(0L)
        if (elapsed > 0L) {
            tokens = (tokens + elapsed * refillPerMs).coerceAtMost(maxBurst.coerceAtLeast(1).toDouble())
            lastRefillMs = now
        }
    }

    companion object {
        const val DEFAULT_RPM = 150
        const val DEFAULT_BURST = 8
    }
}
