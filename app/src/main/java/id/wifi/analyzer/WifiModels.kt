package id.wifi.analyzer

import android.net.wifi.ScanResult
import android.os.Build
import kotlin.math.abs

enum class WifiBand(val label: String) {
    GHZ_24("2.4 GHz"),
    GHZ_5("5 GHz"),
    GHZ_6("6 GHz"),
    UNKNOWN("Lainnya")
}

enum class SecurityLevel(val label: String, val colorRes: Int) {
    OPEN("Terbuka • Rentan", R.color.sec_open),
    WEAK("WEP/TKIP • Lemah", R.color.sec_weak),
    WPA2("WPA2 • Aman", R.color.sec_standard),
    WPA3("WPA3 • Kuat", R.color.sec_strong),
    OWE("OWE • Terenkripsi", R.color.sec_standard),
    ENTERPRISE("Enterprise (EAP)", R.color.sec_standard)
}

data class WifiNetworkItem(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val centerFreq0Mhz: Int,
    val channel: Int,
    val channelWidthMhz: Int,
    val band: WifiBand,
    val securityLabel: String,
    val securityLevel: SecurityLevel,
    val rawCapabilities: String
)

data class ChannelRecommendation(
    val channel: Int,
    val scoreOutOf10: Int,
    val overlapCount: Int
)

object WifiUtils {

    private val IPV4_REGEX = Regex(
        "^(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}$"
    )

    fun isValidIpv4(ip: String?): Boolean {
        if (ip.isNullOrBlank()) return false
        return IPV4_REGEX.matches(ip.trim())
    }

    fun frequencyToBand(freqMhz: Int): WifiBand {
        return when (freqMhz) {
            in 2400..2500 -> WifiBand.GHZ_24
            in 4900..5900 -> WifiBand.GHZ_5
            in 5925..7125 -> WifiBand.GHZ_6
            else -> WifiBand.UNKNOWN
        }
    }

    fun frequencyToChannel(freqMhz: Int): Int {
        return when {
            freqMhz == 2484 -> 14
            freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
            freqMhz in 4910..4980 -> (freqMhz - 4000) / 5
            freqMhz in 5170..5885 -> (freqMhz - 5000) / 5
            freqMhz == 5935 -> 2
            freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
            else -> 0
        }
    }

