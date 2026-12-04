package com.example.data.traffic

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.reminders.OptimizedRouteSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.optimizedRouteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "field_fleet_optimized_route"
)

/**
 * Persists the current optimized route stop sequence and estimated arrival times locally
 * so [com.example.reminders.RouteArrivalAlertWorker] can trigger 15-minute pre-arrival alerts
 * reliably even when the app is backgrounded or restarted.
 */
class OptimizedRouteStore(private val context: Context) {

    private object Keys {
        val SNAPSHOT_JSON = stringPreferencesKey("optimized_route_snapshot_json")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val snapshotFlow: Flow<OptimizedRouteSnapshot?> = context.optimizedRouteDataStore.data.map { prefs ->
        val raw = prefs[Keys.SNAPSHOT_JSON] ?: return@map null
        runCatching {
            json.decodeFromString(OptimizedRouteSnapshot.serializer(), raw)
        }.getOrNull()
    }

    suspend fun getSnapshotOnce(): OptimizedRouteSnapshot? = snapshotFlow.first()

    suspend fun saveSnapshot(snapshot: OptimizedRouteSnapshot) {
        val encoded = json.encodeToString(OptimizedRouteSnapshot.serializer(), snapshot)
        context.optimizedRouteDataStore.edit { prefs ->
            prefs[Keys.SNAPSHOT_JSON] = encoded
        }
    }

    suspend fun markStopNotified(jobId: Long, arrivalMillis: Long) {
        val current = getSnapshotOnce() ?: return
        val updated = current.copy(
            lastNotifiedJobId = jobId,
            lastNotifiedArrivalMillis = arrivalMillis
        )
        saveSnapshot(updated)
    }

    suspend fun clearSnapshot() {
        context.optimizedRouteDataStore.edit { prefs ->
            prefs.remove(Keys.SNAPSHOT_JSON)
        }
    }
}
