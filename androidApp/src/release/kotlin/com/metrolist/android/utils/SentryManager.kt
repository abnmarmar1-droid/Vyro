/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * VYRO Android privacy policy: diagnostic events stay on-device;
 * remote Sentry reporting is disabled.
 */

package com.metrolist.android.utils

import android.app.Application
import com.metrolist.shared.settings.Settings
import io.sentry.Sentry

object SentryManager {
    @Synchronized
    fun initialize(application: Application) {
        Settings.shared.sentryEnabled = false
        Sentry.close()
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        // Ignore legacy preferences so no UI or migration can re-enable uploads.
        Settings.shared.sentryEnabled = false
        Sentry.close()
    }

    suspend fun reportPlaybackClientStats() = Unit
}
