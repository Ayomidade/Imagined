package com.ayomidade.journal.android.security

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

@Serializable
data class PinHashRecord(
    val algorithm: String,
    val iterations: Int,
    val salt: ByteArray,
    val hash: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PinHashRecord) return false
        return algorithm == other.algorithm &&
            iterations == other.iterations &&
            salt.contentEquals(other.salt) &&
            hash.contentEquals(other.hash)
    }

    override fun hashCode(): Int {
        var result = algorithm.hashCode()
        result = 31 * result + iterations
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + hash.contentHashCode()
        return result
    }
}

/**
 * Hashes and verifies 6-digit PINs with PBKDF2WithHmacSHA256 from javax.crypto (available natively
 * from minSdk 26 onward). The algorithm name is stored with each hash record for forward
 * compatibility. Iteration count is calibrated once on PIN creation to target roughly 300 ms and
 * clamped to a safe floor and ceiling.
 */
class PinHasher(
    private val secureRandom: SecureRandom = SecureRandom(),
    private val targetDurationMs: Long = DEFAULT_TARGET_DURATION_MS,
    private val minIterations: Int = DEFAULT_MIN_ITERATIONS,
    private val maxIterations: Int = DEFAULT_MAX_ITERATIONS,
    private val probeIterations: Int = DEFAULT_PROBE_ITERATIONS,
    private val nanoTimeProvider: () -> Long = System::nanoTime,
) {

    fun hashNewPin(pin: CharArray): PinHashRecord {
        validatePin(pin)
        val iterations = calibrateIterations()
        return hashWithIterations(pin, iterations)
    }

    fun hashWithIterations(
        pin: CharArray,
        iterations: Int,
    ): PinHashRecord {
        validatePin(pin)
        require(iterations > 0) { "Iterations must be positive" }
        val salt = ByteArray(SALT_LENGTH_BYTES)
        secureRandom.nextBytes(salt)
        val derived = derive(pin, salt, ALGORITHM_SHA256, iterations)
        return PinHashRecord(
            algorithm = ALGORITHM_SHA256,
            iterations = iterations,
            salt = salt,
            hash = derived,
        )
    }

    fun verify(pin: CharArray, record: PinHashRecord): Boolean {
        if (pin.size != PIN_LENGTH || pin.any { !it.isDigit() }) return false
        if (record.algorithm != ALGORITHM_SHA256) return false
        if (record.iterations <= 0 || record.salt.isEmpty() || record.hash.isEmpty()) return false
        val derived = derive(pin, record.salt, record.algorithm, record.iterations, record.hash.size * 8)
        return try {
            MessageDigest.isEqual(derived, record.hash)
        } finally {
            derived.fill(0)
        }
    }

    internal fun calibrateIterations(): Int {
        val samplePin = "000000".toCharArray()
        val sampleSalt = ByteArray(SALT_LENGTH_BYTES)
        val startNs = nanoTimeProvider()
        val derived = derive(samplePin, sampleSalt, ALGORITHM_SHA256, probeIterations)
        val elapsedNs = (nanoTimeProvider() - startNs).coerceAtLeast(1_000_000L) // >= 1 ms
        samplePin.fill('\u0000')
        derived.fill(0)

        val elapsedMs = elapsedNs / 1_000_000.0
        val targetScaled = ((probeIterations.toDouble() * targetDurationMs) / elapsedMs).toLong()
        val maxUnlockScaled = ((probeIterations.toDouble() * DEFAULT_MAX_UNLOCK_DURATION_MS) / elapsedMs).toLong()
        val bounded = minOf(targetScaled, maxUnlockScaled)
        val rounded = ((bounded + 5_000L) / 10_000L) * 10_000L
        return rounded.coerceIn(minIterations.toLong(), maxIterations.toLong()).toInt()
    }

    private fun derive(
        pin: CharArray,
        salt: ByteArray,
        algorithm: String,
        iterations: Int,
        keyLengthBits: Int = HASH_LENGTH_BYTES * 8,
    ): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, keyLengthBits)
        return try {
            val factory = SecretKeyFactory.getInstance(algorithm)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        const val PIN_LENGTH = 6
        const val SALT_LENGTH_BYTES = 16
        const val HASH_LENGTH_BYTES = 32
        const val ALGORITHM_SHA256 = "PBKDF2WithHmacSHA256"
        const val DEFAULT_TARGET_DURATION_MS = 300L
        const val DEFAULT_MAX_UNLOCK_DURATION_MS = 1_000L
        const val DEFAULT_MIN_ITERATIONS = 120_000
        const val DEFAULT_MAX_ITERATIONS = 600_000
        const val DEFAULT_PROBE_ITERATIONS = 20_000

        fun validatePin(pin: CharArray) {
            require(pin.size == PIN_LENGTH) { "PIN must be $PIN_LENGTH digits" }
            require(pin.all { it in '0'..'9' }) { "PIN must contain digits only" }
        }
    }
}
