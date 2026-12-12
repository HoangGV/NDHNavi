package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.example.data.NavigationRepository

class NaviHudApplication : Application() {

    lateinit var navigationRepository: NavigationRepository
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        navigationRepository = NavigationRepository(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                BLE_CHANNEL_ID,
                getString(R.string.foreground_service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.foreground_service_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val BLE_CHANNEL_ID = "navihud_ble_bridge"

        fun from(context: Context): NaviHudApplication {
            return context.applicationContext as NaviHudApplication
        }
    }
}
