package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("StreamTube", appName)
  }

  @Test
  fun `compact count and millis formatting work accurately`() {
    assertEquals("1.5K", com.example.ui.components.formatCompactCount(1500))
    assertEquals("2.0M", com.example.ui.components.formatCompactCount(2_000_000))
    assertEquals("1:25", com.example.ui.components.formatMillis(85_000L))
  }
}
