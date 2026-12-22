package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun boostLevels_haveExpectedMultipliersAndGains() {
    assertEquals(1.0f, BoostLevel.NORMAL.multiplier)
    assertEquals(0, BoostLevel.NORMAL.gainMb)

    assertEquals(1.25f, BoostLevel.BOOST_125.multiplier)
    assertTrue(BoostLevel.BOOST_125.gainMb > BoostLevel.NORMAL.gainMb)

    assertEquals(1.5f, BoostLevel.BOOST_15.multiplier)
    assertTrue(BoostLevel.BOOST_15.gainMb > BoostLevel.BOOST_125.gainMb)
  }

  @Test
  fun boostLevels_resolveFromAction() {
    assertEquals(BoostLevel.NORMAL, BoostLevel.fromAction(BoostLevel.NORMAL.action))
    assertEquals(BoostLevel.BOOST_125, BoostLevel.fromAction(BoostLevel.BOOST_125.action))
    assertEquals(BoostLevel.BOOST_15, BoostLevel.fromAction(BoostLevel.BOOST_15.action))
    assertNull(BoostLevel.fromAction("com.example.action.UNKNOWN"))
    assertNull(BoostLevel.fromAction(null))
  }
}
