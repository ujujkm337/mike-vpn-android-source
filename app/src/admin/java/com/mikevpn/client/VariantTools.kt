package com.mikevpn.client

import android.content.ClipData
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikevpn.client.adblock.HaGeZiBlocklistRepository
import com.mikevpn.client.data.MikeVpnPreferences
import com.mikevpn.client.data.ProfileVault
import com.google.gson.JsonParser
import com.mikevpn.client.engine.VpnPhase
import com.mikevpn.client.engine.VpnRuntimeState
import com.mikevpn.client.engine.XrayConfigBuilder
import com.mikevpn.client.engine.XrayRoutingSnapshot
import com.mikevpn.client.policy.DomainAction
import com.mikevpn.client.policy.DomainDecision
import com.mikevpn.client.policy.DomainDecisionSource
import com.mikevpn.client.policy.DomainPolicy
import com.mikevpn.client.profile.VlessUriParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CheckStatus { PASS, WARN, FAIL, NOTE }
private data class DeviceCheck(val title: String, val detail: String, val status: CheckStatus)
private data class PolicyPreview(val domain: String, val decision: DomainDecision, val listWarning: String?)

/** Full admin-only diagnostics workspace. No profile URI, UUID, domain query or packet data is stored. */
@Composable
internal fun VariantTools(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vpnState by VpnRuntimeState.state.collectAsState()
    val events by VariantDiagnostics.events.collectAsState()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    var checks by remember { mutableStateOf<List<DeviceCheck>>(emptyList()) }
    var checking by remember { mutableStateOf(false) }
    var errorsOnly by remember { mutableStateOf(false) }
    var testDomain by remember { mutableStateOf("") }
    var policyPreview by remember { mutableStateOf<PolicyPreview?>(null) }
    var policyError by remember { mutableStateOf<String?>(null) }
    var policyChecking by remember { mutableStateOf(false) }

    val visibleEvents = remember(events, errorsOnly) {
        events.asReversed().filter { !errorsOnly || it.level != DiagnosticLevel.INFO }
    }
    val checkSummary = remember(checks) {
        "${checks.count { it.status == CheckStatus.PASS }} OK · ${checks.count { it.status == CheckStatus.WARN }} предупреждений · ${checks.count { it.status == CheckStatus.FAIL }} ошибок"
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("ENGINEERING CONSOLE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.8.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Диагностика", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusPill("ADMIN DEBUG", Color(0xFFD6B9FF))
            }
            Text("Локальная телеметрия без URI профиля и пользовательского трафика.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("СЕССИЯ VPN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp)
                        Text(phaseText(vpnState.phase), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                    StatusPill(phaseCode(vpnState.phase), phaseColor(vpnState.phase))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                DiagnosticRow("Xray core", if (vpnState.phase == VpnPhase.CONNECTED) "Запущен" else "Не подтверждён как активный")
                DiagnosticRow("Фильтр доменов", vpnState.blockedDomainCount?.let { "$it в активной конфигурации" } ?: "Нет активной сессии")
                DiagnosticRow("Устройство", "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
                DiagnosticRow("Variant", "adminDebug · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            }
        }

        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("LOCAL SELF-CHECK", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, letterSpacing = 1.sp)
                        Text("Проверить готовность", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (checking) CircularProgressIndicator()
                }
                Text("Без подключения к узлу и без отправки диагностических данных в сеть.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            checking = true
                            VariantDiagnostics.manualCheck()
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { runLocalChecks(context) }
                                checks = result
                                checking = false
                                VariantDiagnostics.selfCheckCompleted(
                                    passed = result.count { it.status == CheckStatus.PASS },
                                    warnings = result.count { it.status == CheckStatus.WARN || it.status == CheckStatus.NOTE },
                                    failed = result.count { it.status == CheckStatus.FAIL },
                                )
                            }
                        },
                        enabled = !checking,
                        modifier = Modifier.weight(1f),
                    ) { Text("Запустить проверку") }
                    OutlinedButton(
                        onClick = {
                            val report = buildString {
                                appendLine("Mike VPN Debug · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                                appendLine("Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
                                appendLine("VPN: ${phaseText(vpnState.phase)}")
                                appendLine("Профиль и сетевой трафик в отчёт не включаются.")
                                if (checks.isNotEmpty()) {
                                    appendLine(checkSummary)
                                    checks.forEach { appendLine("${it.status}: ${it.title} — ${it.detail}") }
                                }
                                appendLine("\nСобытия:")
                                append(VariantDiagnostics.exportText())
                            }
                            scope.launch {
                                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Mike VPN Debug report", report)))
                            }
                        },
                        enabled = !checking,
                        modifier = Modifier.weight(1f),
                    ) { Text("Копировать отчёт") }
                }
                if (checks.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    Text(checkSummary, style = MaterialTheme.typography.labelMedium)
                    checks.forEach { check -> CheckRow(check) }
                }
            }
        }

        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("POLICY SIMULATOR", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, letterSpacing = 1.sp)
                Text("Проверить доменное решение", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Показывает локальный приоритет allowlist / пользовательского правила / HaGeZi. DNS-запрос и подключение не выполняются; введённый домен не попадает в журнал.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = testDomain,
                    onValueChange = { testDomain = it; policyError = null; policyPreview = null },
                    label = { Text("Домен, например ads.example") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !policyChecking,
                )
                Button(
                    onClick = {
                        policyChecking = true
                        policyError = null
                        scope.launch {
                            val result = runCatching { withContext(Dispatchers.IO) { simulatePolicy(context, testDomain) } }
                            policyPreview = result.getOrNull()
                            if (result.isFailure) policyError = "Введите корректное доменное имя без URL, пути или порта."
                            policyChecking = false
                        }
                    },
                    enabled = testDomain.isNotBlank() && !policyChecking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (policyChecking) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Расчёт…")
                    } else Text("Смоделировать правило")
                }
                policyError?.let { Text(it, color = Color(0xFFFF8A84), style = MaterialTheme.typography.bodySmall) }
                policyPreview?.let { preview ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(preview.domain, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(decisionSourceLabel(preview.decision), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(actionText(preview.decision.action).uppercase(), actionColor(preview.decision.action))
                    }
                    preview.listWarning?.let { Text(it, color = Color(0xFFFFD479), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }

        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("EVENT BUFFER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp)
                        Text("События · ${events.size}/300", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { errorsOnly = !errorsOnly }) { Text(if (errorsOnly) "Все" else "Только проблемы") }
                    TextButton(onClick = { VariantDiagnostics.clear() }, enabled = events.isNotEmpty()) { Text("Очистить") }
                }
                Text("Без URI, UUID, DNS-запросов, IP назначения и содержимого пакетов.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (visibleEvents.isEmpty()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text("Событий пока нет. Запустите локальную проверку или подключение.", modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(visibleEvents, key = { it.id }) { event -> DiagnosticEventRow(event) }
                    }
                }
            }
        }

        Text("Проверка локальная: успешный self-check не подтверждает доступность VPN-сервера или отсутствие сетевых утечек.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun simulatePolicy(context: Context, rawDomain: String): PolicyPreview {
    val appContext = context.applicationContext
    val domain = DomainPolicy.normalizeDomain(rawDomain)
    val preferences = MikeVpnPreferences(appContext)
    val adBlockEnabled = preferences.isAdBlockEnabled()
    val blocklist = if (adBlockEnabled) {
        runCatching { HaGeZiBlocklistRepository(appContext).load(refreshIfDue = false) }.getOrNull()
    } else null
    val decision = DomainPolicy(
        explicitRules = preferences.domainRules(),
        adBlockEnabled = adBlockEnabled,
        adBlockDomains = blocklist?.domains.orEmpty(),
        adAllowDomains = preferences.adAllowlist(),
    ).decisionFor(domain)
    val warning = when {
        !adBlockEnabled -> null
        blocklist == null || blocklist.domains.isEmpty() -> "В кэше нет списка: результат включает только пользовательские правила."
        blocklist.isStale -> "Кэш устарел; результат рассчитан по последней сохранённой копии."
        else -> null
    }
    return PolicyPreview(domain, decision, warning)
}

