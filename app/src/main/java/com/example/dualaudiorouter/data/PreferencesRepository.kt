package com.example.dualaudiorouter.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.dualaudiorouter.model.BluetoothProfileMode
import com.example.dualaudiorouter.model.RoutingState
import com.example.dualaudiorouter.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dual_audio_router_prefs")

data class UserPreferences(
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val rememberLastSelection: Boolean = true,
    val lastInputStableKey: String? = null,
    val lastOutputStableKey: String? = null,
    val bluetoothProfileMode: BluetoothProfileMode = BluetoothProfileMode.AUTO,
    val monitorVolume: Float = RoutingState.DEFAULT_MONITOR_VOLUME,
    val customDeviceNames: Map<String, String> = emptyMap()
)

object CustomNameCodec {
    private const val SEPARATOR = "|||"

    fun encode(names: Map<String, String>): Set<String> {
        return names.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .map { (k, v) ->
                val safeKey = k.replace(SEPARATOR, "_")
                val safeVal = v.replace(SEPARATOR, " ").trim()
                "$safeKey$SEPARATOR$safeVal"
            }
            .toSet()
    }

    fun decode(entries: Set<String>?): Map<String, String> {
        if (entries.isNullOrEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (entry in entries) {
            val idx = entry.indexOf(SEPARATOR)
            if (idx > 0 && idx + SEPARATOR.length < entry.length) {
                val key = entry.substring(0, idx)
                val value = entry.substring(idx + SEPARATOR.length).trim()
                if (key.isNotBlank() && value.isNotBlank()) {
                    result[key] = value
                }
            }
        }
        return result
    }
}

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val REMEMBER_LAST = booleanPreferencesKey("remember_last_selection")
        val LAST_INPUT_KEY = stringPreferencesKey("last_input_stable_key")
        val LAST_OUTPUT_KEY = stringPreferencesKey("last_output_stable_key")
        val BT_PROFILE = stringPreferencesKey("bluetooth_profile_mode")
        val MONITOR_VOLUME = floatPreferencesKey("monitor_volume")
        val CUSTOM_NAMES = stringSetPreferencesKey("custom_device_names")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME]?.let { name ->
            ThemePreference.entries.firstOrNull { it.name == name }
        } ?: ThemePreference.SYSTEM

        val btMode = prefs[Keys.BT_PROFILE]?.let { name ->
            BluetoothProfileMode.entries.firstOrNull { it.name == name }
        } ?: BluetoothProfileMode.AUTO

        UserPreferences(
            themePreference = theme,
            rememberLastSelection = prefs[Keys.REMEMBER_LAST] ?: true,
            lastInputStableKey = prefs[Keys.LAST_INPUT_KEY],
            lastOutputStableKey = prefs[Keys.LAST_OUTPUT_KEY],
            bluetoothProfileMode = btMode,
            monitorVolume = (prefs[Keys.MONITOR_VOLUME] ?: RoutingState.DEFAULT_MONITOR_VOLUME).coerceIn(0f, 1f),
            customDeviceNames = CustomNameCodec.decode(prefs[Keys.CUSTOM_NAMES])
        )
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setRememberLastSelection(remember: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.REMEMBER_LAST] = remember
            if (!remember) {
                prefs.remove(Keys.LAST_INPUT_KEY)
                prefs.remove(Keys.LAST_OUTPUT_KEY)
            }
        }
    }

    suspend fun saveSelectedDevices(inputKey: String?, outputKey: String?) {
        context.dataStore.edit { prefs ->
            if (prefs[Keys.REMEMBER_LAST] != false) {
                if (inputKey != null) prefs[Keys.LAST_INPUT_KEY] = inputKey else prefs.remove(Keys.LAST_INPUT_KEY)
                if (outputKey != null) prefs[Keys.LAST_OUTPUT_KEY] = outputKey else prefs.remove(Keys.LAST_OUTPUT_KEY)
            }
        }
    }

    suspend fun setBluetoothProfileMode(mode: BluetoothProfileMode) {
        context.dataStore.edit { it[Keys.BT_PROFILE] = mode.name }
    }

    suspend fun setMonitorVolume(volume: Float) {
        context.dataStore.edit { it[Keys.MONITOR_VOLUME] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setCustomDeviceName(stableKey: String, customName: String?) {
        context.dataStore.edit { prefs ->
            val current = CustomNameCodec.decode(prefs[Keys.CUSTOM_NAMES]).toMutableMap()
            if (customName.isNullOrBlank()) {
                current.remove(stableKey)
            } else {
                current[stableKey] = customName.trim()
            }
            prefs[Keys.CUSTOM_NAMES] = CustomNameCodec.encode(current)
        }
    }
}
