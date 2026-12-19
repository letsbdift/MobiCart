package com.mobicart.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mobicart.MainActivity
import com.mobicart.R

object NotificationHelper {
    const val CHANNEL_ID = "mobicart_alerts_v1"
    private const val CHANNEL_NAME = "MobiCart Alerts & Updates"
    private const val CHANNEL_DESC = "Push notifications for sales, purchases, repairs, reminders, and team broadcasts"
    private const val PREFS_NAME = "mobicart_notifs"
    private const val KEY_SHOWN_IDS = "shown_push_ids"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_DESC
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    fun hasNotShownYet(context: Context, key: String): Boolean {
        if (key.isBlank()) return true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_SHOWN_IDS, emptySet()) ?: emptySet()
        return !existing.contains(key)
    }

    fun markShown(context: Context, key: String) {
        if (key.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_SHOWN_IDS, emptySet())?.toMutableList() ?: mutableListOf()
        if (!existing.contains(key)) {
            existing.add(key)
            // Cap stored history cleanly to last 200 notification IDs
            val trimmed = if (existing.size > 200) existing.takeLast(200).toSet() else existing.toSet()
            prefs.edit().putStringSet(KEY_SHOWN_IDS, trimmed).apply()
        }
    }

    fun showPushNotification(
        context: Context,
        uniqueKey: String,
        title: String,
        body: String
    ) {
        if (uniqueKey.isNotBlank() && !hasNotShownYet(context, uniqueKey)) return
        ensureChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            uniqueKey.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeIconBitmap = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.mobicart_logo)
        }.getOrNull()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_cart)
            .setColor(0xFF0F2B5B.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (largeIconBitmap != null) {
            builder.setLargeIcon(largeIconBitmap)
        }

        runCatching {
            val notifId = if (uniqueKey.isNotBlank()) uniqueKey.hashCode() else (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
            if (uniqueKey.isNotBlank()) {
                markShown(context, uniqueKey)
            }
        }
    }
}
