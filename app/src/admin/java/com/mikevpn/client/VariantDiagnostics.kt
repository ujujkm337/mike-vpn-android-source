package com.mikevpn.client

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

internal enum class DiagnosticLevel { INFO, WARNING, ERROR }

/** A deliberately small, in-memory and redacted event. Never contains a profile URI or traffic data. */
internal data class DiagnosticEvent(
    val id: Long,
    val timestampMillis: Long,
    val level: DiagnosticLevel,
    val component: String,
    val summary: String,
)

internal object VariantDiagnostics {
    private const val MAX_EVENTS = 300
    private val sequence = AtomicLong()
    private val lock = Any()
    private val mutableEvents = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val events = mutableEvents.asStateFlow()

    fun connecting() = append(DiagnosticLevel.INFO, "VPN", "Запрошен запуск туннеля")
    fun interfaceReady() = append(DiagnosticLevel.INFO, "TUN", "Android VPN-интерфейс создан")
    fun coreReady() = append(DiagnosticLevel.INFO, "XRAY", "Xray core и локальные assets готовы")
    fun connected() = append(DiagnosticLevel.INFO, "VPN", "Туннель запущен")
    fun disconnected() = append(DiagnosticLevel.INFO, "VPN", "Туннель остановлен")
    fun failed(safeReason: String? = null) = append(
        DiagnosticLevel.ERROR,
        "VPN",
        "Запуск завершился ошибкой: ${safeReason?.take(100) ?: "детали не записаны"}; URI и UUID не записываются",
    )
    fun manualCheck() = append(DiagnosticLevel.INFO, "CHECK", "Запущена локальная проверка устройства")

    fun blocklistLoaded(domainCount: Int, stale: Boolean, fromCache: Boolean) {
        val level = if (domainCount == 0 || stale) DiagnosticLevel.WARNING else DiagnosticLevel.INFO
        val freshness = when {
            domainCount == 0 -> "список недоступен"
            stale && fromCache -> "используется сохранённая копия"
            stale -> "кэш устарел"
            fromCache -> "загружен из локального кэша"
            else -> "обновлён"
        }
        append(level, "FILTER", "HaGeZi: $domainCount доменов; $freshness")
    }

    fun selfCheckCompleted(passed: Int, warnings: Int, failed: Int) {
        val level = if (failed > 0) DiagnosticLevel.ERROR else if (warnings > 0) DiagnosticLevel.WARNING else DiagnosticLevel.INFO
        append(level, "CHECK", "Проверка завершена: $passed OK, $warnings предупреждений, $failed ошибок")
    }

    fun clear() = synchronized(lock) { mutableEvents.value = emptyList() }

    fun exportText(): String = synchronized(lock) {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        mutableEvents.value.joinToString("\n") { event ->
            "${formatter.format(Date(event.timestampMillis))} [${event.level}] [${event.component}] ${event.summary}"
        }
    }

    private fun append(level: DiagnosticLevel, component: String, summary: String) {
        synchronized(lock) {
            val event = DiagnosticEvent(
                id = sequence.incrementAndGet(),
                timestampMillis = System.currentTimeMillis(),
                level = level,
                component = component.take(16),
                summary = summary.take(140),
            )
            mutableEvents.value = (mutableEvents.value + event).takeLast(MAX_EVENTS)
        }
    }
}
