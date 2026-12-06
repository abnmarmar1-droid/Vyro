package com.metrolist.android.utils

import android.app.Application
import com.metrolist.shared.settings.Settings

/** Debug builds also keep diagnostics local and do not collect remote-reporting consent. */
object SentryManager {
    fun initialize(application: Application) {
        Settings.shared.sentryEnabled = false
    }

    suspend fun reportPlaybackClientStats() = Unit

    fun setEnabled(enabled: Boolean) {
        Settings.shared.sentryEnabled = false
    }
}
