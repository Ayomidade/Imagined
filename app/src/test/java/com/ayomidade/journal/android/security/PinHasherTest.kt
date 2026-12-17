package com.ayomidade.journal.android.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class PinHasherTest {

    private val fastHasher = PinHasher(
        targetDurationMs = 10L,
        minIterations = 1_000,
        maxIterations = 5_000,
        probeIterations = 500,
    )

    @Test
    fun hashAndVerify_matchesCorrectPinAndRejectsWrongPin() {
        val record = fastHasher.hashWithIterations("482910".toCharArray(), iterations = 1_000)

        assertTrue(fastHasher.verify("482910".toCharArray(), record))
        assertFalse(fastHasher.verify("482911".toCharArray(), record))
        assertFalse(fastHasher.verify("000000".toCharArray(), record))
        assertFalse(fastHasher.verify("12345".toCharArray(), record))
        assertFalse(fastHasher.verify("1234567".toCharArray(), record))
        assertFalse(fastHasher.verify("12ab56".toCharArray(), record))
    }

    @Test
    fun hashWithIterations_usesUniqueSaltAndProducesDistinctHashes() {
        val first = fastHasher.hashWithIterations("135790".toCharArray(), iterations = 1_000)
        val second = fastHasher.hashWithIterations("135790".toCharArray(), iterations = 1_000)

        assertEquals(PinHasher.SALT_LENGTH_BYTES, first.salt.size)
        assertEquals(PinHasher.HASH_LENGTH_BYTES, first.hash.size)
        assertFalse("Each hash must generate a fresh salt", first.salt.contentEquals(second.salt))
        assertFalse("Distinct salts must yield distinct hashes", first.hash.contentEquals(second.hash))
        assertFalse(first.hash.toString(Charsets.UTF_8).contains("135790"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun hashWithIterations_rejectsShortPin() {
        fastHasher.hashWithIterations("1234".toCharArray(), iterations = 1_000)
    }

    @Test(expected = IllegalArgumentException::class)
    fun hashWithIterations_rejectsNonNumericPin() {
        fastHasher.hashWithIterations("12a456".toCharArray(), iterations = 1_000)
    }

    @Test
    fun hashWithIterations_storesSha256AlgorithmAndRejectsUnsupportedAlgorithm() {
        val record = fastHasher.hashWithIterations("908172".toCharArray(), iterations = 1_000)
        assertEquals(PinHasher.ALGORITHM_SHA256, record.algorithm)
        assertTrue(fastHasher.verify("908172".toCharArray(), record))

        val unsupportedRecord = record.copy(algorithm = "PBKDF2WithUnsupported")
        assertFalse(fastHasher.verify("908172".toCharArray(), unsupportedRecord))
    }

    @Test
    fun calibrateIterations_clampsToMinAndMaxBounds() {
        // Very slow probe: 200 iterations take 1000 ms -> scales below minIterations (120_000).
        val slowCalls = AtomicInteger(0)
        val slowHasher = PinHasher(
            targetDurationMs = 300L,
            minIterations = 120_000,
            maxIterations = 600_000,
            probeIterations = 200,
            nanoTimeProvider = { if (slowCalls.getAndIncrement() == 0) 0L else 1_000_000_000L },
        )
        assertEquals(120_000, slowHasher.calibrateIterations())

        // Very fast probe: 40_000 iterations take 1 ms -> scales above maxIterations (600_000).
        val fastCalls = AtomicInteger(0)
        val veryFastHasher = PinHasher(
            targetDurationMs = 300L,
            minIterations = 120_000,
            maxIterations = 600_000,
            probeIterations = 40_000,
            nanoTimeProvider = { if (fastCalls.getAndIncrement() == 0) 0L else 1_000_000L },
        )
        assertEquals(600_000, veryFastHasher.calibrateIterations())
    }

    @Test
    fun calibrateIterations_targetsConfiguredDurationProportionally() {
        // 1_000 iterations in 1 ms -> 300 ms targets 300_000 iterations.
        val calls = AtomicInteger(0)
        val hasher = PinHasher(
            targetDurationMs = 300L,
            minIterations = 120_000,
            maxIterations = 600_000,
            probeIterations = 1_000,
            nanoTimeProvider = { if (calls.getAndIncrement() == 0) 0L else 1_000_000L },
        )
        assertEquals(300_000, hasher.calibrateIterations())
    }
}
