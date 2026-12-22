package com.example

/**
 * Supported loudness multipliers and their corresponding target gains in millibels (mB).
 *
 * Perceptual loudness roughly doubles every +10 dB, so gainDb = 10 * log2(multiplier):
 * - 1.00x ->    0 mB (+0.0 dB, normal/disabled)
 * - 1.25x ->  322 mB (+3.2 dB)
 * - 1.50x ->  585 mB (+5.9 dB)
 */
enum class BoostLevel(
    val multiplier: Float,
    val gainMb: Int,
    val action: String,
    val requestCode: Int,
    val statusResId: Int
) {
    NORMAL(
        multiplier = 1.0f,
        gainMb = 0,
        action = "com.example.action.BOOST_1",
        requestCode = 100,
        statusResId = R.string.status_normal
    ),
    BOOST_125(
        multiplier = 1.25f,
        gainMb = 322,
        action = "com.example.action.BOOST_125",
        requestCode = 125,
        statusResId = R.string.status_boost_125
    ),
    BOOST_15(
        multiplier = 1.5f,
        gainMb = 585,
        action = "com.example.action.BOOST_15",
        requestCode = 150,
        statusResId = R.string.status_boost_15
    );

    companion object {
        fun fromAction(action: String?): BoostLevel? =
            entries.firstOrNull { it.action == action }
    }
}
