package com.amyrax.app.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.amyrax.app.R
import com.amyrax.app.ui.MainActivity

internal const val ACTION_SHOW_UPDATE = "com.amyrax.app.action.SHOW_UPDATE"
private const val CHANNEL = "amyrax_updates"
private const val NOTIFICATION_ID = 2108

/** True when it could be shown. A tap opens the app at the update. */
internal fun showUpdateNotice(context: Context, channel: String, title: String, text: String): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !manager.areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, channel, NotificationManager.IMPORTANCE_DEFAULT))
    }
    val open = PendingIntent.getActivity(
        context, NOTIFICATION_ID,
        Intent(context, MainActivity::class.java).setAction(ACTION_SHOW_UPDATE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val note = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_amyrax).setContentTitle(title).setContentText(text)
        .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build()
    return runCatching { manager.notify(NOTIFICATION_ID, note) }.isSuccess
}

internal fun hideUpdateNotice(context: Context) {
    context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
}
