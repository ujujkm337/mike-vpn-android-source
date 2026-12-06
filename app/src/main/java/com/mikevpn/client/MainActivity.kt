package com.mikevpn.client

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mikevpn.client.data.CommunityFeedRepository
import com.mikevpn.client.data.MikeVpnAppState
import com.mikevpn.client.engine.MikeVpnService
import com.mikevpn.client.engine.VpnPhase
import com.mikevpn.client.engine.VpnRuntimeState
import com.mikevpn.client.engine.VpnUiState
import com.mikevpn.client.policy.AppRoutingMode
import com.mikevpn.client.policy.DomainAction
import com.mikevpn.client.policy.DomainPolicy
import com.mikevpn.client.policy.DomainRule
import com.mikevpn.client.profile.VlessProfile
import com.mikevpn.client.profile.VlessUriParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MikeVpnTheme { MikeVpnHome() } }
    }
}

@Composable
private fun MikeVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF74F3C1),
            onPrimary = Color(0xFF071A13),
            secondary = Color(0xFF91B6FF),
            tertiary = Color(0xFFFFCA70),
            background = Color(0xFF080D14),
            surface = Color(0xFF111824),
            surfaceVariant = Color(0xFF1A2433),
            onSurface = Color(0xFFE9EFF8),
            onSurfaceVariant = Color(0xFFA7B2C3),
            outlineVariant = Color(0xFF303B4C),
        ),
        content = content,
    )
}

