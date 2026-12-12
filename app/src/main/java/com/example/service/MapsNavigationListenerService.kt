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
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import com.example.NaviHudApplication
import com.example.parser.GoogleMapsNotificationParser

class MapsNavigationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        NaviHudApplication.from(applicationContext)
            .navigationRepository
            .setNotificationListenerConnected(true)
        inspectActiveMapsNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (activeInstance === this) {
            activeInstance = null
        }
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
        // Only treat removal as end of navigation if no other ongoing Maps notification remains
        val remainingMaps = runCatching {
            activeNotifications?.filter {
                it.packageName == GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE &&
                    it.key != sbn.key &&
                    (it.isOngoing || (it.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
            }.orEmpty()
        }.getOrDefault(emptyList())

        if (remainingMaps.isEmpty()) {
            NaviHudApplication.from(applicationContext)
                .navigationRepository
                .onGoogleMapsNotificationRemoved()
        } else {
            remainingMaps.forEach { processNotification(it) }
        }
    }

    fun inspectActiveMapsNotifications() {
        runCatching {
            activeNotifications?.forEach { sbn ->
                if (sbn.packageName == GoogleMapsNotificationParser.GOOGLE_MAPS_PACKAGE) {
                    processNotification(sbn)
                }
            }
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification ?: return
        val extras = notification.extras

        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()
            ?: ""
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: ""
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()
            ?: ""

        val extraLines = buildList {
            extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { cs ->
                val str = cs?.toString()?.trim().orEmpty()
                if (str.isNotBlank()) add(str)
            }
            // Modern Google Maps often renders turn-by-turn banner via custom RemoteViews
            extractRemoteViewsTexts(notification.bigContentView).forEach { add(it) }
            extractRemoteViewsTexts(notification.contentView).forEach { add(it) }
        }.distinct()

        val bitmap = extractLargeIconBitmap(notification)

        NaviHudApplication.from(applicationContext)
            .navigationRepository
            .onGoogleMapsNotification(
                packageName = sbn.packageName,
                title = title,
                text = text,
                subText = subText,
                bigText = bigText,
                extraLines = extraLines,
                largeIcon = bitmap
            )
    }

    @Suppress("DEPRECATION")
    private fun extractRemoteViewsTexts(remoteViews: RemoteViews?): List<String> {
        if (remoteViews == null) return emptyList()
        return runCatching {
            val parent = FrameLayout(applicationContext)
            val inflated = remoteViews.apply(applicationContext, parent)
            val collected = mutableListOf<String>()
            collectTextViews(inflated, collected)
            collected.filterNot { line ->
                val lower = line.lowercase()
                lower == "exit navigation" ||
                    lower == "thoát khỏi chế độ dẫn đường" ||
                    lower == "thoát dẫn đường" ||
                    lower == "thoát" ||
                    lower == "exit" ||
                    lower == "mute" ||
                    lower == "tắt tiếng"
            }
        }.getOrDefault(emptyList())
    }

    private fun collectTextViews(view: View, out: MutableList<String>) {
        if (view.visibility != View.VISIBLE) return
        if (view is TextView) {
            val txt = view.text?.toString()?.trim().orEmpty()
            if (txt.isNotBlank()) {
                out.add(txt)
            }
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectTextViews(view.getChildAt(i), out)
            }
        }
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
        @Volatile
        private var activeInstance: MapsNavigationListenerService? = null

        fun pullActiveMapsNotifications() {
            activeInstance?.inspectActiveMapsNotifications()
        }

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
