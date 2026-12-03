package io.legado.app.base

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences

/** Keeps the embedded reader's default preferences separate from WebHTV's default preferences. */
class LegadoPreferencesContextWrapper(base: Context) : ContextWrapper(base) {

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        val hostDefaultName = "${baseContext.packageName}_preferences"
        val targetName = if (name == hostDefaultName) PREFERENCES_NAME else name
        return super.getSharedPreferences(targetName, mode)
    }

    companion object {
        const val PREFERENCES_NAME = "legado_preferences"
    }
}
