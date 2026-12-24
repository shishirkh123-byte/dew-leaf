package com.example.network

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class ProxyRegion(val label: String, val countryCode: String) {
    AUTO("Auto", ""),
    US("USA", "US"),
    UK("UK", "GB"),
    DE("Germany", "DE"),
    SG("Singapore", "SG")
}

enum class ProxyStatus {
    OFF,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class ProxyState(
    val status: ProxyStatus = ProxyStatus.OFF,
    val selectedRegion: ProxyRegion = ProxyRegion.AUTO,
    val activeProxyRule: String = "",
    val activeDisplayHost: String = "",
    val latencyMs: Int = 0,
    val isCustom: Boolean = false,
    val isSupported: Boolean = true,
    val statusMessage: String = "Direct connection"
)

data class ProxyCandidate(
    val scheme: String,
    val host: String,
    val port: Int,
    val latencyMs: Int = 0
) {
    val rule: String get() = "$scheme://$host:$port"
    val display: String get() = "$host:$port"
}

class BrowserProxyManager(private val appContext: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()

    private val supported: Boolean
        get() = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }
            .getOrDefault(false)

    private val _state = MutableStateFlow(
        ProxyState(isSupported = supported)
    )
    val state: StateFlow<ProxyState> = _state.asStateFlow()

    fun selectRegion(region: ProxyRegion) {
        _state.value = _state.value.copy(selectedRegion = region)
    }

