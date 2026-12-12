package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.NaviHudApplication
import com.example.parser.GoogleMapsNotificationParser

class MapsNavigationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NaviHudApplication.from(applicationContext)
            .navigationRepository
            .setNotificationListenerConnected(true)
        // Inspect any active Google Maps notification right away
        runCatching {
            activeNotifications?.forEach { sbn ->
                if (sbn.packageName == GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE) {
                    processNotification(sbn)
                }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        NaviHudApplication.from(applicationContext)
            .navigationRepository
            .setNotificationListenerConnected(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || sbn.packageName != GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE) return
        processNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null || sbn.packageName != GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE) return
        // Only treat removal as end of navigation if no other Maps nav notification remains
        val hasRemaining = runCatching {
            activeNotifications?.any {
                it.packageName == GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE &&
                    it.key != sbn.key &&
                    it.isOngoing
            } ?: false
        }.getOrDefault(false)
        if (!hasRemaining) {
            NaviHudApplication.from(applicationContext)
                .navigationRepository
                .onGoogleMapsNotificationRemoved()
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()
            ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString() ?: ""
        val bitmap = extractLargeIconBitmap(sbn.notification)

        NaviHudApplication.from(applicationContext)
            .navigationRepository
            .onGoogleMapsNotification(
                packageName = sbn.packageName,
                title = title,
                text = text,
                subText = subText,
                bigText = bigText,
                largeIcon = bitmap
            )
    }

    private fun extractLargeIconBitmap(notification: Notification): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val icon: Icon? = notification.getLargeIcon()
            if (icon != null) {
                val drawable = runCatching { icon.loadDrawable(this) }.getOrNull()
                if (drawable != null) {
                    return drawableToBitmap(drawable)
                }
            }
        }
        @Suppress("DEPRECATION")
        val legacy = notification.extras?.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON)
        if (legacy != null) return legacy
        return null
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 64
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 64
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    companion object {
        fun isPermissionGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val componentName = ComponentName(context, MapsNavigationListenerService::class.java)
            return enabledListeners.contains(componentName.flattenToString()) ||
                enabledListeners.contains(componentName.flattenToShortString())
        }
    }
}
