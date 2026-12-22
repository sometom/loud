package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun activeLevels_matchLimiterAvailability() {
    assertEquals(
      listOf(BoostLevel.NORMAL, BoostLevel.BOOST_2, BoostLevel.BOOST_3),
      BoostLevel.activeLevels(hasLimiter = true)
    )
    assertEquals(
      listOf(BoostLevel.NORMAL, BoostLevel.BOOST_125, BoostLevel.BOOST_15),
      BoostLevel.activeLevels(hasLimiter = false)
    )
  }

  @Test
  fun clampForLimiter_enforcesSafeMaximumWithoutLimiter() {
    assertEquals(BoostLevel.NORMAL, BoostLevel.clampForLimiter(BoostLevel.NORMAL, hasLimiter = false))
    assertEquals(BoostLevel.BOOST_125, BoostLevel.clampForLimiter(BoostLevel.BOOST_125, hasLimiter = false))
    assertEquals(BoostLevel.BOOST_15, BoostLevel.clampForLimiter(BoostLevel.BOOST_15, hasLimiter = false))
    assertEquals(BoostLevel.BOOST_15, BoostLevel.clampForLimiter(BoostLevel.BOOST_2, hasLimiter = false))
    assertEquals(BoostLevel.BOOST_15, BoostLevel.clampForLimiter(BoostLevel.BOOST_3, hasLimiter = false))

    assertEquals(BoostLevel.BOOST_2, BoostLevel.clampForLimiter(BoostLevel.BOOST_2, hasLimiter = true))
    assertEquals(BoostLevel.BOOST_3, BoostLevel.clampForLimiter(BoostLevel.BOOST_3, hasLimiter = true))
    assertEquals(BoostLevel.NORMAL, BoostLevel.clampForLimiter(BoostLevel.BOOST_125, hasLimiter = true))
  }

  @Test
  fun boostLevels_resolveFromAction() {
    for (level in BoostLevel.entries) {
      assertEquals(level, BoostLevel.fromAction(level.action))
    }
    assertNull(BoostLevel.fromAction("com.example.action.UNKNOWN"))
    assertNull(BoostLevel.fromAction(null))
  }
}