    suspend fun connectRegion(region: ProxyRegion = _state.value.selectedRegion): Result<ProxyCandidate> {
        if (!supported) {
            val msg = "Update Android System WebView to enable in-app proxy routing"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                selectedRegion = region,
                isSupported = false,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            status = ProxyStatus.CONNECTING,
            selectedRegion = region,
            isCustom = false,
            statusMessage = "Finding fast ${region.label} proxy…"
        )

        val candidates = withContext(Dispatchers.IO) {
            fetchPublicProxyCandidates(region)
        }
        if (candidates.isEmpty()) {
            val msg = "Could not load free ${region.label} proxy list. Check internet or enter a custom proxy."
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                activeProxyRule = "",
                activeDisplayHost = "",
                latencyMs = 0,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            statusMessage = "Testing ${candidates.size} ${region.label} servers…"
        )

        val fastest = withContext(Dispatchers.IO) {
            probeFastestReachable(candidates)
        }
        if (fastest == null) {
            val msg = "No free ${region.label} proxy responded. Try another region, custom proxy, or System VPN."
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                activeProxyRule = "",
                activeDisplayHost = "",
                latencyMs = 0,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        val applied = applyProxyRule(fastest.rule)
        if (!applied) {
            val msg = "WebView rejected proxy rule"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                activeProxyRule = "",
                activeDisplayHost = "",
                latencyMs = 0,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            status = ProxyStatus.CONNECTED,
            selectedRegion = region,
            activeProxyRule = fastest.rule,
            activeDisplayHost = fastest.display,
            latencyMs = fastest.latencyMs,
            isCustom = false,
            statusMessage = "${region.label} · ${fastest.display} (${fastest.latencyMs}ms)"
        )
        return Result.success(fastest)
    }

    suspend fun connectCustomProxy(rawInput: String): Result<ProxyCandidate> {
        if (!supported) {
            val msg = "Update Android System WebView to enable in-app proxy routing"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                isSupported = false,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        val parsed = parseCustomProxy(rawInput)
        if (parsed == null) {
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                statusMessage = "Invalid format. Use host:port or socks5://host:port"
            )
            return Result.failure(
                IllegalArgumentException("Use host:port or socks5://host:port")
            )
        }

        _state.value = _state.value.copy(
            status = ProxyStatus.CONNECTING,
            statusMessage = "Testing ${parsed.display}…"
        )

        val measured = withContext(Dispatchers.IO) {
            tcpLatencyCheck(parsed, timeoutMs = 3000)
        }
        if (measured == null) {
            val msg = "Proxy ${parsed.display} did not respond"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        val applied = applyProxyRule(measured.rule)
        if (!applied) {
            val msg = "WebView rejected custom proxy rule"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            status = ProxyStatus.CONNECTED,
            activeProxyRule = measured.rule,
            activeDisplayHost = measured.display,
            latencyMs = measured.latencyMs,
            isCustom = true,
            statusMessage = "Custom · ${measured.display} (${measured.latencyMs}ms)"
        )
        return Result.success(measured)
    }

    suspend fun disconnect() {
        if (supported) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    runCatching {
                        ProxyController.getInstance().clearProxyOverride(
                            ContextCompat.getMainExecutor(appContext)
                        ) {
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
            }
        }
        _state.value = _state.value.copy(
            status = ProxyStatus.OFF,
            activeProxyRule = "",
            activeDisplayHost = "",
            latencyMs = 0,
            isCustom = false,
            statusMessage = "Direct connection"
        )
    }

    private suspend fun applyProxyRule(rule: String): Boolean {
        return withContext(Dispatchers.Main) {
            runCatching {
                suspendCancellableCoroutine { cont ->
                    val config = ProxyConfig.Builder()
                        .addProxyRule(rule)
                        .addDirect()
                        .addBypassRule("localhost")
                        .addBypassRule("127.0.0.1")
                        .addBypassRule("<local>")
                        .build()
                    ProxyController.getInstance().setProxyOverride(
                        config,
                        ContextCompat.getMainExecutor(appContext)
                    ) {
                        if (cont.isActive) cont.resume(true)
                    }
                }
            }.getOrDefault(false)
        }
    }

    private fun fetchPublicProxyCandidates(region: ProxyRegion): List<ProxyCandidate> {
        val results = LinkedHashMap<String, ProxyCandidate>()
        val countryParam = if (region.countryCode.isNotBlank()) "&country=${region.countryCode}" else ""

        // Source 1: ProxyScrape public API (SSL HTTP proxies first)
        val psUrls = listOf(
            "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=4500&ssl=yes&anonymity=elite,anonymous$countryParam",
            "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=4500$countryParam"
        )
        for (url in psUrls) {
            if (results.size >= 16) break
            runCatching {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        body.lineSequence().forEach { rawLine ->
                            val parsed = parseCustomProxy(rawLine.trim())
                            if (parsed != null && results.size < 18) {
                                results.putIfAbsent(parsed.display, parsed)
                            }
                        }
                    }
                }
            }
        }

        // Source 2: GeoNode public API fallback
        if (results.size < 8) {
            val geoCountry = if (region.countryCode.isNotBlank()) "&country=${region.countryCode}" else ""
            val geoUrl = "https://proxylist.geonode.com/api/proxy-list?limit=20&page=1&sort_by=lastChecked&sort_type=desc&protocols=http,https$geoCountry"
            runCatching {
                val req = Request.Builder().url(geoUrl).build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val data = json.optJSONArray("data")
                        if (data != null) {
                            for (i in 0 until data.length()) {
                                if (results.size >= 20) break
                                val obj = data.optJSONObject(i) ?: continue
                                val ip = obj.optString("ip").trim()
                                val port = obj.optString("port").trim().toIntOrNull() ?: continue
                                val parsed = parseCustomProxy("$ip:$port") ?: continue
                                results.putIfAbsent(parsed.display, parsed)
                            }
                        }
                    }
                }
            }
        }

        return results.values.toList().take(18)
    }

    private suspend fun probeFastestReachable(candidates: List<ProxyCandidate>): ProxyCandidate? =
        coroutineScope {
            val checks = candidates.map { candidate ->
                async(Dispatchers.IO) {
                    tcpLatencyCheck(candidate, timeoutMs = 2200)
                }
            }
            checks.awaitAll()
                .filterNotNull()
                .minByOrNull { it.latencyMs }
        }

    private fun tcpLatencyCheck(candidate: ProxyCandidate, timeoutMs: Int): ProxyCandidate? {
        return runCatching {
            val start = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(candidate.host, candidate.port), timeoutMs)
            }
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
            candidate.copy(latencyMs = elapsedMs)
        }.getOrNull()
    }

    companion object {
        private val HOST_REGEX = Regex("^[a-zA-Z0-9._-]+$")

        fun parseCustomProxy(rawInput: String): ProxyCandidate? {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) return null

            val scheme: String
            val hostPort: String
            when {
                trimmed.startsWith("socks5://", ignoreCase = true) -> {
                    scheme = "socks5"
                    hostPort = trimmed.substringAfter("://")
                }
                trimmed.startsWith("https://", ignoreCase = true) -> {
                    scheme = "https"
                    hostPort = trimmed.substringAfter("://")
                }
                trimmed.startsWith("http://", ignoreCase = true) -> {
                    scheme = "http"
                    hostPort = trimmed.substringAfter("://")
                }
                trimmed.contains("://") -> return null
                else -> {
                    scheme = "http"
                    hostPort = trimmed
                }
            }

            val cleanHostPort = hostPort.substringBefore("/")
            val colonIdx = cleanHostPort.lastIndexOf(':')
            if (colonIdx <= 0 || colonIdx == cleanHostPort.lastIndex) return null

            val host = cleanHostPort.substring(0, colonIdx).trim()
            val port = cleanHostPort.substring(colonIdx + 1).trim().toIntOrNull() ?: return null
            if (host.isBlank() || !HOST_REGEX.matches(host) || port !in 1..65535) return null
            return ProxyCandidate(scheme = scheme, host = host, port = port)
        }

        fun openSystemVpnSettings(context: Context): Boolean {
            val launchedVpn = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_VPN_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
                true
            }.getOrDefault(false)
            if (launchedVpn) return true
            return runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
                true
            }.getOrDefault(false)
        }
    }
}
