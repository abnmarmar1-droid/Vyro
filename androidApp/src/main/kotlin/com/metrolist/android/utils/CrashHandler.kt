/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.android.utils

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import com.metrolist.android.BuildConfig
import com.metrolist.android.ui.screens.CrashActivity
import com.metrolist.shared.crash.CrashLoopGuard
import com.metrolist.shared.crash.CrashReport
import com.metrolist.shared.crash.FatalCrashHandler
import com.metrolist.shared.crash.FileCrashStore
import com.metrolist.shared.settings.Settings
import java.io.File

/**
 * Crash capture for the VYRO process only.
 *
 * The handler is installed per VYRO process through [Thread.setDefaultUncaughtExceptionHandler], which Android
 * scopes to the calling app process. It never inspects other apps, their processes, data or logs. Reports stay
 * in private app storage; nothing is uploaded unless the user explicitly chooses to share or upload one.
 */
object CrashHandler {
    const val EXTRA_CRASH_ID = "crash_id"
    const val ACTION_LOGS = "com.metrolist.music.action.CRASH_LOGS"
    const val EXTRA_FAILED_PROCESS = "failed_process"

    private const val CRASH_UI_FAILED_MARKER = "crash_ui_failed"

    fun store(context: Context) = FileCrashStore(File(context.filesDir, "crashes"))

    /** Saves a redacted report. Returns its id, or null when it could not be written. Never throws. */
    fun record(
        context: Context,
        error: Throwable,
        thread: Thread = Thread.currentThread(),
    ): String? =
        runCatching {
            val report =
                runCatching { buildReport(context, error, thread) }.getOrElse {
                    // Even if collecting details fails, keep the exception itself.
                    CrashReport.create(
                        "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        "Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})",
                        error,
                    )
                }
            store(context).save(report)
            report.id
        }.getOrNull()

    private fun buildReport(
        context: Context,
        error: Throwable,
        thread: Thread,
    ): CrashReport {
        val runtime = Runtime.getRuntime()
        val megabyte = 1024L * 1024L
        val device =
            listOf(
                "Build type: ${if (BuildConfig.DEBUG) "debug" else "release"}",
                "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "Device: ${Build.MANUFACTURER} ${Build.MODEL}",
                "ABI: ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}",
                "Process: ${processLabel(context)}",
                "Heap: ${(runtime.totalMemory() - runtime.freeMemory()) / megabyte} MB used / ${runtime.maxMemory() / megabyte} MB max",
            )
        return CrashReport.create(
            version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            platform = "Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) / ${Build.MANUFACTURER} ${Build.MODEL} / ${thread.name}",
            error = error,
            threadName = thread.name,
            device = device,
        )
    }

    /** Process name relative to the package (e.g. "main", ":potoken") so reports carry no extra identifiers. */
    private fun processLabel(context: Context): String {
        val name =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                android.app.Application.getProcessName()
            } else {
                File("/proc/self/cmdline").readText().substringBefore('\u0000')
            }
        return name.removePrefix(context.packageName).ifEmpty { "main" }
    }

    fun launch(
        context: Context,
        id: String,
        terminateAfterHandoff: Boolean = false,
    ) {
        context.startActivity(
            Intent(context, CrashActivity::class.java).apply {
                putExtra(EXTRA_CRASH_ID, id)
                if (terminateAfterHandoff) putExtra(EXTRA_FAILED_PROCESS, Process.myPid())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            },
        )
    }

    fun logsIntent(context: Context): Intent = Intent(context, CrashActivity::class.java).setAction(ACTION_LOGS)

    /**
     * False when the process has crashed repeatedly within a short time. The report stays pending and is shown
     * the next time the user opens VYRO, instead of the crash screen re-opening on every automatic restart.
     */
    private fun mayOpenCrashScreen(
        context: Context,
        id: String,
    ): Boolean =
        runCatching {
            val reports = store(context).list()
            val now = reports.firstOrNull { it.id == id }?.timestamp ?: System.currentTimeMillis()
            CrashLoopGuard.shouldOpenCrashScreen(reports.filter { it.id != id }.map { it.timestamp }, now)
        }.getOrDefault(true)

    /**
     * Marks that the crash screen itself failed, so the next launch of it uses a plain Android-views fallback.
     * Installed only in the `:crash` process and it never opens another crash screen.
     */
    fun installCrashScreenGuard(context: Context) {
        val fallback = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val directory = File(context.filesDir, "crashes").apply { mkdirs() }
                File(directory, CRASH_UI_FAILED_MARKER).writeText(System.currentTimeMillis().toString())
            }
            fallback?.uncaughtException(thread, throwable)
        }
    }

    /** True once if the crash screen failed during its previous launch. Consumes the marker. */
    fun consumeCrashScreenFailure(context: Context): Boolean =
        runCatching {
            val marker = File(File(context.filesDir, "crashes"), CRASH_UI_FAILED_MARKER)
            marker.isFile && marker.delete()
        }.getOrDefault(false)

    fun install(context: Context) {
        val fallback = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(
            FatalCrashHandler(fallback) { thread, throwable ->
                val id = record(context, throwable, thread)
                if (id != null && mayOpenCrashScreen(context, id)) {
                    runCatching { launch(context, id) }
                }
                Thread({ runCatching { Settings.shared.flush() } }, "CrashSettingsFlush").apply {
                    isDaemon = true
                    start()
                    join(500)
                }
                fallback?.uncaughtException(thread, throwable)
            },
        )
    }
}
