package io.legado.app.help.source

import android.content.Context
import android.util.Log
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.utils.GSON
import io.legado.app.utils.defaultSharedPreferences
import io.legado.app.utils.fromJsonArray

/** Imports the sanitized, user-supplied catalog once into the embedded reader database. */
object BundledBookSourceImporter {

    private const val PREF_IMPORTED = "webhtv_bundled_book_sources_v1_imported"
    private const val ASSET_PATH = "defaultData/webhtvBookSources.json"
    private const val TAG = "BundledBookSources"

    fun importIfNeeded(context: Context) {
        val preferences = context.applicationContext.defaultSharedPreferences
        if (preferences.getBoolean(PREF_IMPORTED, false)) return

        try {
            val json = context.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val sources = GSON.fromJsonArray<BookSource>(json).getOrThrow()
            val existing = appDb.bookSourceDao.all
            val existingUrls = existing.mapTo(mutableSetOf()) { it.bookSourceUrl }
            var nextOrder = (existing.maxOfOrNull { it.customOrder } ?: -1) + 1
            val missing = sources.mapNotNull { source ->
                val url = source.bookSourceUrl.trim()
                if (url.isEmpty() || !existingUrls.add(url)) {
                    null
                } else {
                    source.copy(
                        bookSourceUrl = url,
                        enabled = false,
                        enabledExplore = false,
                        customOrder = nextOrder++
                    )
                }
            }
            SourceHelp.insertBundledBookSources(missing)
            preferences.edit().putBoolean(PREF_IMPORTED, true).apply()
            Log.i(TAG, "Imported ${missing.size} bundled sources in disabled state")
        } catch (error: Exception) {
            // Never log source contents or parser snippets; a bad asset should not block reader startup.
            Log.e(TAG, "Bundled source import failed (${error.javaClass.simpleName})")
        }
    }
}
