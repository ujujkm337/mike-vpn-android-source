package com.mikevpn.client.data

import android.content.Context
import com.mikevpn.client.policy.AppRoutingMode
import com.mikevpn.client.policy.DomainRule
import com.mikevpn.client.profile.VlessProfile
import com.mikevpn.client.profile.VlessUriParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Single source of truth for persisted user settings used by both app variants. */
internal class MikeVpnAppState(context: Context) {
    private val preferences = MikeVpnPreferences(context.applicationContext)
    private val profileVault = ProfileVault(context.applicationContext)

    private val mutableState = MutableStateFlow(loadState())
    val state = mutableState.asStateFlow()

    fun saveSelectedProfile(profile: VlessProfile) {
        profileVault.saveSelectedUri(profile.originalUri)
        mutableState.update { it.copy(selectedProfile = profile) }
    }

    fun setAdBlockEnabled(enabled: Boolean) {
        preferences.setAdBlockEnabled(enabled)
        mutableState.update { it.copy(adBlockEnabled = enabled) }
    }

    fun saveAppRouting(mode: AppRoutingMode, selectedPackages: Set<String>) {
        preferences.saveAppRouting(mode, selectedPackages)
        mutableState.update { it.copy(appRoutingMode = mode, selectedPackages = selectedPackages.toSet()) }
    }

    fun saveDomainRules(rules: List<DomainRule>) {
        preferences.saveDomainRules(rules)
        mutableState.update { it.copy(domainRules = preferences.domainRules()) }
    }

    fun saveAdAllowlist(domains: Set<String>) {
        preferences.saveAdAllowlist(domains)
        mutableState.update { it.copy(adAllowlist = preferences.adAllowlist()) }
    }

    private fun loadState(): UserSettingsState = UserSettingsState(
        selectedProfile = profileVault.selectedUri()?.let { runCatching { VlessUriParser.parse(it) }.getOrNull() },
        adBlockEnabled = preferences.isAdBlockEnabled(),
        appRoutingMode = preferences.appRoutingMode(),
        selectedPackages = preferences.selectedPackages(),
        domainRules = preferences.domainRules(),
        adAllowlist = preferences.adAllowlist(),
    )
}

internal data class UserSettingsState(
    val selectedProfile: VlessProfile?,
    val adBlockEnabled: Boolean,
    val appRoutingMode: AppRoutingMode,
    val selectedPackages: Set<String>,
    val domainRules: List<DomainRule>,
    val adAllowlist: Set<String>,
)
