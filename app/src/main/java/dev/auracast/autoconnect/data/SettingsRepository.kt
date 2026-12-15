package dev.auracast.autoconnect.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.auracast.autoconnect.broadcast.AuracastBroadcast
import dev.auracast.autoconnect.broadcast.BroadcastQrCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

data class WhitelistedHeadset(val address: String, val name: String)

data class AppSettings(
    val whitelist: List<WhitelistedHeadset> = emptyList(),
    /** De enige uitzending waaraan de app ooit koppelt. Null = niets geconfigureerd. */
    val preferredBroadcast: AuracastBroadcast? = null,
    val autoConnectEnabled: Boolean = false,
    /** Na succes terug naar het scherm van vóór de koppelactie. */
    val returnAfterJoin: Boolean = true,
    /** Instellingen afdekken met een eigen laag tijdens het koppelen. */
    val shieldDuringJoin: Boolean = true,
) {
    fun isWhitelisted(address: String) = whitelist.any { it.address.equals(address, ignoreCase = true) }
}

/**
 * Persistente instellingen (Jetpack DataStore). De voorkeursuitzending wordt als
 * Auracast-URI opgeslagen: één canoniek, menselijk leesbaar formaat dat ook
 * rechtstreeks naar Instellingen gaat.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val WHITELIST = stringSetPreferencesKey("whitelist") // "ADDRESS|naam"
        val BROADCAST_URI = stringPreferencesKey("preferred_broadcast_uri")
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val RETURN_TO_APP = booleanPreferencesKey("return_to_app")
        val SHIELD = booleanPreferencesKey("shield_during_join")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            whitelist = p[Keys.WHITELIST].orEmpty().mapNotNull { entry ->
                val parts = entry.split('|', limit = 2)
                if (parts[0].isBlank()) null else WhitelistedHeadset(parts[0], parts.getOrElse(1) { parts[0] })
            }.sortedBy { it.name.lowercase() },
            preferredBroadcast = p[Keys.BROADCAST_URI]?.let { runCatching { BroadcastQrCodec.decode(it) }.getOrNull() },
            autoConnectEnabled = p[Keys.AUTO_CONNECT] ?: false,
            returnAfterJoin = p[Keys.RETURN_TO_APP] ?: true,
            shieldDuringJoin = p[Keys.SHIELD] ?: true,
        )
    }

    suspend fun setWhitelisted(address: String, name: String, whitelisted: Boolean) {
        context.dataStore.edit { p ->
            val current = p[Keys.WHITELIST].orEmpty().filterNot { it.substringBefore('|').equals(address, true) }
            p[Keys.WHITELIST] = if (whitelisted) (current + "$address|$name").toSet() else current.toSet()
        }
    }

    suspend fun setPreferredBroadcast(broadcast: AuracastBroadcast?) {
        context.dataStore.edit { p ->
            if (broadcast == null) p.remove(Keys.BROADCAST_URI) else p[Keys.BROADCAST_URI] = BroadcastQrCodec.encode(broadcast)
        }
    }

    suspend fun setAutoConnect(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CONNECT] = enabled }
    }

    suspend fun setShield(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHIELD] = enabled }
    }

    suspend fun setReturnToApp(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RETURN_TO_APP] = enabled }
    }
}
