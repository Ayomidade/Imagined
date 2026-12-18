package com.ayomidade.journal.android

import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class ExampleRobolectricTest {

    @Test
    fun appMetadataAndAdaptiveIconsResolve() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Velora", context.getString(R.string.app_name))
        assertTrue(
            "Expected VeloraApplication instance",
            context.applicationContext is VeloraApplication,
        )
        val launcher = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
        val roundLauncher = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)
        assertTrue("Expected adaptive ic_launcher", launcher is AdaptiveIconDrawable)
        assertTrue("Expected adaptive ic_launcher_round", roundLauncher is AdaptiveIconDrawable)
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_splash_mark))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_notification_velora))
    }
}
