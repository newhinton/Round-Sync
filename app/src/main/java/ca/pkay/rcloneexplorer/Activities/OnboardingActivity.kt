package ca.pkay.rcloneexplorer.Activities

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.util.PermissionManager
import com.github.appintro.AppIntro2
import de.schuelken.cloudbridge.onboarding.IdentifiableAppIntroFragment
import de.schuelken.cloudbridge.onboarding.IdentifiableSwitchAppIntroFragment
import de.schuelken.cloudbridge.onboarding.SlideLeaveInterface
import de.schuelken.cloudbridge.onboarding.SlideSwitchCallback
import de.schuelken.cloudbridge.updates.UpdateChecker


class OnboardingActivity : AppIntro2(), SlideLeaveInterface, SlideSwitchCallback {

    companion object {
        private const val intro_v1_12_0_completed = "intro_v1_12_0_completed"
        private const val intro_v2_5_2_completed = "intro_v2_5_2_completed"
        private const val intro_cloudbridge_v1_completed = "intro_cloudbridge_v1_completed"

        private const val latest_intro = intro_cloudbridge_v1_completed

        private const val SLIDE_ID_WELCOME = "SLIDE_ID_WELCOME"
        private const val SLIDE_ID_THANKYOU = "SLIDE_ID_THANKYOU"
        private const val SLIDE_ID_PERMCHANGE = "SLIDE_ID_PERMCHANGE"
        private const val SLIDE_ID_STORAGE = "SLIDE_ID_STORAGE"
        private const val SLIDE_ID_NOTIFICATIONS = "SLIDE_ID_NOTIFICATIONS"
        private const val SLIDE_ID_BATTERY_OPTIMIZATION = "SLIDE_ID_BATTERY_OPTIMIZATION"
        private const val SLIDE_ID_ALARMS = "SLIDE_ID_ALARMS"
        private const val SLIDE_ID_SUCCESS = "SLIDE_ID_SUCCESS"
        private const val SLIDE_ID_UPDATECHECK = "SLIDE_ID_UPDATECHECK"

        fun completedIntro(context: Context): Boolean {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            return prefs.getBoolean(latest_intro, UpdateChecker(context).isManagedInstallation())
        }
    }

    private var mPermissions = PermissionManager(this)
    private lateinit var mPreferences: SharedPreferences

    private var color = R.color.intro_color1

    override fun onResume() {
        super.onResume()
        setImmersiveMode()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            WindowCompat.setDecorFitsSystemWindows(window, false)
        }
        val contentView = findViewById<View>(android.R.id.content)
        val initialL = contentView.paddingLeft
        val initialT = contentView.paddingTop
        val initialR = contentView.paddingRight
        val initialB = contentView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(contentView) { v, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(
                initialL + bars.left,
                initialT + bars.top,
                initialR + bars.right,
                initialB + bars.bottom
            )
            windowInsets
        }
        setImmersiveMode()
        showStatusBar(true)

        mPreferences = PreferenceManager.getDefaultSharedPreferences(this)
        isWizardMode = true
        isColorTransitionsEnabled = true

        // dont allow the intro to be bypassed
        isSystemBackButtonLocked = true


        val v1_12_0 = mPreferences.getBoolean(intro_v1_12_0_completed, false)
        val v2_5_2 = mPreferences.getBoolean(intro_v2_5_2_completed, false)
        val cb_v1 = mPreferences.getBoolean(intro_cloudbridge_v1_completed, false)

        if(v1_12_0 && !v2_5_2) {
            mPreferences.edit().putBoolean(getString(R.string.pref_key_app_updates), false).apply()
        }

        if (!cb_v1) {
            addSlide(
                IdentifiableAppIntroFragment.createInstance(
                    title = getString(R.string.intro_welcome_title),
                    description = getString(R.string.intro_welcome_description),
                    imageDrawable = R.drawable.undraw_hello,
                    backgroundColorRes = color,
                    id = SLIDE_ID_WELCOME,
                    callback = this
                ))
            switchColor()
            addSlide(
                IdentifiableAppIntroFragment.createInstance(
                    title = getString(R.string.intro_thankyou_title),
                    description = getString(R.string.intro_thankyou_description),
                    imageDrawable = R.drawable.undraw_the_world_is_mine,
                    backgroundColorRes = color,
                    id = SLIDE_ID_THANKYOU,
                    callback = this
                ))
            switchColor()
        } else {
            addSlide(
                IdentifiableAppIntroFragment.createInstance(
                    title = getString(R.string.intro_permission_changed_title),
                    description = getString(R.string.intro_permission_changed_description),
                    imageDrawable = R.drawable.undraw_completion,
                    backgroundColorRes = color,
                    id = SLIDE_ID_PERMCHANGE,
                    callback = this
                    ))
            switchColor()
        }