private fun decisionSourceLabel(decision: DomainDecision): String = when (decision.source) {
    DomainDecisionSource.ADBLOCK_ALLOWLIST -> "Исключение adblock · ${decision.matchedDomain.orEmpty()}"
    DomainDecisionSource.USER_RULE -> "Правило пользователя · ${decision.matchedDomain.orEmpty()}"
    DomainDecisionSource.ADBLOCK_LIST -> "HaGeZi Multi Normal · ${decision.matchedDomain.orEmpty()}"
    DomainDecisionSource.DEFAULT -> "Правило по умолчанию"
}

private fun actionText(action: DomainAction): String = when (action) {
    DomainAction.PROXY -> "Через VPN"
    DomainAction.DIRECT -> "Напрямую"
    DomainAction.BLOCK -> "Блок"
}

private fun actionColor(action: DomainAction): Color = when (action) {
    DomainAction.PROXY -> Color(0xFF91B6FF)
    DomainAction.DIRECT -> Color(0xFF75E0BB)
    DomainAction.BLOCK -> Color(0xFFFF8A84)
}

private fun runLocalChecks(context: Context): List<DeviceCheck> {
    val appContext = context.applicationContext
    val prefs = MikeVpnPreferences(appContext)
    val permissionGranted = VpnService.prepare(appContext) == null
    val profileUri = runCatching { ProfileVault(appContext).selectedUri() }.getOrNull()
    val profile = profileUri?.let { runCatching { VlessUriParser.parse(it) }.getOrNull() }
    val profileValid = profile != null
    val adBlockEnabled = prefs.isAdBlockEnabled()
    val assetResults = listOf("geoip.dat", "geosite.dat").map { name ->
        name to runCatching { appContext.assets.open(name).use { it.read() >= 0 } }.getOrDefault(false)
    }
    @Suppress("MissingPermission")
    val hasInternet = runCatching {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val active = manager?.activeNetwork
        active != null && manager.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(false)
    val blocklist = if (adBlockEnabled) {
        runCatching { HaGeZiBlocklistRepository(appContext).load(refreshIfDue = false) }.getOrNull()
    } else null
    val selectedCount = prefs.selectedPackages().size
    val configBuildValid = profile?.let { selectedProfile ->
        runCatching {
            val config = XrayConfigBuilder.build(
                profile = selectedProfile,
                routing = XrayRoutingSnapshot(
                    adBlockEnabled = adBlockEnabled,
                    adBlockDomains = blocklist?.domains.orEmpty(),
                    adAllowlist = prefs.adAllowlist(),
                    domainRules = prefs.domainRules(),
                ),
            )
            val root = JsonParser.parseString(config).asJsonObject
            val tags = root.getAsJsonArray("outbounds").map { it.asJsonObject.get("tag").asString }.toSet()
            check(setOf("proxy", "direct", "block", "dns-out").all { it in tags })
            check(!config.contains(selectedProfile.originalUri))
        }.isSuccess
    } == true

    return buildList {
        add(DeviceCheck("Разрешение VPN", if (permissionGranted) "Уже выдано" else "Нужно подтвердить системный запрос при первом подключении", if (permissionGranted) CheckStatus.PASS else CheckStatus.WARN))
        add(DeviceCheck("VLESS-профиль", if (profileValid) "Сохранён и проходит локальный разбор; содержимое скрыто" else "Профиль не выбран или не прошёл разбор", if (profileValid) CheckStatus.PASS else CheckStatus.WARN))
        add(
            DeviceCheck(
                "Сборка Xray-конфига",
                if (configBuildValid) "JSON разбирается, outbound tags согласованы; URI не выгружен" else if (profileValid) "Конфиг не прошёл локальную проверку" else "Нужен валидный профиль для проверки",
                if (configBuildValid) CheckStatus.PASS else if (profileValid) CheckStatus.FAIL else CheckStatus.WARN,
            ),
        )
        val missingAssets = assetResults.filterNot { it.second }.map { it.first }
        add(DeviceCheck("Xray geodata", if (missingAssets.isEmpty()) "geoip.dat и geosite.dat доступны" else "Не найдены: ${missingAssets.joinToString()}", if (missingAssets.isEmpty()) CheckStatus.PASS else CheckStatus.FAIL))
        add(DeviceCheck("Сетевая связность", if (hasInternet) "Android видит сеть с INTERNET capability" else "Нет активной сети с INTERNET capability", if (hasInternet) CheckStatus.PASS else CheckStatus.WARN))
        if (!prefs.isAdBlockEnabled()) {
            add(DeviceCheck("HaGeZi Multi Normal", "Фильтр выключен в настройках", CheckStatus.NOTE))
        } else if (blocklist == null || blocklist.domains.isEmpty()) {
            add(DeviceCheck("HaGeZi Multi Normal", "Рабочая копия не найдена; подключение попробует обновить список", CheckStatus.WARN))
        } else {
            val stale = blocklist.isStale
            val freshness = if (stale) "сохранённая копия устарела" else if (blocklist.fromCache) "читается локальный кэш" else "кэш актуален"
            add(DeviceCheck("HaGeZi Multi Normal", "${blocklist.domains.size} доменов · $freshness", if (stale) CheckStatus.WARN else CheckStatus.PASS))
        }
        add(DeviceCheck("Маршрутизация приложений", "$selectedCount записей выбора · пользовательский DNS для приложений не задан", CheckStatus.NOTE))
    }
}

@Composable
private fun CheckRow(check: DeviceCheck) {
    val accent = when (check.status) {
        CheckStatus.PASS -> Color(0xFF75E0BB)
        CheckStatus.WARN -> Color(0xFFFFD479)
        CheckStatus.FAIL -> Color(0xFFFF8A84)
        CheckStatus.NOTE -> Color(0xFF91B6FF)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(statusSymbol(check.status), color = accent, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(check.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(check.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DiagnosticEventRow(event: DiagnosticEvent) {
    val accent = when (event.level) {
        DiagnosticLevel.INFO -> Color(0xFF91B6FF)
        DiagnosticLevel.WARNING -> Color(0xFFFFD479)
        DiagnosticLevel.ERROR -> Color(0xFFFF8A84)
    }
    val time = remember(event.timestampMillis) { SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(event.timestampMillis)) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(event.component, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
                Text(event.level.name, style = MaterialTheme.typography.labelSmall, color = accent)
            }
            Text(event.summary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StatusPill(text: String, accent: Color) {
    Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = 0.14f)) {
        Text(text, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = accent, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 12.dp))
    }
}

private fun phaseText(phase: VpnPhase): String = when (phase) {
    VpnPhase.CONNECTED -> "Туннель активен"
    VpnPhase.CONNECTING -> "Запуск туннеля"
    VpnPhase.DISCONNECTED -> "Отключено"
    VpnPhase.ERROR -> "Ошибка подключения"
}

private fun phaseCode(phase: VpnPhase): String = when (phase) {
    VpnPhase.CONNECTED -> "CONNECTED"
    VpnPhase.CONNECTING -> "CONNECTING"
    VpnPhase.DISCONNECTED -> "IDLE"
    VpnPhase.ERROR -> "ERROR"
}

private fun phaseColor(phase: VpnPhase): Color = when (phase) {
    VpnPhase.CONNECTED -> Color(0xFF75E0BB)
    VpnPhase.CONNECTING -> Color(0xFFFFD479)
    VpnPhase.DISCONNECTED -> Color(0xFF91B6FF)
    VpnPhase.ERROR -> Color(0xFFFF8A84)
}

private fun statusSymbol(status: CheckStatus): String = when (status) {
    CheckStatus.PASS -> "✓"
    CheckStatus.WARN -> "!"
    CheckStatus.FAIL -> "×"
    CheckStatus.NOTE -> "·"
}
