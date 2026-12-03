package io.legado.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.jeremyliao.liveeventbus.LiveEventBus
import com.jeremyliao.liveeventbus.logger.DefaultLogger
import com.script.rhino.ReadOnlyJavaObject
import com.script.rhino.RhinoScriptEngine
import com.script.rhino.RhinoWrapFactory
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.HttpTTS
import io.legado.app.data.entities.RssSource
import io.legado.app.data.entities.rule.BookInfoRule
import io.legado.app.data.entities.rule.ContentRule
import io.legado.app.data.entities.rule.ExploreRule
import io.legado.app.data.entities.rule.SearchRule
import io.legado.app.help.DefaultData
import io.legado.app.help.LifecycleHelp
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.help.rhino.NativeBaseSource
import io.legado.app.help.source.SourceHelp
import io.legado.app.help.source.BundledBookSourceImporter
import io.legado.app.model.BookCover
import io.legado.app.ui.main.MainActivity
import io.legado.app.ui.widget.dialog.WaitDialog
import io.legado.app.utils.LogUtils
import io.legado.app.utils.defaultSharedPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Embedded startup for the Legado reader library.
 *
 * This intentionally does not invoke the upstream Application.onCreate(): that path changes the
 * process-wide URL handler/TLS setup and starts independent sync, update, Cronet, and task services.
 */
object LegadoReaderRuntime {

    private val initializationLock = Any()
    private var started = false
    private var lifecycleRegistered = false
    private var ready = CompletableDeferred<Unit>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @JvmStatic
    fun isEmbedded(): Boolean = true

    @JvmStatic
    fun initialize(context: Context) {
        val pending = synchronized(initializationLock) {
            if (started) null
            else {
                started = true
                ready
            }
        } ?: return

        val appContext = context.applicationContext
        val application = appContext as? Application
        if (application != null && !lifecycleRegistered) {
            application.registerActivityLifecycleCallbacks(LifecycleHelp)
            lifecycleRegistered = true
        }
        scope.launch {
            try {
                initializeRhino()
                appContext.defaultSharedPreferences.registerOnSharedPreferenceChangeListener(AppConfig)
                LogUtils.init(appContext)
                LiveEventBus.config()
                    .lifecycleObserverAlwaysActive(true)
                    .autoClear(false)
                    .enableLogger(BuildConfig.DEBUG || AppConfig.recordLog)
                    .setLogger(DefaultLogger())
                appDb.openHelper.writableDatabase
                DefaultData.upVersion()
                BundledBookSourceImporter.importIfNeeded(appContext)
                SourceHelp.adjustSortNumber()
                BookCover.toString()
                ThemeConfig.applyTheme(appContext)
                pending.complete(Unit)
            } catch (error: Throwable) {
                AppLog.put("Embedded Legado reader initialization failed", error)
                pending.completeExceptionally(error)
                synchronized(initializationLock) {
                    if (ready === pending) {
                        started = false
                        ready = CompletableDeferred()
                    }
                }
            }
        }
    }

    @JvmStatic
    fun openReader(activity: Activity) {
        initialize(activity.applicationContext)
        val pending = synchronized(initializationLock) { ready }
        val waitDialog = WaitDialog(activity).setText(R.string.loading)
        if (!pending.isCompleted && !activity.isFinishing && !activity.isDestroyed) {
            runCatching { waitDialog.show() }
        }

        scope.launch {
            try {
                pending.await()
                withContext(Dispatchers.Main) {
                    if (waitDialog.isShowing) waitDialog.dismiss()
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        activity.startActivity(Intent(activity, MainActivity::class.java))
                    }
                }
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    if (waitDialog.isShowing) waitDialog.dismiss()
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        Toast.makeText(activity, R.string.embedded_reader_init_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun initializeRhino() {
        RhinoScriptEngine.initialize()
        RhinoWrapFactory.register(BookSource::class.java, NativeBaseSource.factory)
        RhinoWrapFactory.register(RssSource::class.java, NativeBaseSource.factory)
        RhinoWrapFactory.register(HttpTTS::class.java, NativeBaseSource.factory)
        RhinoWrapFactory.register(ExploreRule::class.java, ReadOnlyJavaObject.factory)
        RhinoWrapFactory.register(SearchRule::class.java, ReadOnlyJavaObject.factory)
        RhinoWrapFactory.register(BookInfoRule::class.java, ReadOnlyJavaObject.factory)
        RhinoWrapFactory.register(ContentRule::class.java, ReadOnlyJavaObject.factory)
        RhinoWrapFactory.register(BookChapter::class.java, ReadOnlyJavaObject.factory)
        RhinoWrapFactory.register(Book.ReadConfig::class.java, ReadOnlyJavaObject.factory)
    }
}
