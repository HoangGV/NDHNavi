package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.HudSettings
import com.example.model.NavigationSourceMode
import com.example.model.PacketFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "ndh_navi_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val NAV_SOURCE_MODE = stringPreferencesKey("nav_source_mode")
        val PACKET_FORMAT = stringPreferencesKey("packet_format")
        val STRIP_DIACRITICS = booleanPreferencesKey("strip_diacritics")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val HEARTBEAT_SECONDS = intPreferencesKey("heartbeat_seconds")
        val SERVICE_UUID = stringPreferencesKey("service_uuid")
        val RX_CHAR_UUID = stringPreferencesKey("rx_char_uuid")
        val TX_CHAR_UUID = stringPreferencesKey("tx_char_uuid")
        val LAST_DEVICE_ADDRESS = stringPreferencesKey("last_device_address")
        val LAST_DEVICE_NAME = stringPreferencesKey("last_device_name")
        val GPS_TELEMETRY_ENABLED = booleanPreferencesKey("gps_telemetry_enabled")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<HudSettings> = context.settingsDataStore.data.map { prefs ->
        HudSettings(
            language = prefs[Keys.APP_LANGUAGE]
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.VIETNAMESE,
            navigationSourceMode = prefs[Keys.NAV_SOURCE_MODE]
                ?.let { runCatching { NavigationSourceMode.valueOf(it) }.getOrNull() }
                ?: NavigationSourceMode.OSM_MINIMAP,
            packetFormat = prefs[Keys.PACKET_FORMAT]
                ?.let { runCatching { PacketFormat.valueOf(it) }.getOrNull() }
                ?: PacketFormat.PIPE,
            stripVietnameseDiacritics = prefs[Keys.STRIP_DIACRITICS] ?: true,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            heartbeatSeconds = prefs[Keys.HEARTBEAT_SECONDS] ?: 2,
            serviceUuid = prefs[Keys.SERVICE_UUID] ?: HudSettings.DEFAULT_SERVICE_UUID,
            rxCharacteristicUuid = prefs[Keys.RX_CHAR_UUID] ?: HudSettings.DEFAULT_RX_CHAR_UUID,
            txCharacteristicUuid = prefs[Keys.TX_CHAR_UUID] ?: HudSettings.DEFAULT_TX_CHAR_UUID,
            lastDeviceAddress = prefs[Keys.LAST_DEVICE_ADDRESS] ?: "",
            lastDeviceName = prefs[Keys.LAST_DEVICE_NAME] ?: "",
            gpsTelemetryEnabled = prefs[Keys.GPS_TELEMETRY_ENABLED] ?: false,
            darkTheme = prefs[Keys.DARK_THEME] ?: false
        )
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun updateNavigationSourceMode(mode: NavigationSourceMode) {
        context.settingsDataStore.edit { it[Keys.NAV_SOURCE_MODE] = mode.name }
    }

    suspend fun updatePacketFormat(format: PacketFormat) {
        context.settingsDataStore.edit { it[Keys.PACKET_FORMAT] = format.name }
    }

    suspend fun updateStripDiacritics(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.STRIP_DIACRITICS] = enabled }
    }

    suspend fun updateAutoReconnect(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun updateHeartbeatSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.HEARTBEAT_SECONDS] = seconds.coerceIn(1, 30) }
    }

    suspend fun updateUuids(serviceUuid: String, rxCharUuid: String, txCharUuid: String) {
        context.settingsDataStore.edit {
            it[Keys.SERVICE_UUID] = serviceUuid.trim()
            it[Keys.RX_CHAR_UUID] = rxCharUuid.trim()
            it[Keys.TX_CHAR_UUID] = txCharUuid.trim()
        }
    }

    suspend fun resetUuidsToDefault() {
        updateUuids(
            HudSettings.DEFAULT_SERVICE_UUID,
            HudSettings.DEFAULT_RX_CHAR_UUID,
            HudSettings.DEFAULT_TX_CHAR_UUID
        )
    }

    suspend fun saveLastConnectedDevice(address: String, name: String) {
        context.settingsDataStore.edit {
            it[Keys.LAST_DEVICE_ADDRESS] = address
            it[Keys.LAST_DEVICE_NAME] = name
        }
    }

    suspend fun updateGpsTelemetryEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.GPS_TELEMETRY_ENABLED] = enabled }
    }

    suspend fun updateDarkTheme(dark: Boolean) {
        context.settingsDataStore.edit { it[Keys.DARK_THEME] = dark }
    }
}
