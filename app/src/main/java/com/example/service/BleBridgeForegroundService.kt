package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.NaviHudApplication
import com.example.R
import com.example.model.BleConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class BleBridgeForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) {
            NaviHudApplication.from(applicationContext).navigationRepository.bleManager.disconnect()
            stopSelf()
            return START_NOT_STICKY
        }

        val initialNotification = buildNotification(
            title = "NDH Navi đang kết nối ESP32-C3",
            body = "Đang đồng bộ chỉ đường Google Maps sang màn hình TFT 1.8\" ST7735S"
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        observeNavigationUpdates()
        return START_STICKY
    }

    private fun observeNavigationUpdates() {
        monitorJob?.cancel()
        val repo = NaviHudApplication.from(applicationContext).navigationRepository
        monitorJob = scope.launch {
            combine(repo.bleManager.connectionState, repo.navigationState) { ble, nav ->
                ble to nav
            }.collect { (ble, nav) ->
                val title = when (ble) {
                    is BleConnectionState.Connected -> "NDH Navi • ${ble.deviceName}"
                    else -> "NDH Navi BLE"
                }
                val body = if (nav.isNavigating) {
                    "${nav.maneuver.labelVi} (${nav.nextTurnDistance}) • ${nav.streetName}"
                } else {
                    "Đang chờ Google Maps bắt đầu dẫn đường"
                }
                val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                manager.notify(NOTIFICATION_ID, buildNotification(title, body))
            }
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, BleBridgeForegroundService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NaviHudApplication.BLE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Ngắt kết nối", disconnectPending)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 4096
        const val ACTION_DISCONNECT = "com.example.action.DISCONNECT_BLE"
    }
}
