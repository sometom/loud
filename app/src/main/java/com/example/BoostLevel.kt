package com.example

/**
 * Supported loudness multipliers and their corresponding target gains in millibels (mB).
 *
 * Perceptual loudness roughly doubles every +10 dB, so gainDb = 10 * log2(multiplier):
 * - 1.00x ->    0 mB (+0.0 dB, normal/disabled)
 * - 1.25x ->  322 mB (+3.2 dB) — fallback max-safe step without DynamicsProcessing
 * - 1.50x ->  585 mB (+5.9 dB) — fallback ceiling without DynamicsProcessing
 * - 2.00x -> 1000 mB (+10.0 dB) — requires DynamicsProcessing limiter
 * - 3.00x -> 1585 mB (+15.8 dB) — requires DynamicsProcessing limiter
 */
enum class BoostLevel(
    val multiplier: Float,
    val gainMb: Int,
    val action: String,
    val requestCode: Int,
    val labelResId: Int,
    val statusResId: Int,
    val iconResId: Int,
    val activeIconResId: Int
) {
    NORMAL(
        multiplier = 1.0f,
        gainMb = 0,
        action = "com.example.action.BOOST_1",
        requestCode = 100,
        labelResId = R.string.boost_1,
        statusResId = R.string.status_normal,
        iconResId = R.drawable.ic_boost_1,
        activeIconResId = R.drawable.ic_boost_1_active
    ),
    BOOST_125(
        multiplier = 1.25f,
        gainMb = 322,
        action = "com.example.action.BOOST_125",
        requestCode = 125,
        labelResId = R.string.boost_125,
        statusResId = R.string.status_boost_125,
        iconResId = R.drawable.ic_boost_125,
        activeIconResId = R.drawable.ic_boost_125_active
    ),
    BOOST_15(
        multiplier = 1.5f,
        gainMb = 585,
        action = "com.example.action.BOOST_15",
        requestCode = 150,
        labelResId = R.string.boost_15,
        statusResId = R.string.status_boost_15,
        iconResId = R.drawable.ic_boost_15,
        activeIconResId = R.drawable.ic_boost_15_active
    ),
    BOOST_2(
        multiplier = 2.0f,
        gainMb = 1000,
        action = "com.example.action.BOOST_2",
        requestCode = 200,
        labelResId = R.string.boost_2,
        statusResId = R.string.status_boost_2_limited,
        iconResId = R.drawable.ic_boost_2,
        activeIconResId = R.drawable.ic_boost_2_active
    ),
    BOOST_3(
        multiplier = 3.0f,
        gainMb = 1585,
        action = "com.example.action.BOOST_3",
        requestCode = 300,
        labelResId = R.string.boost_3,
        statusResId = R.string.status_boost_3_limited,
        iconResId = R.drawable.ic_boost_3,
        activeIconResId = R.drawable.ic_boost_3_active
    );

    companion object {
        private val LIMITED_LEVELS = listOf(NORMAL, BOOST_2, BOOST_3)
        private val FALLBACK_LEVELS = listOf(NORMAL, BOOST_125, BOOST_15)

        fun activeLevels(hasLimiter: Boolean): List<BoostLevel> =
            if (hasLimiter) LIMITED_LEVELS else FALLBACK_LEVELS

        fun clampForLimiter(level: BoostLevel, hasLimiter: Boolean): BoostLevel {
            val allowed = activeLevels(hasLimiter)
            if (level in allowed) return level
            return if (!hasLimiter && level.gainMb > BOOST_15.gainMb) BOOST_15 else NORMAL
        }

        fun fromAction(action: String?): BoostLevel? =
            entries.firstOrNull { it.action == action }
    }
}
