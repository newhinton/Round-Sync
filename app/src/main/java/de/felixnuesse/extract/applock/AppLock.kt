package de.felixnuesse.extract.applock

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.preference.PreferenceManager
import ca.pkay.rcloneexplorer.Activities.ShortcutServiceActivity
import ca.pkay.rcloneexplorer.R

/**
 * Locks the app behind biometric (or device credential) authentication.
 *
 * The app is considered locked as soon as no activity of the app is visible anymore
 * (app moved to background, screen turned off, ...). The next time one of our activities
 * is resumed, the [UnlockActivity] is shown on top of it until the user authenticates.
 */
object AppLock : Application.ActivityLifecycleCallbacks {

    /**
     * Biometrics with fallback to the device PIN/pattern/password.
     * This combination is supported on all API levels by androidx.biometric.
     */
    const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    private val APP_PACKAGES = listOf("ca.pkay.rcloneexplorer", "de.felixnuesse.extract")
    private val EXCLUDED_ACTIVITIES = setOf<Class<out Activity>>(
        UnlockActivity::class.java,
        // Invisible activity used by homescreen shortcuts to start tasks.
        ShortcutServiceActivity::class.java
    )

    private var startedActivities = 0

    @Volatile
    var isUnlocked = false
        private set

    fun install(application: Application) {
        application.registerActivityLifecycleCallbacks(this)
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
     * @return one of the BiometricManager.BIOMETRIC_* status codes.
     */
    fun canAuthenticate(context: Context): Int {
        return BiometricManager.from(context).canAuthenticate(AUTHENTICATORS)
    }

    fun markUnlocked() {
        isUnlocked = true
    }

    fun buildPromptInfo(context: Context): BiometricPrompt.PromptInfo {
        return BiometricPrompt.PromptInfo.Builder()
            .setTitle(context.getString(R.string.app_lock_prompt_title))
            .setSubtitle(context.getString(R.string.app_lock_prompt_subtitle))
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
    }

    private fun requiresUnlock(activity: Activity): Boolean {
        if (isUnlocked || !isEnabled(activity)) {
            return false
        }
        val clazz = activity.javaClass
        if (clazz in EXCLUDED_ACTIVITIES) {
            return false
        }
        return APP_PACKAGES.any { clazz.name.startsWith(it) }
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
    }

    override fun onActivityResumed(activity: Activity) {
        if (requiresUnlock(activity)) {
            val intent = Intent(activity, UnlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            activity.startActivity(intent)
            activity.overridePendingTransition(0, 0)
        }
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && !activity.isChangingConfigurations) {
            isUnlocked = false
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