        if(!mPermissions.grantedStorage()) {
            addSlide(
                IdentifiableAppIntroFragment.createInstance(
                    title = getString(R.string.intro_storage_title),
                    description = getString(R.string.intro_storage_description),
                    imageDrawable = R.drawable.ic_intro_storage,
                    backgroundColorRes = color,
                    id = SLIDE_ID_STORAGE,
                    callback = this
                ))
            switchColor()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if(!mPermissions.grantedNotifications()) {
                addSlide(
                    IdentifiableAppIntroFragment.createInstance(
                        title = getString(R.string.intro_notifications_title),
                        description = getString(R.string.intro_notifications_description),
                        imageDrawable = R.drawable.undraw_post_online,
                        backgroundColorRes = color,
                        id = SLIDE_ID_NOTIFICATIONS,
                        callback = this
                    ))
                switchColor()
            }
        }

        //Todo: Check if that build version check can be removed because mPermissions checks it
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if(!mPermissions.grantedAlarms()) {
                addSlide(
                    IdentifiableAppIntroFragment.createInstance(
                        title = getString(R.string.intro_alarms_title),
                        description = getString(R.string.intro_alarms_description),
                        imageDrawable = R.drawable.undraw_time_management,
                        backgroundColorRes = color,
                        id = SLIDE_ID_ALARMS,
                        callback = this
                    ))
                switchColor()
            }
        }

        if(!mPermissions.grantedBatteryOptimizationExemption()) {
            addSlide(
                IdentifiableAppIntroFragment.createInstance(
                    title = getString(R.string.intro_battery_optimizations_title),
                    description = getString(R.string.intro_battery_optimizations_description),
                    imageDrawable = R.drawable.undraw_electricity,
                    backgroundColorRes = color,
                    id = SLIDE_ID_BATTERY_OPTIMIZATION,
                    callback = this
                ))
            switchColor()
        }

        val updatesAlreadyEnabled = mPreferences.getBoolean(getString(R.string.pref_key_app_updates), false)
        if(!UpdateChecker(this.applicationContext).isManagedInstallation() && !updatesAlreadyEnabled) {
            addSlide(
                IdentifiableSwitchAppIntroFragment.createInstance(
                    title = getString(R.string.intro_update_checks_title),
                    description = getString(R.string.intro_update_checks_description),
                    imageDrawable = R.drawable.undraw_update,
                    backgroundColorRes = color,
                    id = SLIDE_ID_UPDATECHECK,
                    callback = this,
                    switchCallback = this
                ))
            switchColor()
        }

        addSlide(
            IdentifiableAppIntroFragment.createInstance(
                title = getString(R.string.intro_success),
                description = getString(R.string.intro_successful_setup),
                imageDrawable = R.drawable.undraw_sync,
                backgroundColorRes = color,
                id = SLIDE_ID_SUCCESS,
                callback = this
            ))
        switchColor()
    }

    override fun onDonePressed(currentFragment: Fragment?) {
        PreferenceManager.getDefaultSharedPreferences(this)
            .edit()
            .putBoolean(intro_v1_12_0_completed, true)
            .putBoolean(intro_v2_5_2_completed, true)
            .putBoolean(intro_cloudbridge_v1_completed, true)
            .apply()
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private var mAlarmsRequested = false
    private var mOptimizationRequested = false
    private var mNotificationsRequested = false

    override fun allowSlideLeave(id: String): Boolean {
        return when(id) {
            SLIDE_ID_BATTERY_OPTIMIZATION -> mOptimizationRequested
            SLIDE_ID_ALARMS -> mAlarmsRequested
            SLIDE_ID_NOTIFICATIONS -> mNotificationsRequested
            SLIDE_ID_STORAGE -> mPermissions.grantedStorage()
            else -> true
        }
    }

    @SuppressLint("InlinedApi") // If the permission is not reqired, notificationPermission is null anyway.
    override fun onSlideLeavePrevented(id: String) {
        when(id) {
            SLIDE_ID_STORAGE -> mPermissions.requestStorage(this)
            SLIDE_ID_BATTERY_OPTIMIZATION -> {
                mPermissions.requestBatteryOptimizationException()
                mOptimizationRequested = true
            }
            SLIDE_ID_ALARMS -> {
                mPermissions.requestAlarms()
                mAlarmsRequested = true
            }
            SLIDE_ID_NOTIFICATIONS -> {
                notificationPermission?.launch(Manifest.permission.POST_NOTIFICATIONS)
                mNotificationsRequested = true
            }
            else -> {}
        }
    }

    private var notificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        mPermissions.registerInitialRequestNotificationPermission(this)
    } else {
        null
    }

    private fun switchColor() {
        if(color == R.color.intro_color1) {
            color = R.color.intro_color2
        } else {
            color = R.color.intro_color1
        }
    }

    override fun switchChanged(id: String, isChecked: Boolean) {
        when(id) {
            SLIDE_ID_UPDATECHECK -> {
                mPreferences.edit().putBoolean(getString(R.string.pref_key_app_updates), isChecked).apply()
            }
            else -> {}
        }
    }
}
