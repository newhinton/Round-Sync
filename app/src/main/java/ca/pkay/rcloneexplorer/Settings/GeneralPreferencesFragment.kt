package ca.pkay.rcloneexplorer.Settings

import android.content.DialogInterface
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import ca.pkay.rcloneexplorer.AppShortcutsHelper
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.util.FLog
import ca.pkay.rcloneexplorer.util.ProxyPasswordStore
import ca.pkay.rcloneexplorer.workmanager.EphemeralTaskManager
import ca.pkay.rcloneexplorer.workmanager.SyncManager
import android.text.format.Formatter
import de.schuelken.cloudbridge.cache.CacheManager
import de.schuelken.cloudbridge.extensions.TAG
import de.schuelken.cloudbridge.settings.language.LanguagePicker
import de.schuelken.cloudbridge.settings.preferences.FilesizePreference

class GeneralPreferencesFragment : PreferenceFragmentCompat() {


    private lateinit var sharedPreferences: SharedPreferences


    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (!showMaterialListPreference(preference)) super.onDisplayPreferenceDialog(preference)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_general_preferences, rootKey)
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(requireContext())
        requireActivity().title = getString(R.string.pref_header_general)


        val thumbnailKey = getString(R.string.pref_key_thumbnail_size_limit)
        val thumbnailSizePreference = findPreference(thumbnailKey) as FilesizePreference?
        thumbnailSizePreference?.summaryProvider =
            Preference.SummaryProvider<FilesizePreference> { preference ->
                val size = preference.getValue()
                val sizeMb = (size / 1024 / 1024)
                Log.e(TAG(), "test: $sizeMb")
                resources.getString(R.string.pref_thumbnails_size_summary, sizeMb.toFloat())
            }

        val shortcutsPreference = findPreference("AppShortcutTempKey") as Preference?
        shortcutsPreference?.setOnPreferenceClickListener {
            showAppShortcutDialog()
            true
        }

        val languagePreference = findPreference("languagePickerTempKey") as Preference?
        languagePreference?.setSummary(LanguagePicker(requireContext()).getCurrentLocale()?.displayLanguage)
        languagePreference?.setOnPreferenceClickListener {
            LanguagePicker(requireContext()).showPicker()
            true
        }

        val cancelTransfersPreference = findPreference(getString(R.string.pref_key_cancel_transfers)) as Preference?
        cancelTransfersPreference?.setOnPreferenceClickListener {
            showCancelTransfersConfirmation()
            true
        }

        val cacheMaxPreference = findPreference(getString(R.string.pref_key_cache_max_size)) as FilesizePreference?
        cacheMaxPreference?.summaryProvider =
            Preference.SummaryProvider<FilesizePreference> { preference ->
                val sizeMb = preference.getValue() / (1024.0 * 1024.0)
                resources.getString(R.string.pref_cache_max_size_summary, sizeMb.toFloat())
            }
        cacheMaxPreference?.setOnPreferenceChangeListener { _, newValue ->
            val newBytes = newValue as? Long
            val appContext = requireContext().applicationContext
            if (newBytes != null) {
                Thread {
                    CacheManager.getInstance(appContext).setMaxCacheBytes(newBytes)
                }.start()
            }
            true
        }

        val clearCachePreference = findPreference(getString(R.string.pref_key_clear_cache)) as Preference?
        updateClearCacheSummary(clearCachePreference)
        clearCachePreference?.setOnPreferenceClickListener { pref ->
            showClearCacheConfirmation(pref)
            true
        }

        configureProxyPasswordPreference()

    }

    private fun configureProxyPasswordPreference() {
        val proxyPasswordPref = findPreference<EditTextPreference>(getString(R.string.pref_key_proxy_password))
            ?: return
        val appContext = requireContext().applicationContext
        // Migrate any legacy plaintext preference into AndroidKeyStore-backed storage immediately.
        ProxyPasswordStore.getDecryptedPassword(appContext)
        proxyPasswordPref.summaryProvider = Preference.SummaryProvider<EditTextPreference> {
            if (ProxyPasswordStore.hasPassword(appContext)) {
                getString(R.string.pref_proxy_password_masked)
            } else {
                getString(R.string.pref_proxy_password_not_set)
            }
        }
        proxyPasswordPref.setOnBindEditTextListener { editText ->
            editText.setText("")
            editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            if (ProxyPasswordStore.hasPassword(appContext)) {
                editText.setHint(R.string.pref_proxy_password_hint_saved)
            } else {
                editText.hint = null
            }
        }
        proxyPasswordPref.setOnPreferenceChangeListener { pref, newValue ->
            val password = newValue as? String ?: ""
            ProxyPasswordStore.setPassword(appContext, password)
            // Re-assigning the SummaryProvider triggers notifyChanged() without calling setSummary(),
            // which throws IllegalStateException when a SummaryProvider is installed.
            pref.summaryProvider = pref.summaryProvider
            false
        }
    }

    private fun updateClearCacheSummary(preference: Preference?) {
        preference ?: return
        val appContext = requireContext().applicationContext
        Thread {
            val usedBytes = CacheManager.getInstance(appContext).getTotalCacheSizeBytes()
            val formatted = Formatter.formatShortFileSize(appContext, usedBytes)
            Handler(Looper.getMainLooper()).post {
                if (isAdded) {
                    preference.summary = getString(R.string.pref_clear_cache_summary, formatted)
                }
            }
        }.start()
    }

    private fun showClearCacheConfirmation(preference: Preference) {
        MaterialAlertDialogBuilder(requireContext(), R.style.RoundedCornersDialog)
            .setTitle(R.string.clear_cache_confirm_title)
            .setMessage(R.string.clear_cache_confirm_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.pref_clear_cache_title) { _, _ ->
                val appContext = requireContext().applicationContext
                Thread {
                    CacheManager.getInstance(appContext).clearAllCache()
                    val usedBytes = CacheManager.getInstance(appContext).getTotalCacheSizeBytes()
                    val formatted = Formatter.formatShortFileSize(appContext, usedBytes)
                    Handler(Looper.getMainLooper()).post {
                        if (isAdded) {
                            preference.summary = getString(R.string.pref_clear_cache_summary, formatted)
                            Toast.makeText(requireContext(), R.string.cache_cleared, Toast.LENGTH_SHORT).show()
                        }
                    }
                }.start()
            }
            .show()
    }

    private fun showCancelTransfersConfirmation() {
        MaterialAlertDialogBuilder(requireContext(), R.style.RoundedCornersDialog)
            .setTitle(R.string.cancel_all_transfers_confirm_title)
            .setMessage(R.string.cancel_all_transfers_confirm_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.cancel_all_transfers_action) { _, _ ->
                EphemeralTaskManager(requireContext()).cancel()
                SyncManager(requireContext()).cancel()
                Toast.makeText(
                    requireContext(),
                    getString(R.string.cancel_all_transfers_done),
                    Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showThumbnailSizeDialog(preference: Preference) {
        //Todo: Migrate this to dedicated dialog
        val builder = MaterialAlertDialogBuilder(requireContext(), R.style.RoundedCornersDialog)

        val thumbnailSizeEdit = EditText(context)
        thumbnailSizeEdit.inputType = InputType.TYPE_CLASS_NUMBER
        val size = sharedPreferences.getLong(
            requireContext().getString(R.string.pref_key_thumbnail_size_limit),
            resources.getInteger(R.integer.default_thumbnail_size_limit).toLong()
        )
        thumbnailSizeEdit.setText((size / (1024 * 1024.0)).toString())

        builder.setTitle(R.string.pref_thumbnails_dlg_title)
        builder.setView(thumbnailSizeEdit)

        builder.setNegativeButton(R.string.cancel, null)
        builder.setPositiveButton(R.string.select) { _: DialogInterface?, _: Int ->
            val sizeString = thumbnailSizeEdit.text.toString()
            val size1: Long
            val sizeMb: Double
            try {
                sizeMb = sizeString.toDouble()
                size1 = (sizeMb * 1024 * 1024).toLong()
            } catch (e: NumberFormatException) {
                FLog.e(TAG(), "showThumbnailSizeDialog: invalid size", e)
                return@setPositiveButton
            }
            sharedPreferences.edit().putLong(getString(R.string.pref_key_thumbnail_size_limit), size1).apply()
            preference.setSummary(resources.getString(R.string.pref_thumbnails_size_summary, sizeMb))

        }

        builder.show()
    }

    private fun showAppShortcutDialog() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            return
        }

        val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(
            requireContext()
        )
        val appShortcuts = sharedPreferences.getStringSet(
            getString(R.string.shared_preferences_app_shortcuts),
            HashSet()
        )

        val builder = MaterialAlertDialogBuilder(requireContext(), R.style.RoundedCornersDialog)
        builder.setTitle(R.string.app_shortcuts_settings_dialog_title)

        val rclone = Rclone(context)
        val remotes = ArrayList(rclone.remotes)
        RemoteItem.prepareDisplay(context, remotes)
        remotes.sortWith { a: RemoteItem, b: RemoteItem -> a.displayName.compareTo(b.displayName) }
        val options = arrayOfNulls<CharSequence>(remotes.size)
        var i = 0
        for (remoteItem in remotes) {
            options[i++] = remoteItem.displayName
        }

        val userSelected = ArrayList<String>()
        val checkedItems = BooleanArray(options.size)
        i = 0
        for (item in remotes) {
            val s = item.name.toString()
            val hash = AppShortcutsHelper.getUniqueIdFromString(s)
            if (appShortcuts?.contains(hash) == true) {
                userSelected.add(item.name.toString())
                checkedItems[i] = true
            }
            i++
        }

        builder.setMultiChoiceItems(
            options,
            checkedItems
        ) { dialog: DialogInterface?, which: Int, isChecked: Boolean ->
            if (userSelected.size >= 4 && isChecked) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.app_shortcuts_max_toast),
                    Toast.LENGTH_SHORT).show()
                checkedItems[which] = false
                (dialog as? AlertDialog)?.listView?.setItemChecked(which, false)
                return@setMultiChoiceItems
            }
            val remoteName = remotes[which].name
            if (isChecked) {
                if (!userSelected.contains(remoteName)) {
                    userSelected.add(remoteName)
                }
            } else {
                userSelected.remove(remoteName)
            }
        }

        builder.setNegativeButton(R.string.cancel, null)
        builder.setPositiveButton(R.string.select) { _: DialogInterface?, _: Int ->
            setAppShortcuts(
                remotes,
                userSelected
            )
        }

        builder.show()
    }

    private fun setAppShortcuts(
        remoteItems: ArrayList<RemoteItem>,
        appShortcuts: ArrayList<String>
    ) {
        var appShortcuts = appShortcuts
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            return
        }

        if (appShortcuts.size > 4) {
            appShortcuts = ArrayList(appShortcuts.subList(0, 4))
        }

        val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(
            requireContext()
        )
        val editor = sharedPreferences.edit()
        val savedAppShortcutIds = sharedPreferences.getStringSet(
            getString(R.string.shared_preferences_app_shortcuts),
            HashSet()
        )
        val updatedAppShortcutIDds: MutableSet<String> = HashSet(savedAppShortcutIds)

        // Remove app shortcuts first
        val appShortcutIds = ArrayList<String>()
        for (s in appShortcuts) {
            appShortcutIds.add(AppShortcutsHelper.getUniqueIdFromString(s))
        }
        val removedIds: MutableList<String> = ArrayList(savedAppShortcutIds)
        removedIds.removeAll(appShortcutIds)
        if (removedIds.isNotEmpty()) {
            AppShortcutsHelper.removeAppShortcutIds(context, removedIds)
        }

        updatedAppShortcutIDds.removeAll(removedIds)

        // add new app shortcuts
        for (appShortcut in appShortcuts) {
            val id = AppShortcutsHelper.getUniqueIdFromString(appShortcut)
            if (updatedAppShortcutIDds.contains(id)) {
                continue
            }

            var remoteItem: RemoteItem? = null
            for (item in remoteItems) {
                if (item.name == appShortcut) {
                    remoteItem = item
                    break
                }
            }
            if (remoteItem == null) {
                continue
            }

            AppShortcutsHelper.addRemoteToAppShortcuts(context, remoteItem, id)
            updatedAppShortcutIDds.add(id)
        }

        editor.putStringSet(
            getString(R.string.shared_preferences_app_shortcuts),
            updatedAppShortcutIDds
        )
        editor.apply()
    }

}
