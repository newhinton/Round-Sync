package de.felixnuesse.extract.applock

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.RuntimeConfiguration
import ca.pkay.rcloneexplorer.databinding.ActivityUnlockBinding
import ca.pkay.rcloneexplorer.util.ActivityHelper
import es.dmoral.toasty.Toasty

/**
 * Opaque screen shown on top of the app while it is locked.
 * Requests biometric/device credential authentication and finishes itself on success.
 */
class UnlockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityUnlockBinding
    private lateinit var biometricPrompt: BiometricPrompt
    private var promptOnResume = true

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(RuntimeConfiguration.attach(this, newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityHelper.applyTheme(this)
        binding = ActivityUnlockBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Leaving the lock screen must not reveal the app content behind it.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishAffinity()
            }
        })

        biometricPrompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    AppLock.markUnlocked()
                    finishUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    binding.unlockStatus.text = errString
                }
            })

        binding.unlockButton.setOnClickListener { authenticate() }
        promptOnResume = savedInstanceState == null
    }

    override fun onResume() {
        super.onResume()
        if (AppLock.isUnlocked || !AppLock.isEnabled(this)) {
            finishUnlocked()
            return
        }
        if (promptOnResume) {
            promptOnResume = false
            authenticate()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            // Re-prompt automatically when the user comes back to the app.
            promptOnResume = true
        }
    }

    private fun authenticate() {
        when (AppLock.canAuthenticate(this)) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                binding.unlockStatus.text = ""
                biometricPrompt.authenticate(AppLock.buildPromptInfo(this))
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
                // Neither biometrics nor a device credential are set up anymore. Without them
                // the device itself is unprotected, so keeping the user locked out is pointless.
                AppLock.setEnabled(this, false)
                AppLock.markUnlocked()
                Toasty.warning(this, getString(R.string.app_lock_disabled_no_credentials), Toast.LENGTH_LONG, true).show()
                finishUnlocked()
            }
            else -> binding.unlockStatus.setText(R.string.app_lock_unavailable)
        }
    }

    private fun finishUnlocked() {
        finish()
        overridePendingTransition(0, 0)
    }
}
