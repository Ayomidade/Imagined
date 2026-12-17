package com.ayomidade.journal.android.security

import kotlinx.serialization.Serializable

@Serializable
data class LockoutSnapshot(
    val failedAttempts: Int = 0,
    val lockoutDurationMs: Long = 0L,
    val lockoutUntilElapsedMs: Long = 0L,
    val lockoutUntilEpochMs: Long = 0L,
    val recordedAtEpochMs: Long = 0L,
    val bootCount: Int = -1,
)

/**
 * Escalating lockout policy after 5 wrong PIN entries.
 * Delays: 30s (5th), 1m (6th), 5m (7th), 15m (8th), 30m (9th and beyond).
 * Uses monotonic elapsedRealtime within the same boot to resist wall-clock rollback,
 * and falls back to bounded epoch time across device reboots.
 */
object LockoutPolicy {
    const val LOCKOUT_THRESHOLD = 5

    private val DELAYS_MS = longArrayOf(
        30_000L,      // 5th failure
        60_000L,      // 6th failure
        5 * 60_000L,  // 7th failure
        15 * 60_000L, // 8th failure
        30 * 60_000L, // 9th+ failure
    )

    fun delayForFailureCount(failedAttempts: Int): Long {
        if (failedAttempts < LOCKOUT_THRESHOLD) return 0L
        val index = (failedAttempts - LOCKOUT_THRESHOLD).coerceAtMost(DELAYS_MS.lastIndex)
        return DELAYS_MS[index]
    }

    fun attemptsRemainingBeforeLockout(failedAttempts: Int): Int =
        (LOCKOUT_THRESHOLD - failedAttempts).coerceAtLeast(0)

    fun recordFailure(
        current: LockoutSnapshot,
        nowElapsedMs: Long,
        nowEpochMs: Long,
        currentBootCount: Int,
    ): LockoutSnapshot {
        val nextCount = current.failedAttempts + 1
        val delay = delayForFailureCount(nextCount)
        return LockoutSnapshot(
            failedAttempts = nextCount,
            lockoutDurationMs = delay,
            lockoutUntilElapsedMs = if (delay > 0L) nowElapsedMs + delay else 0L,
            lockoutUntilEpochMs = if (delay > 0L) nowEpochMs + delay else 0L,
            recordedAtEpochMs = nowEpochMs,
            bootCount = currentBootCount,
        )
    }

    fun recordSuccess(): LockoutSnapshot = LockoutSnapshot()

    fun remainingLockoutMs(
        snapshot: LockoutSnapshot,
        nowElapsedMs: Long,
        nowEpochMs: Long,
        currentBootCount: Int,
    ): Long {
        if (snapshot.failedAttempts < LOCKOUT_THRESHOLD || snapshot.lockoutDurationMs <= 0L) {
            return 0L
        }
        val sameBoot = snapshot.bootCount >= 0 && snapshot.bootCount == currentBootCount
        if (sameBoot && snapshot.lockoutUntilElapsedMs > 0L) {
            val remaining = snapshot.lockoutUntilElapsedMs - nowElapsedMs
            return remaining.coerceIn(0L, snapshot.lockoutDurationMs)
        }
        // Across a reboot (or if bootCount is unavailable), guard against backward wall-clock shifts.
        if (nowEpochMs < snapshot.recordedAtEpochMs) {
            return snapshot.lockoutDurationMs
        }
        val remainingEpoch = snapshot.lockoutUntilEpochMs - nowEpochMs
        return remainingEpoch.coerceIn(0L, snapshot.lockoutDurationMs)
    }
}
