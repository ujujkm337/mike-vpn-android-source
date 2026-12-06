package com.mikevpn.client.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mikevpn.client.policy.AppRoutingMode
import com.mikevpn.client.policy.AppRoutingPolicy
import com.mikevpn.client.policy.DomainAction
import com.mikevpn.client.policy.DomainPolicy
import com.mikevpn.client.policy.DomainRule

/** Non-secret user preferences. Imported VLESS credentials are stored separately in ProfileVault. */
class MikeVpnPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mikevpn_preferences", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun isAdBlockEnabled(): Boolean = prefs.getBoolean(KEY_AD_BLOCK, true)

    fun setAdBlockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AD_BLOCK, enabled).apply()
    }

    fun appRoutingMode(): AppRoutingMode = runCatching {
        AppRoutingMode.valueOf(prefs.getString(KEY_APP_MODE, null) ?: AppRoutingMode.ALL_EXCEPT_SELECTED.name)
    }.getOrDefault(AppRoutingMode.ALL_EXCEPT_SELECTED)

    fun selectedPackages(): Set<String> = prefs.getStringSet(KEY_SELECTED_PACKAGES, emptySet())?.toSet().orEmpty()

    fun appRoutingPolicy(): AppRoutingPolicy = AppRoutingPolicy(appRoutingMode(), selectedPackages())

    fun saveAppRouting(mode: AppRoutingMode, packageNames: Set<String>) {
        prefs.edit()
            .putString(KEY_APP_MODE, mode.name)
            .putStringSet(KEY_SELECTED_PACKAGES, packageNames.toSet())
            .apply()
    }

    fun adAllowlist(): Set<String> = prefs.getStringSet(KEY_AD_ALLOWLIST, emptySet())?.toSet().orEmpty()
        .mapNotNull { runCatching { DomainPolicy.normalizeDomain(it) }.getOrNull() }
        .toSet()

    fun saveAdAllowlist(domains: Set<String>) {
        val normalized = domains.mapNotNull { runCatching { DomainPolicy.normalizeDomain(it) }.getOrNull() }.toSet()
        prefs.edit().putStringSet(KEY_AD_ALLOWLIST, normalized).apply()
    }

    fun domainRules(): List<DomainRule> {
        val json = prefs.getString(KEY_DOMAIN_RULES, null) ?: return emptyList()
        val type = object : TypeToken<List<DomainRule>>() {}.type
        return runCatching {
            val entries: List<DomainRule> = gson.fromJson(json, type) ?: emptyList()
            entries.mapNotNull { rule ->
                runCatching { rule.copy(domain = DomainPolicy.normalizeDomain(rule.domain)) }.getOrNull()
            }.distinctBy { it.domain }
        }.getOrDefault(emptyList())
    }

    fun saveDomainRules(rules: List<DomainRule>) {
        val normalized = rules.map { it.copy(domain = DomainPolicy.normalizeDomain(it.domain)) }
            .distinctBy { it.domain }
        prefs.edit().putString(KEY_DOMAIN_RULES, gson.toJson(normalized)).apply()
    }

    fun enabledBlocklistId(): String = "hagezi-multi-normal"

    companion object {
        private const val KEY_AD_BLOCK = "ad_block_enabled"
        private const val KEY_APP_MODE = "app_routing_mode"
        private const val KEY_SELECTED_PACKAGES = "selected_packages"
        private const val KEY_AD_ALLOWLIST = "ad_allowlist"
        private const val KEY_DOMAIN_RULES = "domain_rules"
    }
}
