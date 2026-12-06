package com.mikevpn.client.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mikevpn.client.MainActivity
import com.mikevpn.client.VariantDiagnostics
import com.mikevpn.client.R
import com.mikevpn.client.adblock.HaGeZiBlocklistRepository
import com.mikevpn.client.data.MikeVpnPreferences
import com.mikevpn.client.data.ProfileVault
import com.mikevpn.client.engine.XrayRoutingSnapshot
import com.mikevpn.client.policy.AppRoutingMode
import com.mikevpn.client.profile.VlessUriParser
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** Mike VPN's own Android VpnService. No v2rayNG activity/service is embedded here. */
class MikeVpnService : VpnService() {
    private val executor = Executors.newSingleThreadExecutor()
    private var vpnInterface: ParcelFileDescriptor? = null
    private var coreController: CoreController? = null
    private val preferences by lazy { MikeVpnPreferences(applicationContext) }
    private val profileVault by lazy { ProfileVault(applicationContext) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT, ACTION_RESTART -> {
                ensureForeground("Подключаемся…")
                val uri = intent.getStringExtra(EXTRA_PROFILE_URI) ?: profileVault.selectedUri()
                if (uri.isNullOrBlank()) {
                    VpnRuntimeState.publish(VpnUiState(VpnPhase.ERROR, message = "Сначала выберите VLESS-профиль"))
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                executor.execute { connect(uri, startId) }
            }
            ACTION_DISCONNECT -> {
                executor.execute {
                    stopTunnel()
                    VariantDiagnostics.disconnected()
                    VpnRuntimeState.publish(VpnUiState())
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
            else -> {
                // Always-on/system restart is intentionally not enabled until profile recovery and
                // device-level handover tests are complete.
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        executor.execute {
            stopTunnel()
            VpnRuntimeState.publish(VpnUiState(message = "VPN-разрешение отозвано"))
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        executor.shutdownNow()
        val current = VpnRuntimeState.state.value
        if (current.phase == VpnPhase.CONNECTED || current.phase == VpnPhase.CONNECTING) {
            VpnRuntimeState.publish(VpnUiState())
        }
        super.onDestroy()
    }

    private fun connect(uri: String, startId: Int) {
        VpnRuntimeState.publish(VpnUiState(VpnPhase.CONNECTING, message = "Подготовка защищённого туннеля"))
        VariantDiagnostics.connecting()
        stopTunnel()
        var createdInterface: ParcelFileDescriptor? = null
        var createdController: CoreController? = null
        try {
            val profile = VlessUriParser.parse(uri)
            val adBlockEnabled = preferences.isAdBlockEnabled()
            val blocklist = if (adBlockEnabled) {
                HaGeZiBlocklistRepository(applicationContext).load(refreshIfDue = true)
            } else {
                HaGeZiBlocklistRepository.Snapshot(emptySet(), 0L, isStale = false)
            }
            if (adBlockEnabled) VariantDiagnostics.blocklistLoaded(blocklist.domains.size, blocklist.isStale, blocklist.fromCache)

            val builder = Builder()
                .setSession("Mike VPN")
                .setMtu(XrayConfigBuilder.DEFAULT_MTU)
                .addAddress("10.111.222.1", 30)
                .addAddress("fd12:3456:789a::1", 126)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("2606:4700:4700::1111")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
            applyAppRouting(builder)

            createdInterface = builder.establish()
                ?: throw IllegalStateException("Android did not establish the VPN interface")
            VariantDiagnostics.interfaceReady()

            val assetsDirectory = prepareXrayAssets()
            Seq.setContext(applicationContext)
            Libv2ray.initCoreEnv(assetsDirectory.absolutePath, getOrCreateInstallId())
            VariantDiagnostics.coreReady()
            createdController = Libv2ray.newCoreController(object : CoreCallbackHandler {
                override fun startup(): Long = 0L
                override fun shutdown(): Long = 0L
                override fun onEmitStatus(code: Long, message: String?): Long = 0L
            })
            val config = XrayConfigBuilder.build(
                profile = profile,
                routing = XrayRoutingSnapshot(
                    adBlockEnabled = adBlockEnabled,
                    adBlockDomains = blocklist.domains,
                    adAllowlist = preferences.adAllowlist(),
                    domainRules = preferences.domainRules(),
                ),
            )
            createdController.startLoop(config, createdInterface.fd)
            if (!createdController.isRunning) throw IllegalStateException("Xray did not start")

            vpnInterface = createdInterface
            coreController = createdController
            createdInterface = null
            createdController = null
            VariantDiagnostics.connected()
            VpnRuntimeState.publish(
                VpnUiState(
                    phase = VpnPhase.CONNECTED,
                    profileName = profile.name,
                    message = blocklist.error,
                    blockedDomainCount = blocklist.domains.size,
                    blocklistStale = if (adBlockEnabled) blocklist.isStale else null,
                    blocklistUpdatedAtMillis = blocklist.lastSuccessfulUpdateMillis.takeIf { it > 0L },
                    blocklistFromCache = if (adBlockEnabled) blocklist.fromCache else null,
                ),
            )
            updateNotification("Подключено · ${profile.name.take(40)}")
        } catch (exception: Exception) {
            runCatching { createdController?.stopLoop() }
            runCatching { createdInterface?.close() }
            val message = safeError(exception)
            VariantDiagnostics.failed(message)
            VpnRuntimeState.publish(VpnUiState(VpnPhase.ERROR, message = message))
            updateNotification("Не удалось подключиться")
            stopSelf(startId)
        }
    }

    private fun applyAppRouting(builder: Builder) {
        val policy = preferences.appRoutingPolicy()
        when (policy.mode) {
            AppRoutingMode.ONLY_SELECTED -> {
                val packages = policy.selectedPackageNames - packageName
                require(packages.isNotEmpty()) { "В режиме «Только выбранные» выберите хотя бы одно приложение" }
                var added = 0
                packages.forEach { app ->
                    try {
                        builder.addAllowedApplication(app)
                        added++
                    } catch (_: PackageManager.NameNotFoundException) {
                        // An app can be uninstalled between the selection screen and connection.
                    }
                }
                require(added > 0) { "Выбранные приложения больше не установлены" }
            }
            AppRoutingMode.ALL_EXCEPT_SELECTED -> {
                // Exclude Mike VPN itself so Xray's own sockets use the underlying network.
                builder.addDisallowedApplication(packageName)
                (policy.selectedPackageNames - packageName).forEach { app ->
                    try {
                        builder.addDisallowedApplication(app)
                    } catch (_: PackageManager.NameNotFoundException) {
                        // Ignore removed apps; the remaining exclusions are still valid.
                    }
                }
            }
        }
    }

    private fun prepareXrayAssets(): File {
        val directory = File(filesDir, "xray-assets").apply { mkdirs() }
        listOf("geoip.dat", "geosite.dat").forEach { name ->
            val target = File(directory, name)
            if (!target.isFile || target.length() == 0L) {
                val temporary = File(directory, "$name.tmp")
                assets.open(name).use { input -> temporary.outputStream().buffered().use { output -> input.copyTo(output) } }
                if (target.exists()) target.delete()
                check(temporary.renameTo(target)) { "Xray data asset could not be installed" }
            }
        }
        return directory
    }

    private fun getOrCreateInstallId(): String {
        val prefs = getSharedPreferences("mikevpn_core", MODE_PRIVATE)
        prefs.getString(KEY_INSTALL_ID, null)?.let { return it }
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_ID, generated).apply()
        return generated
    }

    private fun stopTunnel() {
        val controller = coreController
        coreController = null
        if (controller != null) runCatching { if (controller.isRunning) controller.stopLoop() }
        val descriptor = vpnInterface
        vpnInterface = null
        runCatching { descriptor?.close() }
    }

    private fun safeError(exception: Exception): String {
        if (exception is SecurityException) return "Не удалось получить разрешение VPN. Попробуйте подключиться ещё раз."
        if (exception is java.net.SocketTimeoutException) return "Истекло время ожидания сети."
        val safeMessage = exception.message.orEmpty()
        if (safeMessage == "В режиме «Только выбранные» выберите хотя бы одно приложение") return safeMessage
        if (safeMessage == "Выбранные приложения больше не установлены") return safeMessage
        if (safeMessage.startsWith("Only VLESS links")) return "Поддерживаются VLESS-ссылки."
        if (safeMessage.startsWith("Unsupported VLESS")) return "Профиль использует неподдерживаемый транспорт или защиту."
        if (safeMessage.startsWith("VLESS") || safeMessage.startsWith("Reality")) return "Проверьте формат VLESS-профиля."
        return "Не удалось запустить туннель. Проверьте профиль и подключение к интернету."
    }

    private fun ensureForeground(message: String) {
        createNotificationChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(message),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED else 0,
        )
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(text: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_vpn_status)
        .setContentTitle("Mike VPN")
        .setContentText(text.take(80))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ))
        .addAction(
            0,
            "Отключить",
            PendingIntent.getService(
                this,
                1,
                Intent(this, MikeVpnService::class.java).setAction(ACTION_DISCONNECT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Mike VPN", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Состояние VPN-подключения"
                    },
                )
            }
        }
    }

    companion object {
        const val ACTION_CONNECT = "com.mikevpn.client.action.CONNECT"
        const val ACTION_RESTART = "com.mikevpn.client.action.RESTART"
        const val ACTION_DISCONNECT = "com.mikevpn.client.action.DISCONNECT"
        const val EXTRA_PROFILE_URI = "profile_uri"

        private const val CHANNEL_ID = "mike_vpn_connection"
        private const val NOTIFICATION_ID = 31
        private const val KEY_INSTALL_ID = "xray_install_id"
    }
}
