package com.manglish.app.domain.engine

import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Thread-safe API key pool with cooldown tracking, sequential rotation on rate-limit/auth
 * failures, and random untried key selection when a request times out.
 */
class ApiKeyPool(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val random: Random = Random.Default
) {
    private val cooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val cursorLock = Any()

    @Volatile
    private var preferredKey: String? = null
    private var lastPickedKey: String? = null
    private var roundRobinCursor: Int = 0

    companion object {
        val shared = ApiKeyPool()
        private const val RATE_LIMIT_COOLDOWN_MS = 60_000L
        private const val AUTH_COOLDOWN_MS = 300_000L
        private const val TIMEOUT_COOLDOWN_MS = 5_000L

        fun isTimeoutError(errorMessage: String?): Boolean {
            val msg = errorMessage.orEmpty()
            return msg.contains("timeout", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) ||
                msg.contains("SocketTimeoutException", ignoreCase = true) ||
                msg.contains("InterruptedIOException", ignoreCase = true)
        }

        fun isRateLimitOrQuotaError(errorMessage: String?): Boolean {
            val msg = errorMessage.orEmpty()
            return msg.contains("(429)") ||
                msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                msg.contains("quota", ignoreCase = true) ||
                msg.contains("rate limit", ignoreCase = true) ||
                msg.contains("too many requests", ignoreCase = true) ||
                msg.contains("limit exceeded", ignoreCase = true)
        }

        fun isAuthError(errorMessage: String?): Boolean {
            val msg = errorMessage.orEmpty()
            return msg.contains("(401)") ||
                msg.contains("(403)") ||
                msg.contains("API_KEY_INVALID", ignoreCase = true) ||
                msg.contains("API key not valid", ignoreCase = true) ||
                msg.contains("invalid_api_key", ignoreCase = true)
        }
    }

    fun isTimeoutError(errorMessage: String?): Boolean = Companion.isTimeoutError(errorMessage)
    fun isRateLimitOrQuotaError(errorMessage: String?): Boolean = Companion.isRateLimitOrQuotaError(errorMessage)
    fun isAuthError(errorMessage: String?): Boolean = Companion.isAuthError(errorMessage)

    fun pickNextKey(keys: List<String>, tried: Set<String> = emptySet()): String? {
        val untried = keys.filter { it.isNotBlank() && it !in tried }
        if (untried.isEmpty()) return null

        val now = clockMs()
        val healthy = untried.filter { (cooldownUntilMs[it] ?: 0L) <= now }
        if (healthy.isNotEmpty()) {
            val preferred = preferredKey
            if (preferred != null && preferred in healthy) {
                synchronized(cursorLock) {
                    lastPickedKey = preferred
                }
                return preferred
            }
            return synchronized(cursorLock) {
                val startIdx = lastPickedKey?.let { prev ->
                    val idx = keys.indexOf(prev)
                    if (idx >= 0) (idx + 1) % keys.size else roundRobinCursor.mod(keys.size)
                } ?: roundRobinCursor.mod(keys.size)
                var chosen: String? = null
                for (offset in keys.indices) {
                    val pos = (startIdx + offset) % keys.size
                    val candidate = keys[pos]
                    if (candidate in healthy) {
                        chosen = candidate
                        roundRobinCursor = (pos + 1) % keys.size
                        lastPickedKey = candidate
                        break
                    }
                }
                chosen ?: healthy.first()
            }
        }

        // All untried keys are on cooldown; return the one that expires earliest
        return untried.minByOrNull { cooldownUntilMs[it] ?: 0L }
    }

    fun pickRandomUntried(keys: List<String>, tried: Set<String> = emptySet()): String? {
        val untried = keys.filter { it.isNotBlank() && it !in tried }
        if (untried.isEmpty()) return null

        val now = clockMs()
        val healthy = untried.filter { (cooldownUntilMs[it] ?: 0L) <= now }
        val pool = if (healthy.isNotEmpty()) healthy else untried
        return pool[random.nextInt(pool.size)]
    }

    fun recordFailure(key: String, errorMessage: String?) {
        val now = clockMs()
        val cooldown = when {
            isAuthError(errorMessage) -> AUTH_COOLDOWN_MS
            isRateLimitOrQuotaError(errorMessage) -> RATE_LIMIT_COOLDOWN_MS
            isTimeoutError(errorMessage) -> TIMEOUT_COOLDOWN_MS
            else -> 0L
        }
        if (cooldown > 0L) {
            cooldownUntilMs[key] = now + cooldown
        }
        synchronized(cursorLock) {
            if (preferredKey == key) {
                preferredKey = null
            }
        }
    }

    fun markSuccess(key: String) {
        cooldownUntilMs.remove(key)
        preferredKey = key
    }

    data class KeyPoolHealth(
        val total: Int,
        val healthy: Int,
        val coolingDown: Int
    )

    fun getHealthSummary(keys: List<String>): KeyPoolHealth {
        val distinctKeys = keys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val now = clockMs()
        val cooling = distinctKeys.count { (cooldownUntilMs[it] ?: 0L) > now }
        return KeyPoolHealth(
            total = distinctKeys.size,
            healthy = (distinctKeys.size - cooling).coerceAtLeast(0),
            coolingDown = cooling
        )
    }

    fun clearCooldowns() {
        cooldownUntilMs.clear()
        synchronized(cursorLock) {
            preferredKey = null
            lastPickedKey = null
            roundRobinCursor = 0
        }
    }
}
