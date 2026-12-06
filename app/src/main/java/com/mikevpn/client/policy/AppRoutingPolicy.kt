package com.mikevpn.client.policy

/** Product policy compiled to Android's mutually exclusive allow-list or disallow-list. */
data class AppRoutingPolicy(
    val mode: AppRoutingMode,
    val selectedPackageNames: Set<String>,
) {
    init {
        require(selectedPackageNames.none(String::isBlank)) { "Package names must not be blank" }
    }

    fun includesInVpn(packageName: String): Boolean = when (mode) {
        AppRoutingMode.ONLY_SELECTED -> packageName in selectedPackageNames
        AppRoutingMode.ALL_EXCEPT_SELECTED -> packageName !in selectedPackageNames
    }

    /** The exact list to apply before VpnService.Builder.establish(). */
    fun androidPackageList(): Set<String> = selectedPackageNames.toSet()
}
