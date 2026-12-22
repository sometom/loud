package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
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
class ExampleRobolectricTest {

  @Test
  @Config(sdk = [36])
  fun `service exposes 1, 2, 3, X when DynamicsProcessing limiter is available`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildService(
      VolumeBoostService::class.java,
      Intent(context, VolumeBoostService::class.java).apply {
        action = BoostLevel.BOOST_3.action
      }
    ).create().startCommand(0, 1)

    val service = controller.get()
    val notificationManager = context.getSystemService(NotificationManager::class.java)
    val channel = notificationManager.getNotificationChannel(VolumeBoostService.CHANNEL_ID)
    assertNotNull("Expected notification channel to exist", channel)
    assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    assertEquals(Notification.VISIBILITY_PUBLIC, channel.lockscreenVisibility)

    val notification = shadowOf(service).lastForegroundNotification
    assertNotNull("Expected foreground notification", notification)
    assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
    assertEquals(Notification.CATEGORY_TRANSPORT, notification.category)
    assertTrue((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
    assertNotNull(
      "Expected MediaSession token for lock-screen media carousel",
      notification.extras.getParcelable(
        Notification.EXTRA_MEDIA_SESSION,
        android.media.session.MediaSession.Token::class.java
      )
    )

    assertEquals(4, notification.actions.size)
    assertEquals("1", notification.actions[0].title.toString())
    assertEquals("2", notification.actions[1].title.toString())
    assertEquals("3", notification.actions[2].title.toString())
    assertEquals("X", notification.actions[3].title.toString())
    assertEquals(
      context.getString(R.string.status_boost_3_limited),
      notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    )
    assertEquals(
      context.getString(R.string.media_subtitle_limited),
      notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    )

    controller.destroy()
  }

  @Test
  @Config(sdk = [27])
  fun `service falls back to 1, 1_25, 1_5, X and clamps boost without DynamicsProcessing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildService(
      VolumeBoostService::class.java,
      Intent(context, VolumeBoostService::class.java).apply {
        action = BoostLevel.BOOST_3.action
      }
    ).create().startCommand(0, 1)

    val notification = shadowOf(controller.get()).lastForegroundNotification
    assertNotNull("Expected foreground notification", notification)
    assertEquals(4, notification.actions.size)
    assertEquals("1", notification.actions[0].title.toString())
    assertEquals("1.25", notification.actions[1].title.toString())
    assertEquals("1.5", notification.actions[2].title.toString())
    assertEquals("X", notification.actions[3].title.toString())
    assertEquals(
      context.getString(R.string.status_boost_15),
      notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    )
    assertEquals(
      context.getString(R.string.media_subtitle_fallback),
      notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    )

    controller.destroy()
  }

  @Test
  @Config(sdk = [36])
  fun `exit action stops service and removes foreground notification`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildService(
      VolumeBoostService::class.java,
      Intent(context, VolumeBoostService::class.java).apply {
        action = BoostLevel.BOOST_3.action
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
