package com.lifecamera.app.ui.detail

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 验证 [ShareCardStylePreference] 在真实 Android SharedPreferences 上的读写与默认回退行为。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ShareCardStylePreferenceTest {

    private lateinit var appContext: Application

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        ShareCardStylePreference.clearForTests(appContext)
    }

    @Test
    fun defaultsToWarmCottonAndPersistsSelectedStyleAcrossReads() {
        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.readPreferredStyle(appContext))

        ShareCardStylePreference.savePreferredStyle(appContext, ShareCardStyle.DARKROOM_VINYL)
        assertEquals(ShareCardStyle.DARKROOM_VINYL, ShareCardStylePreference.readPreferredStyle(appContext))

        ShareCardStylePreference.savePreferredStyle(appContext, ShareCardStyle.WARM_COTTON)
        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.readPreferredStyle(appContext))
    }

    @Test
    fun fallsBackToWarmCottonWhenStoredValueIsCorrupted() {
        appContext.getSharedPreferences(ShareCardStylePreference.PREFS_NAME, Application.MODE_PRIVATE)
            .edit()
            .putString(ShareCardStylePreference.KEY_PREFERRED_STYLE, "LEGACY_INVALID_SKIN")
            .apply()

        assertEquals(ShareCardStyle.WARM_COTTON, ShareCardStylePreference.readPreferredStyle(appContext))
    }
}
