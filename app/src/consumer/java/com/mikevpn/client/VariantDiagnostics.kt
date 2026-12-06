package com.mikevpn.client

/** No-op implementation: the consumer release contains no admin event store. */
internal object VariantDiagnostics {
    fun connecting() = Unit
    fun interfaceReady() = Unit
    fun coreReady() = Unit
    fun connected() = Unit
    fun disconnected() = Unit
    fun failed(safeReason: String? = null) = Unit
    fun manualCheck() = Unit
    fun blocklistLoaded(domainCount: Int, stale: Boolean, fromCache: Boolean) = Unit
    fun selfCheckCompleted(passed: Int, warnings: Int, failed: Int) = Unit
}
