package com.adshield.app.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.adshield.app.filtering.dns.BlockResponseMode
import com.adshield.app.filtering.engine.FailMode
import com.adshield.app.network.upstream.DnsProtocol
import com.adshield.app.network.upstream.DnsProviders
import com.adshield.app.security.storage.KeystoreCrypto
import com.adshield.app.vpn.routing.AppRoutingMode
import com.adshield.app.vpn.routing.VpnEngineMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.adShieldDataStore: DataStore<Preferences> by preferencesDataStore(name = "adshield_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    DARK("Dark"),
    LIGHT("Light")
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dnsProviderId: String = DnsProviders.ADGUARD_DEFAULT.id,
    val dnsProtocol: DnsProtocol = DnsProtocol.DOH,
    val customDohUrl: String = "",
    val blockResponseMode: BlockResponseMode = BlockResponseMode.ZERO_IP,
    val failMode: FailMode = FailMode.FAIL_OPEN,
    val engineMode: VpnEngineMode = VpnEngineMode.FULL_TUNNEL,
    val enableIpv6: Boolean = true,
    val blockDotPort853: Boolean = false,
    val blockQuicUdp443: Boolean = false,
    val backgroundMode: Boolean = false,
    val autoStartOnBoot: Boolean = false,
    val autoUpdateFilters: Boolean = true,
    val appRoutingMode: AppRoutingMode = AppRoutingMode.ALL_APPS,
    val selectedAppPackages: Set<String> = emptySet()
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DNS_PROVIDER_ID = stringPreferencesKey("dns_provider_id")
        val DNS_PROTOCOL = stringPreferencesKey("dns_protocol")
        val CUSTOM_DOH_URL_ENC = stringPreferencesKey("custom_doh_url_enc")
        val BLOCK_RESPONSE_MODE = stringPreferencesKey("block_response_mode")
        val FAIL_MODE = stringPreferencesKey("fail_mode")
        val ENGINE_MODE = stringPreferencesKey("engine_mode")
        val ENABLE_IPV6 = booleanPreferencesKey("enable_ipv6")
        val BLOCK_DOT_853 = booleanPreferencesKey("block_dot_853")
        val BLOCK_QUIC_443 = booleanPreferencesKey("block_quic_443")
        val BACKGROUND_MODE = booleanPreferencesKey("background_mode")
        val AUTO_START_BOOT = booleanPreferencesKey("auto_start_boot")
        val AUTO_UPDATE_FILTERS = booleanPreferencesKey("auto_update_filters")
        val APP_ROUTING_MODE = stringPreferencesKey("app_routing_mode")
        val SELECTED_APPS = stringSetPreferencesKey("selected_apps")
        val PROTECTION_V2 = booleanPreferencesKey("protection_v2_applied")
    }

    val settings: Flow<UserSettings> = context.adShieldDataStore.data.map { prefs ->
        UserSettings(
            themeMode = parseEnum(prefs[Keys.THEME_MODE], ThemeMode.SYSTEM),
            dnsProviderId = prefs[Keys.DNS_PROVIDER_ID] ?: DnsProviders.ADGUARD_DEFAULT.id,
            dnsProtocol = parseEnum(prefs[Keys.DNS_PROTOCOL], DnsProtocol.DOH),
            customDohUrl = prefs[Keys.CUSTOM_DOH_URL_ENC]?.let { KeystoreCrypto.decrypt(it) }.orEmpty(),
            blockResponseMode = parseEnum(prefs[Keys.BLOCK_RESPONSE_MODE], BlockResponseMode.ZERO_IP),
            failMode = parseEnum(prefs[Keys.FAIL_MODE], FailMode.FAIL_OPEN),
            engineMode = parseEnum(prefs[Keys.ENGINE_MODE], VpnEngineMode.FULL_TUNNEL),
            enableIpv6 = prefs[Keys.ENABLE_IPV6] ?: true,
            blockDotPort853 = prefs[Keys.BLOCK_DOT_853] ?: false,
            blockQuicUdp443 = prefs[Keys.BLOCK_QUIC_443] ?: false,
            backgroundMode = prefs[Keys.BACKGROUND_MODE] ?: false,
            autoStartOnBoot = prefs[Keys.AUTO_START_BOOT] ?: false,
            autoUpdateFilters = prefs[Keys.AUTO_UPDATE_FILTERS] ?: true,
            appRoutingMode = parseEnum(prefs[Keys.APP_ROUTING_MODE], AppRoutingMode.ALL_APPS),
            selectedAppPackages = prefs[Keys.SELECTED_APPS].orEmpty()
        )
    }

    /** One-time upgrade flag: the stronger default protection level has been applied. */
    val protectionV2Applied: Flow<Boolean> = context.adShieldDataStore.data.map { it[Keys.PROTECTION_V2] ?: false }

    suspend fun markProtectionV2Applied() {
        context.adShieldDataStore.edit { it[Keys.PROTECTION_V2] = true }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.adShieldDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDnsProvider(providerId: String) {
        context.adShieldDataStore.edit { it[Keys.DNS_PROVIDER_ID] = providerId }
    }

    suspend fun setDnsProtocol(protocol: DnsProtocol) {
        context.adShieldDataStore.edit { it[Keys.DNS_PROTOCOL] = protocol.name }
    }

    suspend fun setCustomDohUrl(url: String) {
        val trimmed = url.trim()
        context.adShieldDataStore.edit {
            it[Keys.CUSTOM_DOH_URL_ENC] = if (trimmed.isEmpty()) "" else KeystoreCrypto.encrypt(trimmed)
        }
    }

    suspend fun setBlockResponseMode(mode: BlockResponseMode) {
        context.adShieldDataStore.edit { it[Keys.BLOCK_RESPONSE_MODE] = mode.name }
    }

    suspend fun setFailMode(mode: FailMode) {
        context.adShieldDataStore.edit { it[Keys.FAIL_MODE] = mode.name }
    }

    suspend fun setEngineMode(mode: VpnEngineMode) {
        context.adShieldDataStore.edit { it[Keys.ENGINE_MODE] = mode.name }
    }

    suspend fun setEnableIpv6(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.ENABLE_IPV6] = enabled }
    }

    suspend fun setBlockDotPort853(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.BLOCK_DOT_853] = enabled }
    }

    suspend fun setBlockQuicUdp443(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.BLOCK_QUIC_443] = enabled }
    }

    suspend fun setBackgroundMode(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.BACKGROUND_MODE] = enabled }
    }

    suspend fun setAutoStartOnBoot(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.AUTO_START_BOOT] = enabled }
    }

    suspend fun setAutoUpdateFilters(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.AUTO_UPDATE_FILTERS] = enabled }
    }

    suspend fun setAppRoutingMode(mode: AppRoutingMode) {
        context.adShieldDataStore.edit { it[Keys.APP_ROUTING_MODE] = mode.name }
    }

    suspend fun toggleAppSelection(packageName: String) {
        context.adShieldDataStore.edit { prefs ->
            val current = prefs[Keys.SELECTED_APPS].orEmpty().toMutableSet()
            if (!current.add(packageName)) current.remove(packageName)
            prefs[Keys.SELECTED_APPS] = current
        }
    }

    suspend fun resetAppRouting() {
        context.adShieldDataStore.edit { prefs ->
            prefs[Keys.APP_ROUTING_MODE] = AppRoutingMode.ALL_APPS.name
            prefs[Keys.SELECTED_APPS] = emptySet()
        }
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
