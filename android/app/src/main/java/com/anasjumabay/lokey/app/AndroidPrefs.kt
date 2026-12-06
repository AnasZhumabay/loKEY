package com.anasjumabay.lokey.app

import android.content.Context
import android.content.SharedPreferences

/** Настройки на устройстве (не на сервере) поверх обычных SharedPreferences. */
class AndroidPrefs(context: Context) : AppPrefs {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("lokey_prefs", Context.MODE_PRIVATE)

    override var autoLockMinutes: Int
        get() = sp.getInt("autoLockMinutes", 15)
        set(v) { sp.edit().putInt("autoLockMinutes", v).apply() }

    override var biometricsEnabled: Boolean
        get() = sp.getBoolean("biometricsEnabled", true)
        set(v) { sp.edit().putBoolean("biometricsEnabled", v).apply() }

    override var appearance: AppAppearance
        get() = AppAppearance.fromRaw(sp.getString("appearance", null))
        set(v) { sp.edit().putString("appearance", v.raw).apply() }

    override var keysSaved: Boolean
        get() = sp.getBoolean("keysSaved", false)
        set(v) { sp.edit().putBoolean("keysSaved", v).apply() }

    override var onboardingDone: Boolean
        get() = sp.getBoolean("onboardingDone", false)
        set(v) { sp.edit().putBoolean("onboardingDone", v).apply() }

    override fun blockedContacts(accountId: String): Set<String> = sp.getStringSet("chat.blocked.$accountId", emptySet())?.toSet() ?: emptySet()
    override fun setBlockedContacts(accountId: String, ids: Set<String>) { sp.edit().putStringSet("chat.blocked.$accountId", ids.toSet()).apply() }

    override fun archivedCases(accountId: String): Set<String> = sp.getStringSet("cases.archived.$accountId", emptySet())?.toSet() ?: emptySet()
    override fun setArchivedCases(accountId: String, ids: Set<String>) { sp.edit().putStringSet("cases.archived.$accountId", ids.toSet()).apply() }

    override var shakeToLock: Boolean
        get() = sp.getBoolean("shakeToLock", true)
        set(v) { sp.edit().putBoolean("shakeToLock", v).apply() }
    override var hideNamesInWidgets: Boolean
        get() = sp.getBoolean("hideNamesInWidgets", false)
        set(v) { sp.edit().putBoolean("hideNamesInWidgets", v).apply() }
    override var reduceMotion: Boolean
        get() = sp.getBoolean("a11y.reduceMotion", false)
        set(v) { sp.edit().putBoolean("a11y.reduceMotion", v).apply() }
    override var haptics: Boolean
        get() = sp.getBoolean("a11y.haptics", true)
        set(v) { sp.edit().putBoolean("a11y.haptics", v).apply() }
    override var textSize: AppTextSize
        get() = AppTextSize.fromRaw(sp.getString("a11y.textSize", null))
        set(v) { sp.edit().putString("a11y.textSize", v.raw).apply() }
    override var recapSound: Boolean
        get() = sp.getBoolean("recap.sound", true)
        set(v) { sp.edit().putBoolean("recap.sound", v).apply() }
}
