package de.schuelken.cloudbridge.settings.language

import android.content.Context
import android.os.Build
import android.util.Log
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import ca.pkay.rcloneexplorer.R
import java.util.Locale


class LanguagePicker(private val mContext: Context) {

    fun showPicker() {

        val current = getCurrentLocale()
        val locales = supportedLocales
        var currentIndex = locales.indexOf(current)
        if (currentIndex < 0 && current != null) {
            currentIndex = locales.indexOfFirst { it.language == current.language }
        }
        val dataAdapter = ArrayAdapter(mContext, R.layout.spinner_dropdown_item, supportedAdapterLocales)

        val builder = MaterialAlertDialogBuilder(mContext, R.style.RoundedCornersDialog)
        builder.setTitle(R.string.pref_locale_dlg_title)
        builder.setNegativeButton(R.string.cancel, null)
        builder.setPositiveButton(R.string.select) { dialog, _ ->
            val list = (dialog as AlertDialog).listView
            val pos = list.checkedItemPosition
            if (pos in 0 until list.adapter.count) {
                val lang = list.adapter.getItem(pos)
                if (lang is LocaleAdapter) {
                    setLanguage(lang.getLocale())
                }
            }
        }
        builder.setSingleChoiceItems(dataAdapter, currentIndex, null)
        builder.show()

    }

    fun getCurrentLocale(): Locale? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            mContext.resources.configuration.locales.get(0)
        } else {
            mContext.resources.configuration.locale
        }
    }

    private val supportedLocales: ArrayList<Locale>
        get() {
            var appLocales = arrayListOf<Locale>()
            mContext.resources.getStringArray(R.array.locales).forEach {
                appLocales.add(Locale.forLanguageTag(it))
            }
            return appLocales
        }

    private val supportedAdapterLocales: ArrayList<LocaleAdapter>
        get() {
            var adapterLocales = arrayListOf<LocaleAdapter>()
            supportedLocales.forEach {
            adapterLocales.add(LocaleAdapter(it))
        }
        return adapterLocales
    }

    private fun setLanguage(lang: Locale) {
        val appLocale: LocaleListCompat = LocaleListCompat.create(lang)
        AppCompatDelegate.setApplicationLocales(appLocale)
    }

}
