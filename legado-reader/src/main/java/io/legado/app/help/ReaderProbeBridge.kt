package io.legado.app.help

import android.content.Context

/**
 * Optional host diagnostic bridge. The standalone reader remains independent: without a listener
 * all calls are harmless no-ops. WebHTV installs a listener that forwards only allowlisted probe
 * events to its durable crash-session journal.
 */
object ReaderProbeBridge {
    const val EXTRA_SESSION_ID = "com.silent.android.webhtv.extra.READER_PROBE_SESSION_ID"

    interface Listener {
        fun beginSession(context: Context?, detail: String): String?
        fun record(context: Context?, sessionId: String?, event: String, detail: String): Boolean
        fun activeSessionId(): String?
        fun activateSession(sessionId: String?)
    }

    @Volatile
    private var listener: Listener? = null

    @JvmStatic
    fun setListener(value: Listener?) {
        listener = value
    }

    @JvmStatic
    fun beginSession(context: Context?, detail: String): String? =
        listener?.beginSession(context, detail)

    @JvmStatic
    fun record(context: Context?, sessionId: String?, event: String, detail: String): Boolean =
        listener?.record(context, sessionId, event, detail) ?: false

    @JvmStatic
    fun activeSessionId(): String? = listener?.activeSessionId()

    @JvmStatic
    fun activateSession(sessionId: String?) {
        listener?.activateSession(sessionId)
    }
}
