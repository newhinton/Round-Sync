package de.felixnuesse.extract.applock

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.preference.PreferenceManager
import androidx.work.WorkManager
import ca.pkay.rcloneexplorer.Activities.ShortcutServiceActivity
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.VirtualContentProvider
import ca.pkay.rcloneexplorer.util.FLog
import ca.pkay.rcloneexplorer.workmanager.EphemeralWorker
import java.io.File
import java.util.concurrent.Executors

/**
 * Locks the app behind biometric (or device credential) authentication.
 *
 * Once no activity of the app is visible anymore (app moved to background, screen turned
 * off, ...), a configurable grace period starts. When it runs out the app is locked:
 * - the next time one of our activities is shown, [UnlockActivity] covers it until the
 *   user authenticates,
 * - the documents provider ([VirtualContentProvider]) stops serving remotes to other apps,
 * - the external cache (files downloaded for viewing or shared for uploading) is wiped.
 *
 * While the lock is enabled, all activities use FLAG_SECURE so their content does not show
 * up in the recent apps overview or in screenshots.
 */
object AppLock : Application.ActivityLifecycleCallbacks {

    private const val TAG = "AppLock"

    /**
     * Biometrics with fallback to the device PIN/pattern/password.
     * This combination is supported on all API levels by androidx.biometric.
     */
    const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    const val DEFAULT_GRACE_PERIOD_SECONDS = 90

    /** How long to wait before retrying a cache wipe that was postponed by pending uploads. */
    private const val CACHE_WIPE_RETRY_MS = 60_000L

    /**
     * Minimum grace period while the user is in an activity the app opened itself and expects
     * to come back from (system file picker, OAuth login in the browser, system settings, ...).
     * Bounded, so the app still locks if the user never comes back.
     */
    private const val EXTERNAL_ACTIVITY_GRACE_MS = 5 * 60_000L

    /**
     * [expectExternalActivity] only applies if the app actually goes to the background within
     * this time, so a launch that failed does not extend the next unrelated grace period.
     */
    private const val EXTERNAL_ACTIVITY_LAUNCH_WINDOW_MS = 3_000L

    private val APP_PACKAGES = listOf("ca.pkay.rcloneexplorer", "de.felixnuesse.extract")
    private val EXCLUDED_ACTIVITIES = setOf<Class<out Activity>>(
        UnlockActivity::class.java,
        // Invisible activity used by homescreen shortcuts to start tasks.
        ShortcutServiceActivity::class.java
    )

    private val handler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private lateinit var appContext: Context
    private var startedActivities = 0

    private val lockRunnable = Runnable { lockIfDue() }
    private val cacheWipeRetryRunnable = Runnable { wipeCacheAsync(wipeCutoff) }

    @Volatile
    var isUnlocked = false
        private set

    /** [SystemClock.elapsedRealtime] of the last [expectExternalActivity] call, 0 if none. */
    @Volatile
    private var externalActivityRequestedAt = 0L

    /**
     * When the grace period ends, in [SystemClock.elapsedRealtime] (keeps counting during deep
     * sleep). The handler only triggers the lock early; it is not reliable on its own because
     * Handler delays use uptime, which stops while the device sleeps, and cached processes
     * may be frozen. The deadline is therefore re-checked whenever the lock state matters.
     */
    @Volatile
    private var lockDeadline = Long.MAX_VALUE

    /** Wall clock time the app was last left, used to decide which cached files to wipe. */
    @Volatile
    private var backgroundedAt = 0L

    @Volatile
    private var wipeCutoff = 0L

    fun install(application: Application) {
        appContext = application.applicationContext
        application.registerActivityLifecycleCallbacks(this)
        // The process may have been killed during a grace period, before the cache was wiped.
        // Only wipe files from before this process started, so files that are being written
        // right now (e.g. by SharingActivity) are kept.
        if (isEnabled(appContext)) {
            wipeCacheAsync(System.currentTimeMillis())
        }
    }