private enum class MainTab(val title: String, val glyph: String) {
    OVERVIEW("Обзор", "◉"),
    PROFILES("Профили", "◈"),
    ROUTING("Маршруты", "⇄"),
    FILTERS("Фильтры", "⌁"),
    DEBUG("Диагностика", "▤"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MikeVpnHome() {
    val context = LocalContext.current
    val settingsStore = remember { MikeVpnAppState(context) }
    val settings by settingsStore.state.collectAsState()
    val vpnState by VpnRuntimeState.state.collectAsState()

    val selectedProfile = settings.selectedProfile
    val adBlockEnabled = settings.adBlockEnabled
    val appMode = settings.appRoutingMode
    val selectedPackages = settings.selectedPackages
    val domainRules = settings.domainRules
    val adAllowlist = settings.adAllowlist

    var selectedTab by remember { mutableStateOf(MainTab.OVERVIEW) }
    var showServers by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var showDomainRules by remember { mutableStateOf(false) }
    var showAdAllowlist by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var pendingChanges by remember { mutableStateOf(false) }
    var pendingConnectUri by remember { mutableStateOf<String?>(null) }
    val anyDialogOpen = showServers || showApps || showDomainRules || showAdAllowlist || showLicenses
    BackHandler(enabled = selectedTab != MainTab.OVERVIEW && !anyDialogOpen) { selectedTab = MainTab.OVERVIEW }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = pendingConnectUri
        if (result.resultCode == Activity.RESULT_OK && !uri.isNullOrBlank()) {
            launchVpnService(context, uri, restart = vpnState.phase == VpnPhase.CONNECTED)
            pendingChanges = false
        } else {
            Toast.makeText(context, "Разрешение VPN не выдано", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestConnect(profile: VlessProfile, restart: Boolean = false) {
        pendingConnectUri = profile.originalUri
        val permissionIntent = VpnService.prepare(context)
        if (permissionIntent == null) {
            launchVpnService(context, profile.originalUri, restart)
            pendingChanges = false
        } else {
            vpnPermissionLauncher.launch(permissionIntent)
        }
    }

    fun selectProfile(profile: VlessProfile) {
        runCatching { settingsStore.saveSelectedProfile(profile) }
            .onSuccess {
                if (vpnState.phase == VpnPhase.CONNECTED) pendingChanges = true
                showServers = false
                selectedTab = MainTab.OVERVIEW
            }
            .onFailure {
                Toast.makeText(context, "Не удалось безопасно сохранить профиль на устройстве", Toast.LENGTH_LONG).show()
            }
    }

    val visibleTabs = if (BuildConfig.DEBUG) MainTab.entries else MainTab.entries.filterNot { it == MainTab.DEBUG }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("MIKE VPN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 2.sp)
                            Text(selectedTab.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        if (BuildConfig.DEBUG) DebugBuildBadge()
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                visibleTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Text(tab.glyph, style = MaterialTheme.typography.titleMedium) },
                        label = { Text(tab.title, maxLines = 1) },
                        alwaysShowLabel = true,
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (pendingChanges && vpnState.phase == VpnPhase.CONNECTED) {
                PendingChangesBanner(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    onReconnect = { selectedProfile?.let { requestConnect(it, restart = true) } },
                    enabled = selectedProfile != null,
                )
            }
            when (selectedTab) {
                MainTab.OVERVIEW -> OverviewScreen(
                    modifier = Modifier.weight(1f),
                    state = vpnState,
                    selectedProfile = selectedProfile,
                    adBlockEnabled = adBlockEnabled,
                    appMode = appMode,
                    onConnect = { selectedProfile?.let { requestConnect(it, restart = vpnState.phase == VpnPhase.CONNECTED) } },
                    onDisconnect = {
                        context.startService(Intent(context, MikeVpnService::class.java).setAction(MikeVpnService.ACTION_DISCONNECT))
                        pendingChanges = false
                    },
                    onChooseProfile = { showServers = true },
                    onOpenFilters = { selectedTab = MainTab.FILTERS },
                    onOpenRouting = { selectedTab = MainTab.ROUTING },
                    onOpenLicenses = { showLicenses = true },
                )
                MainTab.PROFILES -> ProfilesScreen(
                    modifier = Modifier.weight(1f),
                    profile = selectedProfile,
                    phase = vpnState.phase,
                    onManage = { showServers = true },
                    onConnect = { selectedProfile?.let { requestConnect(it) } },
                )
                MainTab.ROUTING -> RoutingScreen(
                    modifier = Modifier.weight(1f),
                    mode = appMode,
                    selectedCount = selectedPackages.size,
                    onManage = { showApps = true },
                )
                MainTab.FILTERS -> FiltersScreen(
                    modifier = Modifier.weight(1f),
                    enabled = adBlockEnabled,
                    allowlistCount = adAllowlist.size,
                    domainRules = domainRules,
                    blockedCount = vpnState.blockedDomainCount,
                    blocklistStale = vpnState.blocklistStale,
                    blocklistFromCache = vpnState.blocklistFromCache,
                    onEnabledChange = {
                        settingsStore.setAdBlockEnabled(it)
                        if (vpnState.phase == VpnPhase.CONNECTED) pendingChanges = true
                    },
                    onEditAllowlist = { showAdAllowlist = true },
                    onEditDomainRules = { showDomainRules = true },
                )
                MainTab.DEBUG -> if (BuildConfig.DEBUG) {
                    VariantTools(modifier = Modifier.weight(1f))
                } else {
                    OverviewScreen(
                        modifier = Modifier.weight(1f),
                        state = vpnState,
                        selectedProfile = selectedProfile,
                        adBlockEnabled = adBlockEnabled,
                        appMode = appMode,
                        onConnect = { selectedProfile?.let { requestConnect(it) } },
                        onDisconnect = { context.startService(Intent(context, MikeVpnService::class.java).setAction(MikeVpnService.ACTION_DISCONNECT)) },
                        onChooseProfile = { showServers = true },
                        onOpenFilters = { selectedTab = MainTab.FILTERS },
                        onOpenRouting = { selectedTab = MainTab.ROUTING },
                        onOpenLicenses = { showLicenses = true },
                    )
                }
            }
        }
    }

    if (showServers) {
        ServerDialog(selectedProfile = selectedProfile, onSelect = ::selectProfile, onDismiss = { showServers = false })
    }
    if (showApps) {
        AppRoutingDialog(
            context = context,
            initialMode = appMode,
            initialSelection = selectedPackages,
            onSave = { mode, packages ->
                settingsStore.saveAppRouting(mode, packages)
                if (vpnState.phase == VpnPhase.CONNECTED) pendingChanges = true
                showApps = false
            },
            onDismiss = { showApps = false },
        )
    }
    if (showDomainRules) {
        DomainRulesDialog(
            initialRules = domainRules,
            onSave = { rules ->
                settingsStore.saveDomainRules(rules)
                if (vpnState.phase == VpnPhase.CONNECTED) pendingChanges = true
                showDomainRules = false
            },
            onDismiss = { showDomainRules = false },
        )
    }
    if (showAdAllowlist) {
        AdAllowlistDialog(
            initialDomains = adAllowlist,
            onSave = { domains ->
                settingsStore.saveAdAllowlist(domains)
                if (vpnState.phase == VpnPhase.CONNECTED) pendingChanges = true
                showAdAllowlist = false
            },
            onDismiss = { showAdAllowlist = false },
        )
    }
    if (showLicenses) LicensesDialog(context = context, onDismiss = { showLicenses = false })
}

@Composable
private fun DebugBuildBadge() {
    Surface(shape = RoundedCornerShape(50), color = Color(0xFF392C4C)) {
        Text("DEBUG", modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = Color(0xFFD6B9FF), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
    }
}

@Composable
private fun OverviewScreen(
    modifier: Modifier,
    state: VpnUiState,
    selectedProfile: VlessProfile?,
    adBlockEnabled: Boolean,
    appMode: AppRoutingMode,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onChooseProfile: () -> Unit,
    onOpenFilters: () -> Unit,
    onOpenRouting: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    ScrollPage(modifier) {
        StatusHero(state = state, profile = selectedProfile, onConnect = onConnect, onDisconnect = onDisconnect, onChooseProfile = onChooseProfile)
        SectionHeading("КОНФИГУРАЦИЯ", "Текущая политика туннеля")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickInfoCard(
                modifier = Modifier.weight(1f),
                eyebrow = "ФИЛЬТР",
                title = if (adBlockEnabled) "Активен" else "Отключён",
                subtitle = "HaGeZi Multi Normal",
                accent = if (adBlockEnabled) Color(0xFF75E0BB) else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onOpenFilters,
            )
            QuickInfoCard(
                modifier = Modifier.weight(1f),
                eyebrow = "ПРИЛОЖЕНИЯ",
                title = if (appMode == AppRoutingMode.ALL_EXCEPT_SELECTED) "Исключения" else "Allow-list",
                subtitle = routingModeLabel(appMode),
                accent = Color(0xFF8CAEFF),
                onClick = onOpenRouting,
            )
        }
        if (state.phase == VpnPhase.ERROR || !state.message.isNullOrBlank()) {
            NoticeCard(
                title = if (state.phase == VpnPhase.ERROR) "Требует внимания" else "Статус фильтрации",
                body = state.message ?: "Состояние доступно в диагностике.",
                tone = if (state.phase == VpnPhase.ERROR) NoticeTone.ERROR else NoticeTone.INFO,
            )
        }
        NoticeCard(
            title = "Сеть сообщества",
            body = "Публичные узлы не проверены как доверенные. Для чувствительных задач используйте только сервер, оператору которого доверяете.",
            tone = NoticeTone.WARNING,
        )
        TextButton(onClick = onOpenLicenses, modifier = Modifier.fillMaxWidth()) { Text("Открытые источники и лицензии") }
    }
}

@Composable
private fun StatusHero(
    state: VpnUiState,
    profile: VlessProfile?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onChooseProfile: () -> Unit,
) {
    val accent = statusColor(state.phase)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = 0.14f)) {
                    Text("●", modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp), color = accent, style = MaterialTheme.typography.titleMedium)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("СОСТОЯНИЕ ТУННЕЛЯ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.4.sp)
                    Text(phaseLabel(state.phase), style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.Bold)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            if (profile == null) {
                Text("Добавьте VLESS-профиль, чтобы начать.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onChooseProfile, modifier = Modifier.fillMaxWidth()) { Text("Добавить профиль") }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(profile.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${profile.server}:${profile.port}  ·  ${profile.security.uppercase()} / ${profile.network.uppercase()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onChooseProfile, modifier = Modifier.weight(1f)) { Text("Сменить") }
                    when (state.phase) {
                        VpnPhase.CONNECTED -> Button(onClick = onDisconnect, modifier = Modifier.weight(1.3f)) { Text("Отключить") }
                        VpnPhase.CONNECTING -> Button(onClick = {}, enabled = false, modifier = Modifier.weight(1.3f)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Запуск…")
                        }
                        else -> Button(onClick = onConnect, modifier = Modifier.weight(1.3f)) { Text("Подключить") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilesScreen(modifier: Modifier, profile: VlessProfile?, phase: VpnPhase, onManage: () -> Unit, onConnect: () -> Unit) {
    ScrollPage(modifier) {
        SectionHeading("ПРОФИЛИ", "Управление точками подключения")
        if (profile == null) {
            EmptyStateCard("Профилей пока нет", "Добавьте VLESS-ссылку вручную или загрузите список сообщества. Ничего не подключается без вашего выбора.", onManage, "Добавить профиль")
        } else {
            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("ВЫБРАННЫЙ ПРОФИЛЬ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp)
                            Text(profile.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        }
                        StatusPill(text = if (phase == VpnPhase.CONNECTED) "АКТИВЕН" else "СОХРАНЁН", accent = if (phase == VpnPhase.CONNECTED) Color(0xFF75E0BB) else Color(0xFF8CAEFF))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    DetailRow("Сервер", "${profile.server}:${profile.port}")
                    DetailRow("Транспорт", "${profile.network.uppercase()} · ${profile.security.uppercase()}")
                    DetailRow("Секреты", "VLESS URI хранится в Android Keystore")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onManage, modifier = Modifier.weight(1f)) { Text("Управлять") }
                        Button(onClick = onConnect, enabled = phase != VpnPhase.CONNECTING && phase != VpnPhase.CONNECTED, modifier = Modifier.weight(1f)) { Text("Подключить") }
                    }
                }
            }
        }
        NoticeCard("Перед подключением", "Публичный feed может содержать неработающие или недоверенные узлы. Проверяйте оператора сервера.", NoticeTone.WARNING)
    }
}

@Composable
private fun RoutingScreen(modifier: Modifier, mode: AppRoutingMode, selectedCount: Int, onManage: () -> Unit) {
    ScrollPage(modifier) {
        SectionHeading("МАРШРУТИЗАЦИЯ", "Какие приложения проходят через VPN")
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("РЕЖИМ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp)
                Text(routingModeLabel(mode), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(if (mode == AppRoutingMode.ALL_EXCEPT_SELECTED) "Все приложения идут через туннель, кроме списка ниже." else "В туннель попадают только приложения из списка ниже.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                DetailRow("Выбрано приложений", selectedCount.toString())
                DetailRow("Изменение списка", "Потребуется переподключение VPN")
                Button(onClick = onManage, modifier = Modifier.fillMaxWidth()) { Text("Настроить список приложений") }
            }
        }
        NoticeCard("Ограничение Android", "Для одного VPN Android применяет либо allow-list, либо deny-list. Приложения вне VPN используют системную сеть и DNS; доменные правила Mike VPN к ним не применяются.", NoticeTone.INFO)
    }
}

@Composable
private fun FiltersScreen(
    modifier: Modifier,
    enabled: Boolean,
    allowlistCount: Int,
    domainRules: List<DomainRule>,
    blockedCount: Int?,
    blocklistStale: Boolean?,
    blocklistFromCache: Boolean?,
    onEnabledChange: (Boolean) -> Unit,
    onEditAllowlist: () -> Unit,
    onEditDomainRules: () -> Unit,
) {
    ScrollPage(modifier) {
        SectionHeading("ФИЛЬТРАЦИЯ", "DNS и правила назначения")
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("HaGeZi Multi Normal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Реклама и трекеры · список из upstream", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = enabled, onCheckedChange = onEnabledChange)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                DetailRow("Состояние", if (enabled) "Включён" else "Отключён")
                DetailRow("В активной конфигурации", blockedCount?.toString() ?: "Подключитесь для загрузки")
                DetailRow(
                    "Копия списка",
                    when {
                        !enabled -> "Фильтр выключен"
                        blockedCount == null -> "Появится после подключения"
                        blocklistStale == true -> "Используется устаревший кэш"
                        blocklistFromCache == true -> "Загружен из локального кэша"
                        else -> "Обновлён при подключении"
                    },
                )
                DetailRow("Исключения", "$allowlistCount доменов")
                OutlinedButton(onClick = onEditAllowlist, modifier = Modifier.fillMaxWidth()) { Text("Исключения adblock") }
            }
        }
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Пользовательские правила", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${domainRules.size} правил · применяются к домену и поддоменам", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (domainRules.isNotEmpty()) {
                    domainRules.take(4).forEach { rule ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(rule.domain, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            StatusPill(actionLabel(rule.action).uppercase(), when (rule.action) {
                                DomainAction.PROXY -> Color(0xFF8CAEFF)
                                DomainAction.DIRECT -> Color(0xFF75E0BB)
                                DomainAction.BLOCK -> Color(0xFFFF8A84)
                            })
                        }
                    }
                } else Text("Правил пока нет.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onEditDomainRules, modifier = Modifier.fillMaxWidth()) { Text("Редактировать правила") }
            }
        }
        NoticeCard("Приоритет", "Явное adblock-исключение → самое специфичное пользовательское правило → блок-лист. DoH/DoT внутри приложений могут обходить DNS-фильтрацию.", NoticeTone.WARNING)
        NoticeCard("DNS", "В первой версии используется внутренний DNS-механизм. Настройка своего DNS для каждого приложения пока не реализована.", NoticeTone.INFO)
    }
}

@Composable
private fun ScrollPage(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
private fun SectionHeading(eyebrow: String, title: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(eyebrow, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.5.sp)
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QuickInfoCard(modifier: Modifier, eyebrow: String, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
    Card(modifier = modifier.clickable(onClick = onClick), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(eyebrow, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
            Text(title, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
private fun PendingChangesBanner(modifier: Modifier, onReconnect: () -> Unit, enabled: Boolean) {
    Card(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF32291A))) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, end = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Есть несохранённые в туннеле изменения", style = MaterialTheme.typography.labelLarge, color = Color(0xFFFFD479))
                Text("Переподключитесь, чтобы применить правила.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onReconnect, enabled = enabled) { Text("Применить") }
        }
    }
}

private enum class NoticeTone { INFO, WARNING, ERROR }

@Composable
private fun NoticeCard(title: String, body: String, tone: NoticeTone) {
    val color = when (tone) {
        NoticeTone.INFO -> Color(0xFF8CAEFF)
        NoticeTone.WARNING -> Color(0xFFFFD479)
        NoticeTone.ERROR -> Color(0xFFFF8A84)
    }
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.10f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = color, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptyStateCard(title: String, body: String, onClick: () -> Unit, buttonLabel: String) {
    Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("◈", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(buttonLabel) }
        }
    }
}

@Composable
private fun StatusPill(text: String, accent: Color) {
    Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = 0.13f)) {
        Text(text, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = accent, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun ServerDialog(
    selectedProfile: VlessProfile?,
    onSelect: (VlessProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf(emptyList<VlessProfile>()) }
    var loading by remember { mutableStateOf(false) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var manualUri by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Серверы") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Публичный список — сторонние узлы без гарантии доступности или приватности. Подключайтесь только к серверу, которому доверяете.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            scope.launch {
                                loading = true
                                feedError = null
                                try {
                                    profiles = withContext(Dispatchers.IO) { CommunityFeedRepository().fetchProfiles() }
                                    if (profiles.isEmpty()) feedError = "Подходящих VLESS-профилей не найдено. Попробуйте ручной импорт."
                                } catch (_: Exception) {
                                    feedError = "Не удалось загрузить список. Проверьте интернет или добавьте ссылку вручную."
                                } finally {
                                    loading = false
                                }
                            }
                        },
                        enabled = !loading,
                    ) { Text(if (loading) "Загрузка…" else "Обновить публичный список") }
                    if (loading) CircularProgressIndicator()
                }
                feedError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(
                    value = manualUri,
                    onValueChange = { manualUri = it; manualError = null },
                    label = { Text("VLESS-ссылка") },
                    placeholder = { Text("vless://…") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 3,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        try {
                            onSelect(VlessUriParser.parse(manualUri))
                        } catch (_: Exception) {
                            manualError = "Ссылка не распознана. Нужен корректный VLESS URI."
                        }
                    }, enabled = manualUri.isNotBlank()) { Text("Проверить и выбрать") }
                    if (selectedProfile != null) Text("Выбран: ${selectedProfile.name.take(24)}", style = MaterialTheme.typography.bodySmall)
                }
                manualError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (profiles.isNotEmpty()) {
                    Text("Динамический индекс · ${profiles.size} подходящих профилей", style = MaterialTheme.typography.labelMedium)
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(profiles, key = { "${it.server}:${it.port}:${it.uuid}" }) { profile ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(profile) }
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(profile.name, style = MaterialTheme.typography.bodyMedium)
                                Text("${profile.server}:${profile.port} · ${profile.network}/${profile.security}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } },
    )
}

private data class AppChoice(val packageName: String, val label: String)

@Composable
private fun AppRoutingDialog(
    context: Context,
    initialMode: AppRoutingMode,
    initialSelection: Set<String>,
    onSave: (AppRoutingMode, Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(initialMode) }
    var selected by remember { mutableStateOf(initialSelection) }
    var apps by remember { mutableStateOf(emptyList<AppChoice>()) }
    var loading by remember { mutableStateOf(true) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Маршрутизация приложений") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeOption(
                    selected = mode == AppRoutingMode.ALL_EXCEPT_SELECTED,
                    title = "Все через VPN, кроме выбранных",
                    onClick = { mode = AppRoutingMode.ALL_EXCEPT_SELECTED },
                )
                ModeOption(
                    selected = mode == AppRoutingMode.ONLY_SELECTED,
                    title = "Только выбранные через VPN",
                    onClick = { mode = AppRoutingMode.ONLY_SELECTED },
                )
                Text("Android применяет один режим за раз. Изменения потребуют переподключения.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (loading) {
                    CircularProgressIndicator()
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(apps, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    selected = if (app.packageName in selected) selected - app.packageName else selected + app.packageName
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = app.packageName in selected,
                                    onCheckedChange = { checked -> selected = if (checked) selected + app.packageName else selected - app.packageName },
                                )
                                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(mode, selected) },
                enabled = !loading && (mode != AppRoutingMode.ONLY_SELECTED || selected.isNotEmpty()),
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ModeOption(selected: Boolean, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(title)
    }
}

@Composable
private fun DomainRulesDialog(
    initialRules: List<DomainRule>,
    onSave: (List<DomainRule>) -> Unit,
    onDismiss: () -> Unit,
) {
    var rules by remember { mutableStateOf(initialRules) }
    var domain by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(DomainAction.BLOCK) }
    var actionMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Правила сайтов и доменов") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Правило применяется к домену и его поддоменам. Для исключения из рекламного списка используйте отдельный allowlist.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it; error = null },
                    label = { Text("Домен, например example.com") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { actionMenu = true }) { Text(actionLabel(action)) }
                    DropdownMenu(expanded = actionMenu, onDismissRequest = { actionMenu = false }) {
                        DomainAction.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(actionLabel(option)) },
                                onClick = { action = option; actionMenu = false },
                            )
                        }
                    }
                    Button(onClick = {
                        try {
                            val normalized = DomainPolicy.normalizeDomain(domain)
                            rules = (rules.filterNot { it.domain == normalized } + DomainRule(normalized, action))
                                .takeLast(MAX_USER_DOMAIN_RULES)
                            domain = ""
                            error = null
                        } catch (_: Exception) {
                            error = "Введите корректный домен без URL или порта."
                        }
                    }, enabled = domain.isNotBlank()) { Text("Добавить") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    items(rules, key = { it.domain }) { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rule.domain, style = MaterialTheme.typography.bodyMedium)
                                Text(actionLabel(rule.action), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { rules = rules.filterNot { it.domain == rule.domain } }) { Text("Удалить") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(rules) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun AdAllowlistDialog(
    initialDomains: Set<String>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialDomains.sorted().joinToString("\n")) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Исключения блокировщика") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Домены из этого списка не будут заблокированы рекламным фильтром. Разделяйте домены переносами строк или запятыми.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5,
                    maxLines = 8,
                    label = { Text("Домены-исключения") },
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val values = text.split(',', '\n', '\r').map(String::trim).filter(String::isNotEmpty)
                val normalized = values.mapNotNull { raw -> runCatching { DomainPolicy.normalizeDomain(raw) }.getOrNull() }
                if (normalized.size != values.size) error = "В списке есть некорректный домен. Проверьте формат и сохраните снова."
                else onSave(normalized.toSet())
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Suppress("DEPRECATION")
private fun loadLaunchableApps(context: Context): List<AppChoice> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val packageManager = context.packageManager
    return packageManager.queryIntentActivities(intent, 0)
        .mapNotNull { info ->
            val name = info.activityInfo?.packageName ?: return@mapNotNull null
            if (name == context.packageName) return@mapNotNull null
            val label = runCatching { info.loadLabel(packageManager).toString() }.getOrNull()?.takeIf(String::isNotBlank) ?: name
            AppChoice(name, label)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

private fun launchVpnService(context: Context, uri: String, restart: Boolean) {
    val action = if (restart) MikeVpnService.ACTION_RESTART else MikeVpnService.ACTION_CONNECT
    val intent = Intent(context, MikeVpnService::class.java)
        .setAction(action)
        .putExtra(MikeVpnService.EXTRA_PROFILE_URI, uri)
    ContextCompat.startForegroundService(context, intent)
}

private fun statusColor(phase: VpnPhase): Color = when (phase) {
    VpnPhase.DISCONNECTED -> Color(0xFF99A9A1)
    VpnPhase.CONNECTING -> Color(0xFFFFD479)
    VpnPhase.CONNECTED -> Color(0xFF9AF1C5)
    VpnPhase.ERROR -> Color(0xFFFF8F86)
}

private fun phaseLabel(phase: VpnPhase): String = when (phase) {
    VpnPhase.DISCONNECTED -> "Не подключено"
    VpnPhase.CONNECTING -> "Подключение…"
    VpnPhase.CONNECTED -> "Защищённое соединение"
    VpnPhase.ERROR -> "Не удалось подключиться"
}

private fun routingModeLabel(mode: AppRoutingMode): String = when (mode) {
    AppRoutingMode.ONLY_SELECTED -> "Только выбранные через VPN"
    AppRoutingMode.ALL_EXCEPT_SELECTED -> "Все, кроме выбранных"
}

private fun actionLabel(action: DomainAction): String = when (action) {
    DomainAction.PROXY -> "Через VPN"
    DomainAction.DIRECT -> "Напрямую"
    DomainAction.BLOCK -> "Блокировать"
}

private const val MAX_USER_DOMAIN_RULES = 300