    fun channelWidthToMhz(channelWidthCode: Int): Int {
        return when (channelWidthCode) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ -> 160
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            5 -> 320 // CHANNEL_WIDTH_320MHZ (API 33+)
            else -> 20
        }
    }

    fun getSafeSsid(result: ScanResult): String {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            result.wifiSsid?.toString().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            result.SSID.orEmpty()
        }
        val cleaned = raw.removeSurrounding("\"").trim()
        return if (cleaned.isEmpty()) "(Jaringan Tersembunyi)" else cleaned
    }

    fun parseSecurity(capabilities: String): Pair<String, SecurityLevel> {
        val upper = capabilities.uppercase()
        return when {
            upper.contains("EAP") || upper.contains("IEEE8021X") -> {
                val label = if (upper.contains("SUITE_B") || upper.contains("WPA3")) "WPA3-EAP" else "WPA2-EAP"
                label to SecurityLevel.ENTERPRISE
            }
            upper.contains("SAE") -> {
                val label = if (upper.contains("PSK")) "WPA2/WPA3" else "WPA3"
                label to SecurityLevel.WPA3
            }
            upper.contains("OWE") -> "OWE" to SecurityLevel.OWE
            upper.contains("WEP") -> "WEP" to SecurityLevel.WEAK
            upper.contains("WPA2") || upper.contains("RSN") -> {
                if (upper.contains("TKIP") && !upper.contains("CCMP")) {
                    "WPA2-TKIP" to SecurityLevel.WEAK
                } else {
                    "WPA2" to SecurityLevel.WPA2
                }
            }
            upper.contains("WPA-") || upper.contains("[WPA]") -> "WPA (Lama)" to SecurityLevel.WEAK
            else -> "Terbuka" to SecurityLevel.OPEN
        }
    }

    fun wifiStandardLabel(standard: Int): String {
        return when (standard) {
            1 -> "Wi-Fi 1/2/3 (Legacy)"
            4 -> "Wi-Fi 4 (802.11n)"
            5 -> "Wi-Fi 5 (802.11ac)"
            6 -> "Wi-Fi 6 (802.11ax)"
            7 -> "Wi-Fi Direct (802.11ad)"
            8 -> "Wi-Fi 7 (802.11be)"
            else -> "Standar tidak diketahui"
        }
    }

    fun securityTypeLabel(secType: Int): String {
        return when (secType) {
            0 -> "Terbuka (Tanpa Sandi)"
            1 -> "WEP (Lemah)"
            2 -> "WPA/WPA2-PSK"
            3 -> "Enterprise (EAP)"
            4 -> "WPA3-SAE (Kuat)"
            5 -> "WPA3-EAP 192-bit"
            6 -> "OWE (Enhanced Open)"
            7 -> "WAPI-PSK"
            8 -> "WAPI-CERT"
            9 -> "WPA3-Enterprise"
            else -> "Tidak diketahui"
        }
    }

    fun rssiToPercent(rssiDbm: Int): Int {
        val clamped = rssiDbm.coerceIn(-95, -30)
        return (((clamped + 95).toFloat() / 65f) * 100f).toInt().coerceIn(0, 100)
    }

    fun rssiQualityLabel(rssiDbm: Int): String {
        return when {
            rssiDbm >= -50 -> "Sangat Kuat"
            rssiDbm >= -60 -> "Kuat"
            rssiDbm >= -70 -> "Cukup"
            rssiDbm >= -80 -> "Lemah"
            else -> "Sangat Lemah"
        }
    }

    fun rssiColorRes(rssiDbm: Int): Int {
        return when {
            rssiDbm >= -50 -> R.color.signal_excellent
            rssiDbm >= -60 -> R.color.signal_good
            rssiDbm >= -70 -> R.color.signal_fair
            rssiDbm >= -80 -> R.color.signal_weak
            else -> R.color.signal_poor
        }
    }

    fun computeRecommendations(
        networks: List<WifiNetworkItem>,
        band: WifiBand
    ): List<ChannelRecommendation> {
        val bandNetworks = networks.filter { it.band == band && it.channel > 0 }
        val candidates = when (band) {
            WifiBand.GHZ_24 -> listOf(1, 6, 11)
            WifiBand.GHZ_5 -> listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)
            WifiBand.GHZ_6 -> listOf(5, 21, 37, 53, 69, 85)
            WifiBand.UNKNOWN -> emptyList()
        }

        val results = candidates.map { targetCh ->
            var penalty = 0f
            var overlaps = 0
            for (ap in bandNetworks) {
                val radius = when (band) {
                    WifiBand.GHZ_24 -> if (ap.channelWidthMhz >= 40) 6f else 4.2f
                    WifiBand.GHZ_5 -> (ap.channelWidthMhz / 10f).coerceAtLeast(2f)
                    WifiBand.GHZ_6 -> (ap.channelWidthMhz / 10f).coerceAtLeast(4f)
                    WifiBand.UNKNOWN -> 2f
                }
                val dist = abs(ap.channel - targetCh).toFloat()
                if (dist < radius) {
                    overlaps++
                    val strengthFactor = (ap.rssiDbm + 100).coerceIn(5, 70) / 70f
                    val overlapFactor = 1f - (dist / radius)
                    penalty += strengthFactor * overlapFactor * 2.4f
                }
            }
            val score = (10f - penalty).toInt().coerceIn(1, 10)
            ChannelRecommendation(targetCh, score, overlaps)
        }

        return results.sortedWith(compareByDescending<ChannelRecommendation> { it.scoreOutOf10 }.thenBy { it.overlapCount })
    }
}