    fun isEnabled(context: Context): Boolean {
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(R.string.pref_key_app_lock), false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean(context.getString(R.string.pref_key_app_lock), enabled)
            .apply()
    }

    /**
     * True if the lock is enabled and the user has not authenticated (or the grace period ran out).
     * Used by components that expose data without an activity, like the documents provider.
     */
    @JvmStatic
    fun isLocked(context: Context): Boolean {
        lockIfDue()
        return isEnabled(context) && !isUnlocked
    }

    fun gracePeriodMillis(context: Context): Long {
        val value = PreferenceManager.getDefaultSharedPreferences(context)
            .getString(context.getString(R.string.pref_key_app_lock_grace_period), null)
        val seconds = value?.toIntOrNull() ?: DEFAULT_GRACE_PERIOD_SECONDS
        return seconds.coerceAtLeast(0) * 1000L
    }

    /**
     * @return one of the BiometricManager.BIOMETRIC_* status codes.
     */
    fun canAuthenticate(context: Context): Int {
        return BiometricManager.from(context).canAuthenticate(AUTHENTICATORS)
    }

    @Synchronized
    fun markUnlocked() {
        handler.removeCallbacks(lockRunnable)
        lockDeadline = Long.MAX_VALUE
        val wasLocked = !isUnlocked
        isUnlocked = true
        if (wasLocked) {
            notifyDocumentsProvider()
        }
    }

    fun buildPromptInfo(context: Context): BiometricPrompt.PromptInfo {
        return BiometricPrompt.PromptInfo.Builder()
            .setTitle(context.getString(R.string.app_lock_prompt_title))
            .setSubtitle(context.getString(R.string.app_lock_prompt_subtitle))
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
    }

    /**
     * Call right before the app launches an activity of another app that the user is expected
     * to come back from, e.g. a file picker, the OAuth login or a system settings page.
     * Leaving the app this way does not lock it immediately, even with a grace period of 0.
     */
    @JvmStatic
    fun expectExternalActivity() {
        externalActivityRequestedAt = SystemClock.elapsedRealtime()
    }

    private fun consumeExternalActivityRequest(): Boolean {
        val requestedAt = externalActivityRequestedAt
        externalActivityRequestedAt = 0L
        return requestedAt != 0L &&
                SystemClock.elapsedRealtime() - requestedAt <= EXTERNAL_ACTIVITY_LAUNCH_WINDOW_MS
    }

