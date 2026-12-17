package com.ayomidade.journal.android.security

import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutPolicyTest {

    @Test
    fun noDelayForFirstFourFailures_andEscalatesFromFifth() {
        assertEquals(0L, LockoutPolicy.delayForFailureCount(0))
        assertEquals(0L, LockoutPolicy.delayForFailureCount(1))
        assertEquals(0L, LockoutPolicy.delayForFailureCount(4))
        assertEquals(30_000L, LockoutPolicy.delayForFailureCount(5))
        assertEquals(60_000L, LockoutPolicy.delayForFailureCount(6))
        assertEquals(5 * 60_000L, LockoutPolicy.delayForFailureCount(7))
        assertEquals(15 * 60_000L, LockoutPolicy.delayForFailureCount(8))
        assertEquals(30 * 60_000L, LockoutPolicy.delayForFailureCount(9))
        assertEquals(30 * 60_000L, LockoutPolicy.delayForFailureCount(20))
    }

    @Test
    fun attemptsRemainingBeforeLockout_countsDownToZero() {
        assertEquals(5, LockoutPolicy.attemptsRemainingBeforeLockout(0))
        assertEquals(2, LockoutPolicy.attemptsRemainingBeforeLockout(3))
        assertEquals(1, LockoutPolicy.attemptsRemainingBeforeLockout(4))
        assertEquals(0, LockoutPolicy.attemptsRemainingBeforeLockout(5))
        assertEquals(0, LockoutPolicy.attemptsRemainingBeforeLockout(10))
    }

    @Test
    fun sameBootLockout_ignoresWallClockRollbackAndExpiresOnElapsedTime() {
        var snapshot = LockoutSnapshot()
        repeat(5) { i ->
            snapshot = LockoutPolicy.recordFailure(
                current = snapshot,
                nowElapsedMs = 10_000L + i * 100L,
                nowEpochMs = 1_700_000_000_000L,
                currentBootCount = 3,
            )
        }
        assertEquals(5, snapshot.failedAttempts)
        assertEquals(30_000L, snapshot.lockoutDurationMs)

        // Wall clock rolled back by 1 hour on the same boot does not bypass or extend lockout.
        val remaining = LockoutPolicy.remainingLockoutMs(
            snapshot = snapshot,
            nowElapsedMs = 20_400L, // 10 seconds after 10_400
            nowEpochMs = 1_700_000_000_000L - 3_600_000L,
            currentBootCount = 3,
        )
        assertEquals(20_000L, remaining)

        // Expires cleanly once elapsedRealtime reaches lockoutUntilElapsedMs.
        val expired = LockoutPolicy.remainingLockoutMs(
            snapshot = snapshot,
            nowElapsedMs = 45_000L,
            nowEpochMs = 1_700_000_035_000L,
            currentBootCount = 3,
        )
        assertEquals(0L, expired)
    }

    @Test
    fun acrossReboot_guardsAgainstBackwardClockShift() {
        val snapshot = LockoutSnapshot(
            failedAttempts = 6,
            lockoutDurationMs = 60_000L,
            lockoutUntilElapsedMs = 90_000L,
            lockoutUntilEpochMs = 2_000_060_000L,
            recordedAtEpochMs = 2_000_000_000L,
            bootCount = 4,
        )

        // Clock moved backwards across reboot -> holds full lockoutDurationMs.
        assertEquals(
            60_000L,
            LockoutPolicy.remainingLockoutMs(
                snapshot = snapshot,
                nowElapsedMs = 5_000L,
                nowEpochMs = 1_999_000_000L,
                currentBootCount = 5,
            ),
        )

        // Normal clock progression across reboot -> 25s remaining.
        assertEquals(
            25_000L,
            LockoutPolicy.remainingLockoutMs(
                snapshot = snapshot,
                nowElapsedMs = 5_000L,
                nowEpochMs = 2_000_035_000L,
                currentBootCount = 5,
            ),
        )

        // Past expiry across reboot -> 0.
        assertEquals(
            0L,
            LockoutPolicy.remainingLockoutMs(
                snapshot = snapshot,
                nowElapsedMs = 5_000L,
                nowEpochMs = 2_000_070_000L,
                currentBootCount = 5,
            ),
        )
    }

    @Test
    fun recordSuccess_clearsFailuresAndLockout() {
        val cleared = LockoutPolicy.recordSuccess()
        assertEquals(0, cleared.failedAttempts)
        assertEquals(0L, cleared.lockoutDurationMs)
        assertEquals(
            0L,
            LockoutPolicy.remainingLockoutMs(cleared, 1_000L, 1_000L, 1),
        )
    }
}
