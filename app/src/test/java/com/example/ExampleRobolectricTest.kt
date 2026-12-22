package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `service starts foreground notification visible on lock screen with 4 buttons`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildService(
      VolumeBoostService::class.java,
      Intent(context, VolumeBoostService::class.java).apply {
        action = VolumeBoostService.ACTION_START
      }
    ).create().startCommand(0, 1)

    val service = controller.get()
    val notificationManager = context.getSystemService(NotificationManager::class.java)
    val channel = notificationManager.getNotificationChannel(VolumeBoostService.CHANNEL_ID)
    assertNotNull("Expected notification channel to exist", channel)
    assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    assertEquals(Notification.VISIBILITY_PUBLIC, channel.lockscreenVisibility)

    val shadowService = shadowOf(service)
    val notification = shadowService.lastForegroundNotification
    assertNotNull("Expected foreground notification", notification)
    assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    assertEquals(Notification.CATEGORY_TRANSPORT, notification.category)
    assertNotNull("Expected publicVersion for lock screen rendering", notification.publicVersion)
    assertTrue((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)

    val container = FrameLayout(context)
    val inflated = notification.contentView.apply(context, container)
    assertEquals("1", inflated.findViewById<TextView>(R.id.btn_boost_1).text.toString())
    assertEquals("1.25", inflated.findViewById<TextView>(R.id.btn_boost_125).text.toString())
    assertEquals("1.5", inflated.findViewById<TextView>(R.id.btn_boost_15).text.toString())
    assertEquals("X", inflated.findViewById<TextView>(R.id.btn_boost_exit).text.toString())

    controller.destroy()
  }

  @Test
  fun `exit action stops service and removes foreground notification`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildService(
      VolumeBoostService::class.java,
      Intent(context, VolumeBoostService::class.java).apply {
        action = BoostLevel.BOOST_15.action
      }
    ).create().startCommand(0, 1)

    val service = controller.get()
    service.onStartCommand(
      Intent(context, VolumeBoostService::class.java).apply {
        action = VolumeBoostService.ACTION_EXIT
      },
      0,
      2
    )

    assertTrue("Expected service to be stopped by self", shadowOf(service).isStoppedBySelf)
    controller.destroy()
  }
}
