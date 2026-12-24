package id.wifi.analyzer

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var wifiManager: WifiManager
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var locationManager: LocationManager

    // Navigation containers
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var tabConnection: ScrollView
    private lateinit var tabNearby: LinearLayout
    private lateinit var tabChannels: ScrollView
    private lateinit var tabGuide: ScrollView

    // Header & Banner
    private lateinit var tvStatusPill: TextView
    private lateinit var layoutPermissionBanner: LinearLayout
    private lateinit var tvBannerTitle: TextView
    private lateinit var tvBannerDesc: TextView
    private lateinit var btnBannerAction: MaterialButton

    // Tab 1: Connection
    private lateinit var tvActiveSsid: TextView
    private lateinit var tvActiveBssid: TextView
    private lateinit var tvActiveRssi: TextView
    private lateinit var tvActiveQuality: TextView
    private lateinit var pbActiveSignal: ProgressBar
    private lateinit var tvActivePercent: TextView
    private lateinit var switchDeadZoneBeep: SwitchMaterial
    private lateinit var signalHistoryView: SignalHistoryView
    private lateinit var tvDetailFreq: TextView
    private lateinit var tvDetailSpeed: TextView
    private lateinit var tvDetailStandard: TextView
    private lateinit var tvDetailSecurity: TextView
    private lateinit var tvDetailIp: TextView
    private lateinit var tvDetailGateway: TextView
    private lateinit var tvPingResult: TextView
    private lateinit var btnPingRouter: MaterialButton

    // Tab 2: Nearby
    private lateinit var tvScanSummary: TextView
    private lateinit var tvScanThrottleHint: TextView
    private lateinit var btnScanNow: MaterialButton
    private lateinit var chipGroupBandFilter: ChipGroup
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var rvNetworks: RecyclerView
    private val adapter = WifiNetworkAdapter()

    // Tab 3: Channels
    private lateinit var chipGroupChannelBand: ChipGroup
    private lateinit var tvGraphTitle: TextView
    private lateinit var channelGraphView: ChannelGraphView
    private lateinit var tvChannelRecommendations: TextView

    // Tab 4: Guide
    private lateinit var tvSystemChecklist: TextView
    private lateinit var btnOpenLocation: MaterialButton
    private lateinit var btnOpenWifi: MaterialButton

    // State
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pingExecutor = Executors.newSingleThreadExecutor()
    private var scannedNetworks: List<WifiNetworkItem> = emptyList()
    private var currentFilterBand: WifiBand? = null // null = all
    private var currentGraphBand: WifiBand = WifiBand.GHZ_24
    private var currentGatewayIp: String? = null
    private var liveWifiInfo: WifiInfo? = null
    private var isReceiverRegistered = false
    private var isNetworkCallbackRegistered = false
    private var lastBeepTimeMs = 0L
    private var toneGenerator: ToneGenerator? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        updatePermissionBannerAndGuide()
        refreshActiveConnection()
        triggerWifiScan(showFeedback = false)
    }

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val success = intent?.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false) ?: false
            swipeRefresh.isRefreshing = false
            loadScanResults()
            if (!success) {
                tvScanThrottleHint.text = "Android membatasi frekuensi pindai ulang. Menampilkan hasil terakhir."
            } else {
                tvScanThrottleHint.text = "Hasil pemindaian berhasil diperbarui."
            }
        }
    }

    private val networkCallback: ConnectivityManager.NetworkCallback =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val info = caps.transportInfo
                    if (info is WifiInfo) {
                        liveWifiInfo = info
                        runOnUiThread { refreshActiveConnection() }
                    }
                }

                override fun onLost(network: Network) {
                    liveWifiInfo = null
                    runOnUiThread { refreshActiveConnection() }
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    runOnUiThread { refreshActiveConnection() }
                }

                override fun onLost(network: Network) {
                    runOnUiThread { refreshActiveConnection() }
                }
            }
        }

    private val pollRunnable = object : Runnable {
        override fun run() {
            refreshActiveConnection()
            updatePermissionBannerAndGuide()
            mainHandler.postDelayed(this, 1500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        bindViews()
        setupListeners()
        setupRecycler()

        if (!hasRequiredPermissions()) {
            requestRequiredPermissions()
        }
    }

    override fun onResume() {
        super.onResume()
        registerReceiversSafely()
        updatePermissionBannerAndGuide()
        refreshActiveConnection()
        loadScanResults()
        mainHandler.post(pollRunnable)
    }

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(pollRunnable)
        unregisterReceiversSafely()
    }

    override fun onDestroy() {
        super.onDestroy()
        pingExecutor.shutdownNow()
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null
    }

    private fun bindViews() {
        bottomNav = findViewById(R.id.bottomNav)
        tabConnection = findViewById(R.id.tabConnection)
        tabNearby = findViewById(R.id.tabNearby)
        tabChannels = findViewById(R.id.tabChannels)
        tabGuide = findViewById(R.id.tabGuide)

        tvStatusPill = findViewById(R.id.tvStatusPill)
        layoutPermissionBanner = findViewById(R.id.layoutPermissionBanner)
        tvBannerTitle = findViewById(R.id.tvBannerTitle)
        tvBannerDesc = findViewById(R.id.tvBannerDesc)
        btnBannerAction = findViewById(R.id.btnBannerAction)

        tvActiveSsid = findViewById(R.id.tvActiveSsid)
        tvActiveBssid = findViewById(R.id.tvActiveBssid)
        tvActiveRssi = findViewById(R.id.tvActiveRssi)
        tvActiveQuality = findViewById(R.id.tvActiveQuality)
        pbActiveSignal = findViewById(R.id.pbActiveSignal)
        tvActivePercent = findViewById(R.id.tvActivePercent)
        switchDeadZoneBeep = findViewById(R.id.switchDeadZoneBeep)
        signalHistoryView = findViewById(R.id.signalHistoryView)
        tvDetailFreq = findViewById(R.id.tvDetailFreq)
        tvDetailSpeed = findViewById(R.id.tvDetailSpeed)
        tvDetailStandard = findViewById(R.id.tvDetailStandard)
        tvDetailSecurity = findViewById(R.id.tvDetailSecurity)
        tvDetailIp = findViewById(R.id.tvDetailIp)
        tvDetailGateway = findViewById(R.id.tvDetailGateway)
        tvPingResult = findViewById(R.id.tvPingResult)
        btnPingRouter = findViewById(R.id.btnPingRouter)

        tvScanSummary = findViewById(R.id.tvScanSummary)
        tvScanThrottleHint = findViewById(R.id.tvScanThrottleHint)
        btnScanNow = findViewById(R.id.btnScanNow)
        chipGroupBandFilter = findViewById(R.id.chipGroupBandFilter)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        rvNetworks = findViewById(R.id.rvNetworks)

        chipGroupChannelBand = findViewById(R.id.chipGroupChannelBand)
        tvGraphTitle = findViewById(R.id.tvGraphTitle)
        channelGraphView = findViewById(R.id.channelGraphView)
        tvChannelRecommendations = findViewById(R.id.tvChannelRecommendations)

        tvSystemChecklist = findViewById(R.id.tvSystemChecklist)
        btnOpenLocation = findViewById(R.id.btnOpenLocation)
        btnOpenWifi = findViewById(R.id.btnOpenWifi)
    }

    private fun setupRecycler() {
        rvNetworks.layoutManager = LinearLayoutManager(this)
        rvNetworks.adapter = adapter
    }

    private fun setupListeners() {
        bottomNav.setOnItemSelectedListener { item ->
            tabConnection.visibility = if (item.itemId == R.id.nav_connection) View.VISIBLE else View.GONE
            tabNearby.visibility = if (item.itemId == R.id.nav_nearby) View.VISIBLE else View.GONE
            tabChannels.visibility = if (item.itemId == R.id.nav_channels) View.VISIBLE else View.GONE
            tabGuide.visibility = if (item.itemId == R.id.nav_guide) View.VISIBLE else View.GONE

            if (item.itemId == R.id.nav_nearby) {
                loadScanResults()
            } else if (item.itemId == R.id.nav_channels) {
                updateChannelGraph()
            } else if (item.itemId == R.id.nav_guide) {
                updatePermissionBannerAndGuide()
            }
            true
        }

        btnScanNow.setOnClickListener { triggerWifiScan(showFeedback = true) }
        swipeRefresh.setOnRefreshListener { triggerWifiScan(showFeedback = false) }
        btnPingRouter.setOnClickListener { runGatewayPing() }

        btnOpenLocation.setOnClickListener {
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
        btnOpenWifi.setOnClickListener {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        }

        chipGroupBandFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: R.id.chipBandAll
            currentFilterBand = when (id) {
                R.id.chipBand24 -> WifiBand.GHZ_24
                R.id.chipBand5 -> WifiBand.GHZ_5
                R.id.chipBand6 -> WifiBand.GHZ_6
                else -> null
            }
            applyNetworkFilter()
        }

        chipGroupChannelBand.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: R.id.chipGraph24
            currentGraphBand = when (id) {
                R.id.chipGraph5 -> WifiBand.GHZ_5
                R.id.chipGraph6 -> WifiBand.GHZ_6
                else -> WifiBand.GHZ_24
            }
            updateChannelGraph()
        }
    }

    private fun requiredPermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        return list.toTypedArray()
    }

    private fun hasRequiredPermissions(): Boolean {
        val fineGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val nearbyGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return fineGranted && nearbyGranted
    }

    private fun requestRequiredPermissions() {
        permissionLauncher.launch(requiredPermissions())
    }

    private fun isLocationEnabled(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                locationManager.isLocationEnabled
            } else {
                locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun updatePermissionBannerAndGuide() {
        val permOk = hasRequiredPermissions()
        val locOk = isLocationEnabled()
        val wifiOk = wifiManager.isWifiEnabled

        when {
            !permOk -> {
                layoutPermissionBanner.visibility = View.VISIBLE
                tvBannerTitle.text = getString(R.string.permission_banner_title)
                tvBannerDesc.text = getString(R.string.permission_banner_desc)
                btnBannerAction.text = getString(R.string.btn_grant_permission)
                btnBannerAction.setOnClickListener { requestRequiredPermissions() }
            }
            !locOk -> {
                layoutPermissionBanner.visibility = View.VISIBLE
                tvBannerTitle.text = "Layanan Lokasi (GPS) Nonaktif"
                tvBannerDesc.text = "Aktifkan Lokasi agar nama Wi-Fi (SSID) dan daftar jaringan sekitar dapat terbaca."
                btnBannerAction.text = getString(R.string.btn_open_location)
                btnBannerAction.setOnClickListener {
                    startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            }
            else -> {
                layoutPermissionBanner.visibility = View.GONE
            }
        }

        val checkPerm = if (permOk) "[OK]" else "[BELUM]"
        val checkLoc = if (locOk) "[OK]" else "[MATI]"
        val checkWifi = if (wifiOk) "[OK]" else "[MATI]"
        tvSystemChecklist.text =
            "$checkPerm Izin Lokasi & Perangkat Sekitar\n" +
            "$checkLoc Layanan Lokasi (GPS)\n" +
            "$checkWifi Radio Wi-Fi Perangkat"
    }

    private fun registerReceiversSafely() {
        if (!isReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(
                    this,
                    scanReceiver,
                    IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                    ContextCompat.RECEIVER_EXPORTED
                )
                isReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
        if (!isNetworkCallbackRegistered) {
            try {
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
                connectivityManager.registerNetworkCallback(request, networkCallback)
                isNetworkCallbackRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    private fun unregisterReceiversSafely() {
        if (isReceiverRegistered) {
            try {
                unregisterReceiver(scanReceiver)
            } catch (_: Exception) {
            }
            isReceiverRegistered = false
        }
        if (isNetworkCallbackRegistered) {
            try {
                connectivityManager.unregisterNetworkCallback(networkCallback)
            } catch (_: Exception) {
            }
            isNetworkCallbackRegistered = false
        }
    }

    private fun refreshActiveConnection() {
        if (!wifiManager.isWifiEnabled) {
            tvStatusPill.text = "WIFI MATI"
            tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.signal_poor))
            showDisconnectedState("Wi-Fi sedang dimatikan")
            return
        }

        val info: WifiInfo? = liveWifiInfo ?: try {
            @Suppress("DEPRECATION")
            wifiManager.connectionInfo
        } catch (_: SecurityException) {
            null
        }

        val rssi = info?.rssi ?: -127
        val networkId = info?.networkId ?: -1
        val freq = info?.frequency ?: 0

        if (info == null || rssi <= -120 || (networkId == -1 && freq <= 0)) {
            tvStatusPill.text = "TERPUTUS"
            tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.signal_fair))
            showDisconnectedState("Belum terhubung ke jaringan Wi-Fi")
            return
        }

        tvStatusPill.text = "TERHUBUNG"
        tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.signal_excellent))

        val rawSsid = info.ssid?.removeSurrounding("\"").orEmpty()
        val displaySsid = when {
            rawSsid.isBlank() || rawSsid.equals("<unknown ssid>", ignoreCase = true) ->
                "Terhubung (Aktifkan Izin & Lokasi)"
            else -> rawSsid
        }
        val bssid = info.bssid ?: "-"
        val band = WifiUtils.frequencyToBand(freq)
        val channel = WifiUtils.frequencyToChannel(freq)
        val qualityLabel = WifiUtils.rssiQualityLabel(rssi)
        val percent = WifiUtils.rssiToPercent(rssi)
        val sigColor = ContextCompat.getColor(this, WifiUtils.rssiColorRes(rssi))

        tvActiveSsid.text = displaySsid
        tvActiveBssid.text = "BSSID: $bssid"
        tvActiveRssi.text = "$rssi dBm"
        tvActiveRssi.setTextColor(sigColor)
        tvActiveQuality.text = qualityLabel
        tvActiveQuality.setTextColor(sigColor)
        pbActiveSignal.progress = percent
        pbActiveSignal.progressTintList = ColorStateList.valueOf(sigColor)
        tvActivePercent.text = "$percent%"

        signalHistoryView.addReading(rssi)
        maybePlayDeadZoneBeep(rssi)

        val linkSpeed = info.linkSpeed
        val speedText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Rx ${info.rxLinkSpeedMbps} / Tx ${info.txLinkSpeedMbps} Mbps"
        } else {
            "$linkSpeed Mbps"
        }

        val stdText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WifiUtils.wifiStandardLabel(info.wifiStandard)
        } else {
            "Tersedia di Android 11+"
        }

        val secText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            WifiUtils.securityTypeLabel(info.currentSecurityType)
        } else {
            "Lihat di tab Sekitar"
        }

        val (deviceIp, gatewayIp) = readActiveIpv4Addresses()
        currentGatewayIp = gatewayIp

        tvDetailFreq.text = "Frekuensi / Kanal : $freq MHz (${band.label}, CH $channel)"
        tvDetailSpeed.text = "Link Speed        : $speedText"
        tvDetailStandard.text = "Standar Wi-Fi     : $stdText"
        tvDetailSecurity.text = "Keamanan          : $secText"
        tvDetailIp.text = "IP Perangkat      : ${deviceIp ?: "-"}"
        tvDetailGateway.text = "Gateway Router    : ${gatewayIp ?: "-"}"
    }

    private fun showDisconnectedState(title: String) {
        currentGatewayIp = null
        tvActiveSsid.text = title
        tvActiveBssid.text = "BSSID: -"
        tvActiveRssi.text = "-- dBm"
        tvActiveRssi.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
        tvActiveQuality.text = "Tidak Ada"
        tvActiveQuality.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        pbActiveSignal.progress = 0
        tvActivePercent.text = "0%"
        tvDetailFreq.text = "Frekuensi / Kanal : -"
        tvDetailSpeed.text = "Link Speed        : -"
        tvDetailStandard.text = "Standar Wi-Fi     : -"
        tvDetailSecurity.text = "Keamanan          : -"
        tvDetailIp.text = "IP Perangkat      : -"
        tvDetailGateway.text = "Gateway Router    : -"
    }

    private fun readActiveIpv4Addresses(): Pair<String?, String?> {
        return try {
            val activeNetwork = connectivityManager.activeNetwork ?: return Pair(null, null)
            val linkProps = connectivityManager.getLinkProperties(activeNetwork) ?: return Pair(null, null)
            val deviceIp = linkProps.linkAddresses
                .firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
                ?.address?.hostAddress
            val gatewayIp = linkProps.routes
                .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                ?.gateway?.hostAddress
            Pair(deviceIp, gatewayIp)
        } catch (_: Exception) {
            Pair(null, null)
        }
    }

    private fun maybePlayDeadZoneBeep(rssi: Int) {
        if (!switchDeadZoneBeep.isChecked) return
        val now = System.currentTimeMillis()
        val intervalMs = when {
            rssi >= -55 -> 700L
            rssi >= -68 -> 1100L
            else -> 1600L
        }
        if (now - lastBeepTimeMs < intervalMs) return
        lastBeepTimeMs = now
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
            }
            val tone = if (rssi >= -65) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_BEEP2
            toneGenerator?.startTone(tone, 60)
        } catch (_: Exception) {
        }
    }

    private fun triggerWifiScan(showFeedback: Boolean) {
        if (!hasRequiredPermissions()) {
            swipeRefresh.isRefreshing = false
            requestRequiredPermissions()
            return
        }
        if (!wifiManager.isWifiEnabled) {
            swipeRefresh.isRefreshing = false
            if (showFeedback) {
                Toast.makeText(this, "Aktifkan Wi-Fi terlebih dahulu", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val started = try {
            @Suppress("DEPRECATION")
            wifiManager.startScan()
        } catch (_: SecurityException) {
            false
        }

        if (!started) {
            swipeRefresh.isRefreshing = false
            tvScanThrottleHint.text = "Pemindaian baru dibatasi sistem Android (hemat baterai). Menampilkan data terakhir."
            loadScanResults()
        } else if (showFeedback) {
            tvScanThrottleHint.text = "Sedang memindai jaringan di sekitar..."
        }
    }

    private fun loadScanResults() {
        if (!hasRequiredPermissions()) {
            scannedNetworks = emptyList()
            applyNetworkFilter()
            updateChannelGraph()
            return
        }

        val rawResults: List<ScanResult> = try {
            wifiManager.scanResults ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        scannedNetworks = rawResults
            .map { result ->
                val ssid = WifiUtils.getSafeSsid(result)
                val band = WifiUtils.frequencyToBand(result.frequency)
                val channel = WifiUtils.frequencyToChannel(result.frequency)
                val widthMhz = WifiUtils.channelWidthToMhz(result.channelWidth)
                val (secLabel, secLevel) = WifiUtils.parseSecurity(result.capabilities.orEmpty())
                WifiNetworkItem(
                    ssid = ssid,
                    bssid = result.BSSID ?: "-",
                    rssiDbm = result.level,
                    frequencyMhz = result.frequency,
                    centerFreq0Mhz = result.centerFreq0,
                    channel = channel,
                    channelWidthMhz = widthMhz,
                    band = band,
                    securityLabel = secLabel,
                    securityLevel = secLevel,
                    rawCapabilities = result.capabilities.orEmpty()
                )
            }
            .sortedByDescending { it.rssiDbm }

        applyNetworkFilter()
        updateChannelGraph()
    }

    private fun applyNetworkFilter() {
        val filtered = if (currentFilterBand == null) {
            scannedNetworks
        } else {
            scannedNetworks.filter { it.band == currentFilterBand }
        }
        adapter.submitList(filtered)
        tvScanSummary.text = "${filtered.size} jaringan ditemukan"
    }

    private fun updateChannelGraph() {
        tvGraphTitle.text = "Grafik Kepadatan Kanal ${currentGraphBand.label}"
        channelGraphView.setData(scannedNetworks, currentGraphBand)

        val recs = WifiUtils.computeRecommendations(scannedNetworks, currentGraphBand)
        if (recs.isEmpty()) {
            tvChannelRecommendations.text = "Tidak ada data kanal untuk pita ini."
            return
        }
        val sb = StringBuilder()
        val top = recs.take(4)
        top.forEachIndexed { idx, rec ->
            val badge = if (idx == 0) "★ " else "  "
            sb.append("${badge}Kanal ${rec.channel.toString().padEnd(3)} | Skor ${rec.scoreOutOf10}/10 | Tumpuk: ${rec.overlapCount} AP\n")
        }
        if (currentGraphBand == WifiBand.GHZ_24) {
            sb.append("\nTips: Kanal 1, 6, dan 11 paling minim tumpang tindih.")
        }
        tvChannelRecommendations.text = sb.toString().trim()
    }

    private fun runGatewayPing() {
        val gateway = currentGatewayIp
        if (!WifiUtils.isValidIpv4(gateway)) {
            tvPingResult.text = "Gateway tidak tersedia (pastikan Wi-Fi terhubung)"
            return
        }
        btnPingRouter.isEnabled = false
        tvPingResult.text = "Menguji ping ke $gateway..."

        pingExecutor.execute {
            val resultText = measureLocalPing(gateway!!)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    tvPingResult.text = resultText
                    btnPingRouter.isEnabled = true
                }
            }
        }
    }

    private fun measureLocalPing(ip: String): String {
        var process: Process? = null
        try {
            process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", ip)
                .redirectErrorStream(true)
                .start()
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                output.append(line).append("\n")
            }
            val exitCode = process.waitFor()
            val timeMatch = Regex("time=([0-9.]+)\\s*ms").find(output.toString())
            if (exitCode == 0 && timeMatch != null) {
                val ms = timeMatch.groupValues[1]
                return "$ip merespons dalam $ms ms"
            }
        } catch (_: Exception) {
        } finally {
            try {
                process?.destroy()
            } catch (_: Exception) {
            }
        }

        // Fallback TCP/ICMP reachability
        return try {
            val start = System.nanoTime()
            val reachable = InetAddress.getByName(ip).isReachable(1200)
            val elapsedMs = (System.nanoTime() - start) / 1_000_000.0
            if (reachable) {
                String.format("%s merespons (~%.1f ms)", ip, elapsedMs)
            } else {
                "$ip tidak merespons (mungkin diblokir router)"
            }
        } catch (_: Exception) {
            "Gagal menguji koneksi ke $ip"
        }
    }
}
