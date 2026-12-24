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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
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
    val exitIp: String = "",
    val exitCountry: String = "",
    val exitCountryCode: String = "",
    val latencyMs: Int = 0,
    val isCustom: Boolean = false,
    val isSupported: Boolean = true,
    val statusMessage: String = "Direct connection"
)

data class ProxyCandidate(
    val scheme: String,
    val host: String,
    val port: Int,
    val latencyMs: Int = 0,
    val exitIp: String = "",
    val exitCountry: String = "",
    val exitCountryCode: String = ""
) {
    val rule: String get() = "$scheme://$host:$port"
    val display: String get() = "$host:$port"
}

class BrowserProxyManager(private val appContext: Context) {

    private val directClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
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
            exitIp = "",
            exitCountry = "",
            exitCountryCode = "",
            statusMessage = "Finding verified ${region.label} proxy…"
        )

        val directIp = withContext(Dispatchers.IO) { fetchDirectPublicIp() }
        val candidates = withContext(Dispatchers.IO) { fetchPublicProxyCandidates(region) }
        if (candidates.isEmpty()) {
            val msg = "Could not load free ${region.label} proxy list. Check internet or try Custom proxy."
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                activeProxyRule = "",
                activeDisplayHost = "",
                exitIp = "",
                exitCountry = "",
                exitCountryCode = "",
                latencyMs = 0,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        _state.value = _state.value.copy(
            statusMessage = "Verifying HTTPS tunnel (${candidates.size} ${region.label} servers)…"
        )

        val verified = withContext(Dispatchers.IO) {
            verifyBestHttpsProxy(candidates, directIp, region)
        }
        if (verified == null) {
            val msg = "No free ${region.label} proxy passed real HTTPS check. Try Auto, another region, Custom proxy, or System VPN."
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                activeProxyRule = "",
                activeDisplayHost = "",
                exitIp = "",
                exitCountry = "",
                exitCountryCode = "",
                latencyMs = 0,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        val applied = applyStrictProxyRule(verified.rule)
        if (!applied) {
            val msg = "WebView rejected proxy rule"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                activeProxyRule = "",
                activeDisplayHost = "",
                exitIp = "",
                exitCountry = "",
                exitCountryCode = "",
                latencyMs = 0,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        val countryBadge = verified.exitCountryCode.ifBlank { verified.exitCountry.ifBlank { region.label } }
        val ipLabel = verified.exitIp.ifBlank { verified.display }
        _state.value = _state.value.copy(
            status = ProxyStatus.CONNECTED,
            selectedRegion = region,
            activeProxyRule = verified.rule,
            activeDisplayHost = verified.display,
            exitIp = verified.exitIp,
            exitCountry = verified.exitCountry,
            exitCountryCode = verified.exitCountryCode,
            latencyMs = verified.latencyMs,
            isCustom = false,
            statusMessage = "Verified $countryBadge · $ipLabel (${verified.latencyMs}ms)"
        )
        return Result.success(verified)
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
            statusMessage = "Verifying HTTPS through ${parsed.display}…"
        )

        val directIp = withContext(Dispatchers.IO) { fetchDirectPublicIp() }
        val verified = withContext(Dispatchers.IO) {
            verifyCandidateHttpsTunnel(parsed, directIp, timeoutMs = 5000)
        }
        if (verified == null) {
            val msg = "Proxy ${parsed.display} failed HTTPS tunnel check (offline or HTTP-only)"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        val applied = applyStrictProxyRule(verified.rule)
        if (!applied) {
            val msg = "WebView rejected custom proxy rule"
            _state.value = _state.value.copy(
                status = ProxyStatus.ERROR,
                statusMessage = msg
            )
            return Result.failure(IllegalStateException(msg))
        }

        val countryBadge = verified.exitCountryCode.ifBlank { "Custom" }
        val ipLabel = verified.exitIp.ifBlank { verified.display }
        _state.value = _state.value.copy(
            status = ProxyStatus.CONNECTED,
            activeProxyRule = verified.rule,
            activeDisplayHost = verified.display,
            exitIp = verified.exitIp,
            exitCountry = verified.exitCountry,
            exitCountryCode = verified.exitCountryCode,
            latencyMs = verified.latencyMs,
            isCustom = true,
            statusMessage = "Verified $countryBadge · $ipLabel (${verified.latencyMs}ms)"
        )
        return Result.success(verified)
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
            exitIp = "",
            exitCountry = "",
            exitCountryCode = "",
            latencyMs = 0,
            isCustom = false,
            statusMessage = "Direct connection"
        )
    }

    /**
     * Strictly routes WebView HTTP/HTTPS traffic through [rule] with NO `.addDirect()` fallback,
     * preventing silent IP leaks back to the user's ISP (especially IPv6).
     */
    private suspend fun applyStrictProxyRule(rule: String): Boolean {
        return withContext(Dispatchers.Main) {
            runCatching {
                suspendCancellableCoroutine { cont ->
                    val config = ProxyConfig.Builder()
                        .addProxyRule(rule)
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

    private fun fetchDirectPublicIp(): String {
        return runCatching {
            val req = Request.Builder().url("https://get.geojs.io/v1/ip/geo.json").build()
            directClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                JSONObject(resp.body?.string().orEmpty()).optString("ip").trim()
            }
        }.getOrDefault("")
    }

    private fun fetchPublicProxyCandidates(region: ProxyRegion): List<ProxyCandidate> {
        val results = LinkedHashMap<String, ProxyCandidate>()
        val countryParam = if (region.countryCode.isNotBlank()) "&country=${region.countryCode}" else ""

        // Source 1: Balanced mix — up to 14 SOCKS5 + up to 14 SSL HTTP proxies from ProxyScrape
        // (SOCKS5 resolves DNS remotely inside Chromium; SSL HTTP handles HTTPS CONNECT reliably)
        val psUrls = listOf(
            "socks5" to "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks5&timeout=4500$countryParam",
            "http" to "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=4500&ssl=yes&anonymity=elite,anonymous$countryParam"
        )
        for ((scheme, url) in psUrls) {
            var addedForScheme = 0
            runCatching {
                val req = Request.Builder().url(url).build()
                directClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        for (rawLine in body.lineSequence()) {
                            if (addedForScheme >= 14) break
                            val clean = rawLine.trim()
                            val candidate = parseCustomProxy("$scheme://$clean") ?: continue
                            if (results.putIfAbsent(candidate.rule, candidate) == null) {
                                addedForScheme++
                            }
                        }
                    }
                }
            }
        }

        // Source 2: GeoNode public API fallback (both socks5 and http/https)
        if (results.size < 14) {
            val geoCountry = if (region.countryCode.isNotBlank()) "&country=${region.countryCode}" else ""
            val geoUrl = "https://proxylist.geonode.com/api/proxy-list?limit=30&page=1&sort_by=lastChecked&sort_type=desc&protocols=socks5,https,http$geoCountry"
            runCatching {
                val req = Request.Builder().url(geoUrl).build()
                directClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val data = json.optJSONArray("data")
                        if (data != null) {
                            for (i in 0 until data.length()) {
                                if (results.size >= 28) break
                                val obj = data.optJSONObject(i) ?: continue
                                val ip = obj.optString("ip").trim()
                                val port = obj.optString("port").trim().toIntOrNull() ?: continue
                                val protocols = obj.optJSONArray("protocols")
                                val firstProto = protocols?.optString(0)?.lowercase().orEmpty()
                                val scheme = if (firstProto.contains("socks5")) "socks5" else "http"
                                val parsed = parseCustomProxy("$scheme://$ip:$port") ?: continue
                                results.putIfAbsent(parsed.rule, parsed)
                            }
                        }
                    }
                }
            }
        }

        return results.values.toList().take(28)
    }

    private suspend fun verifyBestHttpsProxy(
        candidates: List<ProxyCandidate>,
        directIp: String,
        requestedRegion: ProxyRegion
    ): ProxyCandidate? = coroutineScope {
        val semaphore = Semaphore(12)
        val checks = candidates.map { candidate ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    verifyCandidateHttpsTunnel(candidate, directIp, timeoutMs = 4000)
                }
            }
        }
        val verified = checks.awaitAll().filterNotNull()
        if (verified.isEmpty()) return@coroutineScope null

        if (requestedRegion.countryCode.isNotBlank()) {
            val matching = verified.filter {
                it.exitCountryCode.equals(requestedRegion.countryCode, ignoreCase = true)
            }
            if (matching.isNotEmpty()) {
                return@coroutineScope matching.minByOrNull { it.latencyMs }
            }
            // Do not silently claim e.g. USA if the proxy exited elsewhere; return null so UI stays honest.
            return@coroutineScope null
        }

        verified.minByOrNull { it.latencyMs }
    }

    private fun verifyCandidateHttpsTunnel(
        candidate: ProxyCandidate,
        directIp: String,
        timeoutMs: Int
    ): ProxyCandidate? {
        val proxyType = if (candidate.scheme == "socks5") Proxy.Type.SOCKS else Proxy.Type.HTTP
        val proxy = Proxy(proxyType, InetSocketAddress(candidate.host, candidate.port))
        val client = OkHttpClient.Builder()
            .proxy(proxy)
            .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout((timeoutMs + 1500).toLong(), TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()

        // Try GeoJS first (returns real IP + country over HTTPS) then ipwho.is fallback
        val endpoints = listOf(
            "https://get.geojs.io/v1/ip/geo.json",
            "https://ipwho.is/"
        )

        for (endpoint in endpoints) {
            val result = runCatching {
                val start = System.nanoTime()
                val req = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    if (endpoint.contains("ipwho.is") && json.has("success") && !json.optBoolean("success", true)) {
                        return@use null
                    }
                    val exitIp = json.optString("ip").trim()
                    if (exitIp.isBlank()) return@use null
                    // Reject transparent proxies that still leak the user's real direct IP
                    if (directIp.isNotBlank() && exitIp.equals(directIp, ignoreCase = true)) {
                        return@use null
                    }
                    val countryCode = json.optString("country_code").trim()
                    val countryName = json.optString("country").trim()
                    val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
                    candidate.copy(
                        latencyMs = elapsedMs,
                        exitIp = exitIp,
                        exitCountry = countryName,
                        exitCountryCode = countryCode
                    )
                }
            }.getOrNull()
            if (result != null) return result
        }
        return null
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
