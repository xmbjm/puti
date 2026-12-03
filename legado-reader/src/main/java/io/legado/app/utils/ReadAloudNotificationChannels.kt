package io.legado.app.utils

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import io.legado.app.R
import io.legado.app.constant.AppConst

/** Shared notification-channel setup for the standalone and embedded reader. */
object ReadAloudNotificationChannels {

    /**
     * Ensure the channel exists without resetting a channel that the user already configured.
     * Android retains user-selected channel settings; this method only creates a missing channel.
     */
    @JvmStatic
    fun ensureCreated(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channelId = AppConst.channelIdReadAloud
        ensureChannelCreatedIfMissing(manager.getNotificationChannel(channelId) != null) {
            manager.createNotificationChannel(createChannel(context))
        }
        return manager.getNotificationChannel(channelId) != null
    }

    /** Keep this definition aligned with the original Legado read-aloud channel. */
    @JvmStatic
    @RequiresApi(Build.VERSION_CODES.O)
    fun createChannel(context: Context): NotificationChannel = NotificationChannel(
        AppConst.channelIdReadAloud,
        context.getString(R.string.read_aloud),
        NotificationManager.IMPORTANCE_DEFAULT
    ).apply {
        enableLights(false)
        enableVibration(false)
        setSound(null, null)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }
}

internal inline fun ensureChannelCreatedIfMissing(
    channelExists: Boolean,
    createChannel: () -> Unit
) {
    if (!channelExists) createChannel()
}

/** Shared gate used by the native service so the actual promotion cannot outrun channel setup. */
internal inline fun startForegroundAfterEnsuringReadAloudChannel(
    ensureChannel: () -> Boolean,
    startForeground: () -> Unit
): Boolean {
    if (!ensureChannel()) return false
    startForeground()
    return true
}