    /**
     * Adds or removes FLAG_SECURE depending on whether the lock is enabled. Call again after
     * toggling the setting so the current screen is updated immediately.
     */
    fun applySecureFlag(activity: Activity) {
        if (!isAppActivity(activity)) {
            return
        }
        if (isEnabled(activity)) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** Locks the app if the grace period has run out. Safe to call from any thread. */
    @Synchronized
    private fun lockIfDue() {
        if (!isUnlocked || SystemClock.elapsedRealtime() < lockDeadline) {
            return
        }
        handler.removeCallbacks(lockRunnable)
        lockDeadline = Long.MAX_VALUE
        FLog.d(TAG, "Locking app")
        isUnlocked = false
        notifyDocumentsProvider()
        wipeCacheAsync(backgroundedAt)
    }

    private fun isAppActivity(activity: Activity): Boolean {
        val name = activity.javaClass.name
        return APP_PACKAGES.any { name.startsWith(it) }
    }

    private fun requiresUnlock(activity: Activity): Boolean {
        if (isUnlocked || !isEnabled(activity)) {
            return false
        }
        if (activity.javaClass in EXCLUDED_ACTIVITIES) {
            return false
        }
        return isAppActivity(activity)
    }

    private fun notifyDocumentsProvider() {
        if (!::appContext.isInitialized) {
            return
        }
        try {
            appContext.contentResolver.notifyChange(VirtualContentProvider.getRootUri(), null)
        } catch (e: Exception) {
            FLog.w(TAG, "Could not notify documents provider", e)
        }
    }

    /**
     * Deletes the external cache, which holds files downloaded for opening in other apps and
     * files shared into the app for uploading. Postponed while upload/download work is pending,
     * because that work may still read files from the cache. Update APKs are kept.
     *
     * @param cutoff only files last modified before this wall clock time are deleted, so files
     * that are still being written in the background are not pulled away underneath the writer.
     */
    private fun wipeCacheAsync(cutoff: Long) {
        if (!::appContext.isInitialized) {
            return
        }
        wipeCutoff = maxOf(wipeCutoff, cutoff)
        handler.removeCallbacks(cacheWipeRetryRunnable)
        ioExecutor.execute {
            if (isUnlocked || !isEnabled(appContext)) {
                return@execute
            }
            if (hasPendingEphemeralWork()) {
                FLog.d(TAG, "Transfers pending, postponing cache wipe")
                handler.postDelayed(cacheWipeRetryRunnable, CACHE_WIPE_RETRY_MS)
                return@execute
            }
            val cutoffNow = wipeCutoff
            appContext.externalCacheDirs.filterNotNull().forEach { dir ->
                dir.listFiles()?.forEach { child ->
                    if (!isUpdateApk(child)) {
                        deleteOlderThan(child, cutoffNow)
                    }
                }
            }
            FLog.d(TAG, "External cache wiped")
        }
    }

    /** Update APKs are downloaded by UpdateUserchoiceReceiver as roundsync_<version>-...apk */
    private fun isUpdateApk(file: File): Boolean {
        return file.isFile && file.name.startsWith("roundsync_") &&
                file.name.endsWith(".apk", ignoreCase = true)
    }

    private fun hasPendingEphemeralWork(): Boolean {
        return try {
            WorkManager.getInstance(appContext)
                .getWorkInfosByTag(EphemeralWorker::class.java.name)
                .get()
                .any { !it.state.isFinished }
        } catch (e: Exception) {
            FLog.w(TAG, "Could not query pending work, assuming there is some", e)
            true
        }
    }

    private fun deleteOlderThan(root: File, cutoff: Long) {
        root.walkBottomUp().forEach { file ->
            val delete = if (file.isDirectory) {
                file.list().isNullOrEmpty()
            } else {
                file.lastModified() < cutoff
            }
            if (delete && !file.delete()) {
                FLog.w(TAG, "Could not delete %s", file.name)
            }
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        applySecureFlag(activity)
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
        // Either we are back, or the launched activity was one of ours: nothing to wait for.
        externalActivityRequestedAt = 0L
        // The delayed lock may not have run (device asleep, process frozen); check the deadline.
        lockIfDue()
        // Back within the grace period: stay unlocked.
        handler.removeCallbacks(lockRunnable)
        lockDeadline = Long.MAX_VALUE
        if (requiresUnlock(activity)) {
            // Hide the content until the user is authenticated, so it does not flash
            // before UnlockActivity covers it.
            activity.window.decorView.visibility = View.INVISIBLE
            val intent = Intent(activity, UnlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            activity.startActivity(intent)
            activity.overridePendingTransition(0, 0)
        }
    }

    override fun onActivityResumed(activity: Activity) {
        applySecureFlag(activity)
        if (!requiresUnlock(activity)) {
            activity.window.decorView.visibility = View.VISIBLE
        }
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && !activity.isChangingConfigurations && isUnlocked) {
            var grace = gracePeriodMillis(activity)
            if (consumeExternalActivityRequest()) {
                grace = maxOf(grace, EXTERNAL_ACTIVITY_GRACE_MS)
            }
            backgroundedAt = System.currentTimeMillis()
            lockDeadline = SystemClock.elapsedRealtime() + grace
            if (grace == 0L) {
                lockIfDue()
            } else {
                handler.postDelayed(lockRunnable, grace)
            }
        }
    }

    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
