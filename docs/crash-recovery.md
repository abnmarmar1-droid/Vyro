# Crash recovery

## Database downgrades

The version guard rejects a successfully read newer database version. Missing, corrupt, locked or unreadable databases continue into normal initialization/recovery. The probe never repairs or replaces a database.

Android legacy migration recovery can preserve the unreadable original under `files/legacy-library-recovery/` before continuing with an empty library. Acknowledging a downgrade report cannot open an incompatible database; a compatible app is required.

## Reports

Crash storage is independent of Room and settings. Android uses `files/crashes`, desktop uses the XDG data directory's `metrolist/crashes`, and iOS uses Application Support's `metrolist/crashes`.

Reports record timestamp, app version, platform/device and stack trace. Since stage 04 they also record the exception type, its message, the deepest root cause, the failing thread and, on Android, minimal device facts (OS version/API, manufacturer and model, primary ABI, process label, heap use, build type). No device identifiers, accounts, installed-app lists or other apps' data are collected. New fields have defaults, so reports from older builds still load.

The store keeps the newest 50 and limits stack traces to 256 KiB of characters. It redacts credentials, authorization headers, cookie tails, e-mail addresses and signed URL queries before atomic publication. Unreadable, truncated or oversized records are ignored and removed on the next save; a damaged pending marker is dropped instead of blocking startup, and acknowledging or listing reports never throws. Files stay private until the user explicitly shares or uploads a report; sharing and uploading each ask for confirmation first.

Crash UI and export labels use base English resources so maintainers can read reports across locales. Keep the [non-translatable crash keys](strings.md#translation-mechanics) separate from generic translated actions.

Crash screens ask users to share the report link or log instead of a screenshot. While visible, Android 14+ observes the activity's screen-capture callback, iOS observes screenshot notifications, and desktop handles Print Screen only in the focused crash window. Older Android versions and desktop OS screenshot tools have no detector. The shared alert reuses copy and share/export actions without uploading reports. In the saved-report list, it uses the selected report or the newest report when none is selected.

## Android handoff

`App.attachBaseContext` installs handling before locale and startup. A pending fatal report bypasses normal initialization. Startup failures save the first report, stop remaining setup and cancel waiting database readers.

The launcher waits for focus and opens private `CrashActivity` in `:crash`. Recovery acknowledges the report before rendering and terminates the damaged main process. The separate public logs entry forwards no caller extras. Recovery avoids ordinary application initialization and can check/install updates independently.

If the process crashes three times within 60 seconds (for example a sticky service that Android restarts), the crash screen stops opening automatically. The report stays pending and is shown the next time the user opens VYRO. If the Compose crash screen itself fails, the next launch of it uses a plain Android-views screen that can still show, copy and restart.

Background uncaught failures may be unable to open an activity immediately. The next launcher start handles the pending report. The recovery process does not install another recovery handler.

## Desktop handoff

The default handler covers uncaught thread, coroutine and AWT errors. It saves the report and offers Reload or Let it crash in Swing. Reload acknowledges and relaunches normally. Let it crash, closing or Escape keeps the report pending and launches a fresh recovery JVM with `--crash-report <id>`.

Headless operation or prompt failure takes the recovery path. The damaged process halts without Compose/database cleanup. The recovery window does not initialize Room, Koin or settings. It initializes Compose only if Print Screen opens the shared screenshot alert. Restart strips recovery arguments and preserves the launcher path/JVM options needed for the installation.

## Settings recovery

Startup repairs legacy enum names even when the settings migration marker is current. Valid ordinals stay unchanged. Unreadable names use the preference's declared default.

Desktop validates main and pending properties snapshots. It preserves corrupt bytes in unique `.corrupt-<timestamp>-<unique>.bak` files, then uses a valid pending snapshot, a valid main file or defaults. It never accepts partial parser output.

If preserving or reading an original fails, keep it and block replacement for that process. Skip migrations that would overwrite an unpreserved file. Encrypted backups retain encrypted bytes. POSIX files use owner-only permissions; Windows retains profile access controls.

Settings writers publish complete snapshots through synced temporary files and atomic replacement where supported. Preserve pending writes on failure. `Properties.store(OutputStream)` and `load(InputStream)` handle Windows paths and Unicode; do not repair them with raw-text substitutions.

Recovery logs file names and exception types, never keys, values, decrypted data or exception messages. Backups can contain credentials and must stay private. See [desktop credentials](desktop.md#credentials-and-settings-files).

## iOS limits

Kotlin and Objective-C exception handlers save a redacted report and pending marker. On the next launch, normal initialization waits until the report list closes. Closing acknowledges it; clearing logs does not delete the library.

iOS cannot safely present UI in a terminating process or restart itself. Native signals, Swift traps, watchdog/OOM termination and failures before entry require OS diagnostics or, on stable releases with consent, Sentry diagnostics. Nightlies never send Sentry reports. In-app updating is unavailable.

## Verification

Run affected [platform checks](checks.md#platform-checks). Use disposable profiles, preserving database files and sidecars. Check startup failure, pending-report restart, downgrade rejection, corrupt settings, failed backup creation and export redaction. Verify native process handoff and Windows file locking on their platforms; backend tests cannot establish those behaviors.
