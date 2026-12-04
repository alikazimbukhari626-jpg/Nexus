package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.DistanceUnit
import com.example.data.model.GeoPoint
import com.example.data.model.MapProvider
import com.example.data.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nexusDataStore: DataStore<Preferences> by preferencesDataStore(name = "nexus_maps_prefs")

data class LocalAppSettings(
    val themePreference: ThemePreference = ThemePreference.DARK,
    val mapProvider: MapProvider = MapProvider.DARK_VECTOR,
    val distanceUnit: DistanceUnit = DistanceUnit.KM,
    val offlineModeOnly: Boolean = false,
    val voiceGuidanceEnabled: Boolean = true,
    val lastKnownCenter: GeoPoint = GeoPoint(37.7749, -122.4194),
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_pref")
        val PROVIDER = stringPreferencesKey("map_provider")
        val UNIT = stringPreferencesKey("distance_unit")
        val OFFLINE_ONLY = booleanPreferencesKey("offline_only")
        val VOICE_GUIDANCE = booleanPreferencesKey("voice_guidance")
        val LAST_LAT = doublePreferencesKey("last_lat")
        val LAST_LON = doublePreferencesKey("last_lon")
    }

    val settingsFlow: Flow<LocalAppSettings> = context.nexusDataStore.data.map { prefs ->
        LocalAppSettings(
            themePreference = ThemePreference.safeParse(prefs[Keys.THEME]),
            mapProvider = MapProvider.safeParse(prefs[Keys.PROVIDER]),
            distanceUnit = DistanceUnit.safeParse(prefs[Keys.UNIT]),
            offlineModeOnly = prefs[Keys.OFFLINE_ONLY] ?: false,
            voiceGuidanceEnabled = prefs[Keys.VOICE_GUIDANCE] ?: true,
            lastKnownCenter = GeoPoint(
                latitude = prefs[Keys.LAST_LAT] ?: 37.7749,
                longitude = prefs[Keys.LAST_LON] ?: -122.4194,
            ),
        )
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.nexusDataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setMapProvider(provider: MapProvider) {
        context.nexusDataStore.edit { it[Keys.PROVIDER] = provider.name }
    }

    suspend fun setDistanceUnit(unit: DistanceUnit) {
        context.nexusDataStore.edit { it[Keys.UNIT] = unit.name }
    }

    suspend fun setOfflineModeOnly(enabled: Boolean) {
        context.nexusDataStore.edit { it[Keys.OFFLINE_ONLY] = enabled }
    }

    suspend fun setVoiceGuidanceEnabled(enabled: Boolean) {
        context.nexusDataStore.edit { it[Keys.VOICE_GUIDANCE] = enabled }
    }

    suspend fun saveLastCenter(lat: Double, lon: Double) {
        context.nexusDataStore.edit {
            it[Keys.LAST_LAT] = lat
            it[Keys.LAST_LON] = lon
        }
    }
}
