package ca.pkay.rcloneexplorer.RemoteConfig

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import ca.pkay.rcloneexplorer.Rclone
import android.os.AsyncTask
import ca.pkay.rcloneexplorer.R
import android.widget.Toast
import android.content.Intent
import android.view.View
import ca.pkay.rcloneexplorer.Activities.MainActivity
import ca.pkay.rcloneexplorer.BuildConfig
import ca.pkay.rcloneexplorer.util.FLog
import java.util.ArrayList

@SuppressLint("StaticFieldLeak")
class ConfigCreate internal constructor(
    options: ArrayList<String>?,
    formView: View,
    authView: View,
    context: Context,
    rclone: Rclone,
    private val providerType: String = ""
) : AsyncTask<Void?, Void?, Boolean>() {
    private val options: ArrayList<String>
    private var process: Process? = null
    private val mContext: Context
    private val mRclone: Rclone
    private val mFormView: View
    private val mAuthView: View

    companion object {
        private const val TAG = "ConfigCreate"
    }

    init {
        this.options = ArrayList(options)
        mFormView = formView
        mAuthView = authView
        mContext = context
        mRclone = rclone
    }

    override fun onPreExecute() {
        super.onPreExecute()
        mAuthView.visibility = View.VISIBLE
        mFormView.visibility = View.GONE
        mFormView.rootView?.findViewById<View>(R.id.editor_actions)?.visibility = View.GONE
    }

    override fun doInBackground(vararg params: Void?): Boolean {
        return if (providerType.equals("internxt", ignoreCase = true)) {
            createInternxtWithTwoFactor()
        } else {
            OauthHelper.createOptionsWithOauth(options, mRclone, mContext)
        }
    }

    /**
     * Creates an Internxt remote with 2FA support.
     * Uses manual buffer reading to handle both 2FA and non-2FA accounts.
     * 
     * Flow:
     * 1. Ask user for Auth Method (Temporary vs Auto-Login)
     * 2. If Auto-Login: Ask for TOTP Secret (Seed) and add to options
     * 3. rclone authenticates with email/password (+ totp_secret if provided)
     * 4. If 2FA enabled: prompts "Two-factor authentication code" -> show dialog
     * 5. Shows "Keep this" confirmation -> respond with 'y'
     */
    private fun createInternxtWithTwoFactor(): Boolean {
        FLog.d(TAG, "=== INTERNXT AUTH START ===")

        // Step 0: Ask for Auth Method (Temporary vs Auto-Login)
        val authMethod = getAuthPreferenceFromUser()
        if (authMethod == "CANCEL") {
             return false
        }

        if (authMethod == "PERMANENT") {
            val totpSecret = getTOTPSecretFromUser()
            if (totpSecret.isEmpty()) {
                // User cancelled or entered empty string
                return false
            }
            // Add totp_secret to options
            options.add("totp_secret")
            options.add(totpSecret)
            FLog.d(TAG, "Added totp_secret to options")
        }
        
        // Step 1: Create the remote entry with --no-interaction so the backend's Config()
        // function (which does interactive login) is NOT triggered. We just save email/pass/
        // totp_secret as raw key-value pairs. The real interactive login happens in Step 2.
        FLog.d(TAG, "Step 1: Running config create (no-interaction)...")
        process = mRclone.configCreateNoInteract(options)
        if (process == null) {
            FLog.e(TAG, "Step 1 FAILED: process is null")
            return false
        }
        
        val createProc = process!!
        FLog.d(TAG, "Step 1: Waiting for config create to finish...")
        
        // Drain output to prevent blocking
        Thread {
            try {
                createProc.inputStream.bufferedReader().forEachLine { }
            } catch (e: Exception) {}
        }.start()
        Thread {
            try {
                createProc.errorStream.bufferedReader().forEachLine { }
            } catch (e: Exception) {}
        }.start()
        
        try {
            val finished = waitForCompat(createProc, 60_000L)
            val exitCode = if (finished) createProc.exitValue() else -1
            FLog.d(TAG, "Step 1 finished=%s, exitCode=%d", finished, exitCode)
            if (exitCode != 0) {
                if (!finished) destroyCompat(createProc)
                FLog.e(TAG, "Step 1 failed with exit code %d", exitCode)
                return false
            }
        } catch (e: Exception) {
            FLog.e(TAG, "Step 1 EXCEPTION", e)
            destroyCompat(createProc)
            return false
        }
        
        // Extract remote name from options (first element)
        val remoteName = if (options.isNotEmpty()) options[0] else {
            FLog.e(TAG, "ERROR: options empty, cannot get remote name")
            return false
        }
        FLog.d(TAG, "Step 2: Running config reconnect...")
        
        // Step 2: Run config reconnect to complete the interactive auth
        return runConfigReconnect(remoteName)
    }
    
    /**
     * Runs config reconnect to complete Internxt authentication.
     * Handles both 2FA and mnemonic confirmation interactively.
     */
    private fun runConfigReconnect(remoteName: String): Boolean {
        var state = ""
        var result = ""
        var isDone = false

        while (!isDone && !isCancelled) {
            val options = arrayListOf("--non-interactive", "--no-obscure")
            if (state.isNotEmpty()) {
                options.add("--continue")
                options.add("--state=$state")
                options.add("--result=$result")
            }
            options.add("--")
            options.add(remoteName)

            FLog.d(TAG, "Running Internxt config update")
            val proc = mRclone.config("update", options) ?: return false
            process = proc
            if (isCancelled) {
                destroyCompat(proc)
                return false
            }

            val jsonOutput = java.lang.StringBuilder()
            // Read stdout (JSON output from rclone)
            val outputReader = Thread {
                val reader = java.io.BufferedReader(java.io.InputStreamReader(proc.inputStream))
                try {
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        jsonOutput.append(line).append("\n")
                    }
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) {
                        FLog.d(TAG, "Output reader error: %s", e.message)
                    }
                }
            }

            // Drain stderr without retaining sensitive auth output.
            val errorReader = Thread {
                val reader = java.io.BufferedReader(java.io.InputStreamReader(proc.errorStream))
                try {
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        // Keep draining so rclone cannot block on a full pipe.
                    }
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) {
                        FLog.d(TAG, "Error reader error: %s", e.message)
                    }
                }
            }

            outputReader.start()
            errorReader.start()

            val completed = waitForCompat(proc, 120_000L)
            outputReader.join(1000)
            errorReader.join(1000)

            if (isCancelled) {
                destroyCompat(proc)
                return false
            }

            if (!completed) {
                FLog.e(TAG, "Config update timed out")
                destroyCompat(proc)
                return false
            }

            val exitCode = proc.exitValue()
            if (exitCode != 0) {
                FLog.e(TAG, "rclone config update failed with exit code %d", exitCode)
                return false
            }

            val jsonStr = jsonOutput.toString().trim()
            if (jsonStr.isEmpty()) {
                // Empty JSON means complete
                isDone = true
                FLog.d(TAG, "Config state machine finished successfully")
                break
            }

            try {
                val json = org.json.JSONObject(jsonStr)
                state = json.optString("State", "")
                
                if (state.isEmpty()) {
                    isDone = true
                    FLog.d(TAG, "Config state machine reached terminal state")
                    break
                }

                val optionObj = json.optJSONObject("Option")
                if (optionObj != null) {
                    val helpText = optionObj.optString("Help", "")
                    
                    if (helpText.contains("Two-factor authentication code", ignoreCase = true)) {
                        FLog.d(TAG, "JSON requested 2FA")
                        result = getTwoFactorCodeFromUser()
                    } else if (helpText.contains("password", ignoreCase = true)) {
                        result = "" 
                        FLog.d(TAG, "JSON requested password prompt")
                    } else {
                        // Any other prompt, default to empty
                        result = ""
                    }
                } else {
                    // No Option object, meaning it's a Goto State (like {"State": "login"}).
                    result = ""
                }
            } catch (e: Exception) {
                FLog.e(TAG, "Failed to parse rclone JSON output", e)
                return false
            }
        }
        return isDone && !isCancelled
    }

    private fun findActivity(ctx: Context): Activity? {
        var current: Context? = ctx
        while (current is ContextWrapper) {
            if (current is Activity) {
                return current
            }
            current = current.baseContext
        }
        return null
    }

    private fun isUiAvailable(): Boolean {
        val activity = findActivity(mContext) ?: return false
        return !activity.isFinishing && !activity.isDestroyed
    }

    private fun getAuthPreferenceFromUser(): String {
        val latch = java.util.concurrent.CountDownLatch(1)
        var choice = "CANCEL"

        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (!isUiAvailable() || isCancelled) {
                latch.countDown()
                return@post
            }
            val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(mContext)
            builder.setTitle(R.string.internxt_auth_method_title)

            
            val options = arrayOf(
                mContext.getString(R.string.internxt_auth_option_temp),
                mContext.getString(R.string.internxt_auth_option_perm)
            )
            
            builder.setItems(options) { dialog, which ->
                if (which == 0) {
                    choice = "TEMPORARY"
                } else {
                    choice = "PERMANENT"
                }
                latch.countDown()
            }
            
            builder.setNegativeButton(android.R.string.cancel) { _, _ ->
                latch.countDown()
            }
            builder.setCancelable(false)
            try {
                builder.show()
            } catch (e: Exception) {
                FLog.e(TAG, "Failed to show auth preference dialog", e)
                latch.countDown()
            }
        }

        try {
            latch.await(5, java.util.concurrent.TimeUnit.MINUTES)
        } catch (e: Exception) {
            FLog.e(TAG, "Error waiting for user auth preference", e)
        }
        return choice
    }

    private fun getTOTPSecretFromUser(): String {
        val latch = java.util.concurrent.CountDownLatch(1)
        var secret = ""
        
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (!isUiAvailable() || isCancelled) {
                latch.countDown()
                return@post
            }
            val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(mContext)
            builder.setTitle(R.string.internxt_totp_secret_title)
            builder.setMessage(R.string.internxt_totp_secret_message)
            
            val inputLayout = com.google.android.material.textfield.TextInputLayout(mContext)
            inputLayout.hint = mContext.getString(R.string.internxt_totp_secret_hint)
            
            val input = com.google.android.material.textfield.TextInputEditText(mContext)
            input.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            inputLayout.addView(input)
            
            val padding = (16 * mContext.resources.displayMetrics.density).toInt()
            inputLayout.setPadding(padding, 0, padding, 0)
            builder.setView(inputLayout)
            
            builder.setPositiveButton(android.R.string.ok) { _, _ ->
                secret = input.text?.toString()?.trim() ?: ""
                latch.countDown()
            }
            builder.setNegativeButton(android.R.string.cancel) { _, _ ->
                latch.countDown()
            }
            builder.setCancelable(false)
            try {
                builder.show()
            } catch (e: Exception) {
                FLog.e(TAG, "Failed to show TOTP secret dialog", e)
                latch.countDown()
            }
        }
        
        try {
            latch.await(5, java.util.concurrent.TimeUnit.MINUTES)
        } catch (e: Exception) {
            FLog.e(TAG, "Error waiting for user TOTP secret", e)
        }
        return secret
    }

    private fun getTwoFactorCodeFromUser(): String {
        val latch = java.util.concurrent.CountDownLatch(1)
        var code = ""
        
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (!isUiAvailable() || isCancelled) {
                latch.countDown()
                return@post
            }
            val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(mContext)
            builder.setTitle(R.string.internxt_2fa_title)
            builder.setMessage(R.string.internxt_2fa_message)
            
            val inputLayout = com.google.android.material.textfield.TextInputLayout(mContext)
            inputLayout.hint = mContext.getString(R.string.internxt_2fa_hint)
            
            val input = com.google.android.material.textfield.TextInputEditText(mContext)
            input.inputType = android.text.InputType.TYPE_CLASS_NUMBER
            inputLayout.addView(input)
            
            val padding = (16 * mContext.resources.displayMetrics.density).toInt()
            inputLayout.setPadding(padding, 0, padding, 0)
            builder.setView(inputLayout)
            
            builder.setPositiveButton(android.R.string.ok) { _, _ ->
                code = input.text?.toString()?.trim() ?: ""
                latch.countDown()
            }
            builder.setNegativeButton(android.R.string.cancel) { _, _ ->
                latch.countDown()
            }
            builder.setCancelable(false)
            try {
                builder.show()
            } catch (e: Exception) {
                FLog.e(TAG, "Failed to show 2FA code dialog", e)
                latch.countDown()
            }
        }
        
        try {
            latch.await(5, java.util.concurrent.TimeUnit.MINUTES)
        } catch (e: Exception) {
            FLog.e(TAG, "Error waiting for user input", e)
        }
        return code
    }

    override fun onCancelled() {
        super.onCancelled()
        mFormView.visibility = View.VISIBLE
        mFormView.rootView?.findViewById<View>(R.id.editor_actions)?.visibility = View.VISIBLE
        process?.destroy()
    }

    override fun onPostExecute(success: Boolean) {
        super.onPostExecute(success)
        if (!success) {
            Toast.makeText(
                mContext,
                mContext.getString(R.string.error_creating_remote),
                Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(
                mContext,
                mContext.getString(R.string.remote_creation_success),
                Toast.LENGTH_SHORT).show()
        }
        val intent = Intent(mContext, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mContext.startActivity(intent)
    }

    private fun waitForCompat(proc: Process, timeoutMs: Long): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            return proc.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                proc.exitValue()
                return true
            } catch (_: IllegalThreadStateException) {
                Thread.sleep(50L)
            }
        }
        return false
    }

    private fun destroyCompat(proc: Process) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            proc.destroyForcibly()
        } else {
            proc.destroy()
        }
    }
}
