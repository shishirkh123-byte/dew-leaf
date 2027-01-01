package com.example.download

import android.app.DownloadManager
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebSettings
import androidx.core.content.FileProvider
import com.example.data.local.BrowserRepository
import com.example.data.local.DownloadRecordEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.ConnectionPool
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class DownloadStatus {
    PROBING,
    DOWNLOADING,
    MERGING,
    PAUSED,
    COMPLETED,
    FAILED
}

enum class DownloadOpenResult {
    OPENED,
    APK_OPENED_FILES,
    OPENED_FOLDER,
    FAILED
}

data class ActiveDownloadItem(
    val id: String,
    val filename: String,
    val url: String,
    val mimeType: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val chunkProgress: List<Float> = List(8) { 0f },
    val speedBytesPerSec: Long = 0L,
    val isMultiThreaded: Boolean = true,
    val status: DownloadStatus = DownloadStatus.PROBING,
    val localUri: String? = null,
    val errorMessage: String? = null
)

private class WebViewCookieJar : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        runCatching {
            val cm = CookieManager.getInstance()
            val urlStr = url.toString()
            cookies.forEach { cookie ->
                cm.setCookie(urlStr, cookie.toString())
            }
            cm.flush()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        return runCatching {
            val rawCookie = CookieManager.getInstance().getCookie(url.toString()) ?: return emptyList()
            rawCookie.split(";").mapNotNull { part ->
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val name = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    Cookie.Builder()
                        .name(name)
                        .value(value)
                        .domain(url.host)
                        .build()
                } else null
            }
        }.getOrDefault(emptyList())
    }
}

private class CachedIpv4FirstDns(
    private val ttlMs: Long = 10 * 60 * 1000L
) : Dns {
    private data class Entry(val addresses: List<InetAddress>, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    override fun lookup(hostname: String): List<InetAddress> {
        val now = System.currentTimeMillis()
        val cached = cache[hostname]
        if (cached != null && now < cached.expiresAtMs && cached.addresses.isNotEmpty()) {
            return cached.addresses
        }
        return try {
            val resolved = InetAddress.getAllByName(hostname)
                .sortedBy { if (it is Inet4Address) 0 else 1 }
            if (resolved.isNotEmpty()) {
                cache[hostname] = Entry(resolved, now + ttlMs)
                resolved
            } else {
                cached?.addresses ?: throw UnknownHostException("Empty DNS result for $hostname")
            }
        } catch (e: UnknownHostException) {
            // Serve last-known IP during brief mobile/background DNS hiccups rather than failing mid-download.
            cached?.addresses?.takeIf { it.isNotEmpty() } ?: throw e
        }
    }
}

class MultiChunkDownloader(
    private val context: Context,
    private val repository: BrowserRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val defaultBrowserUa: String by lazy {
        runCatching { WebSettings.getDefaultUserAgent(context) }
            .getOrDefault("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
    }

    // Force HTTP/1.1 for parallel Range chunks so OkHttp opens genuinely separate TCP sockets
    // instead of multiplexing all 8 chunks over a single throttled HTTP/2 connection.
    private val client = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar())
        .dns(CachedIpv4FirstDns())
        .protocols(listOf(Protocol.HTTP_1_1))
        .dispatcher(Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        })
        .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _activeDownloads = MutableStateFlow<List<ActiveDownloadItem>>(emptyList())
    val activeDownloads: StateFlow<List<ActiveDownloadItem>> = _activeDownloads.asStateFlow()

    private val jobs = mutableMapOf<String, Job>()
    private val requestMetaById = mutableMapOf<String, Pair<String?, String?>>()

    init {
        hydratePersistedDownloads()
    }

    private fun hydratePersistedDownloads() {
        scope.launch {
            runCatching {
                val persisted = repository.downloads.first()
                if (persisted.isNotEmpty()) {
                    val mapped = persisted.map { rec ->
                        val parsedStatus = runCatching { DownloadStatus.valueOf(rec.status) }
                            .getOrDefault(DownloadStatus.COMPLETED)
                        val isComplete = parsedStatus == DownloadStatus.COMPLETED
                        val restoredStatus = if (
                            parsedStatus == DownloadStatus.DOWNLOADING ||
                            parsedStatus == DownloadStatus.PROBING ||
                            parsedStatus == DownloadStatus.MERGING
                        ) {
                            DownloadStatus.PAUSED
                        } else {
                            parsedStatus
                        }
                        val restoredChunks = if (isComplete) {
                            List(8) { 1f }
                        } else {
                            computeSavedChunkProgress(rec.id, rec.totalBytes)
                        }
                        val restoredBytes = if (isComplete && rec.downloadedBytes <= 0L && rec.totalBytes > 0L) {
                            rec.totalBytes
                        } else if (!isComplete && rec.totalBytes > 0L) {
                            val diskBytes = computeSavedDiskBytes(rec.id)
                            maxOf(rec.downloadedBytes, diskBytes).coerceAtMost(rec.totalBytes)
                        } else {
                            rec.downloadedBytes
                        }
                        ActiveDownloadItem(
                            id = rec.id,
                            filename = rec.filename,
                            url = rec.url,
                            mimeType = rec.mimeType,
                            totalBytes = rec.totalBytes,
                            downloadedBytes = restoredBytes,
                            chunkProgress = restoredChunks,
                            speedBytesPerSec = 0L,
                            isMultiThreaded = true,
                            status = restoredStatus,
                            localUri = rec.localUri
                        )
                    }
                    _activeDownloads.update { existing ->
                        val existingIds = existing.map { it.id }.toSet()
                        existing + mapped.filterNot { it.id in existingIds }
                    }
                }
            }
        }
    }

    fun startDownload(
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null,
        userAgent: String? = null,
        refererUrl: String? = null,
        overrideFilename: String? = null
    ): ActiveDownloadItem {
        val guessedMime = mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: guessMimeFromUrl(url)
        val guessedName = sanitizeFilename(
            overrideFilename?.takeIf { it.isNotBlank() }
                ?: URLUtil.guessFileName(url, contentDisposition, guessedMime)
        )
        val id = UUID.randomUUID().toString()
        val effectiveUa = userAgent?.takeIf { it.isNotBlank() } ?: defaultBrowserUa
        requestMetaById[id] = effectiveUa to refererUrl

        val item = ActiveDownloadItem(
            id = id,
            filename = guessedName,
            url = url,
            mimeType = guessedMime,
            totalBytes = 0L,
            downloadedBytes = 0L,
            status = DownloadStatus.PROBING
        )

        _activeDownloads.update { listOf(item) + it }
        persistItemAsync(item)
        DownloadForegroundService.startOrSync(context)
        launchDownloadJob(item, effectiveUa, refererUrl, lockFilename = !overrideFilename.isNullOrBlank())
        return item
    }

    fun pauseDownload(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
        var updatedItem: ActiveDownloadItem? = null
        _activeDownloads.update { list ->
            list.map {
                if (it.id == id && (it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PROBING || it.status == DownloadStatus.MERGING)) {
                    it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L).also { paused ->
                        updatedItem = paused
                    }
                } else it
            }
        }
        updatedItem?.let { persistItemAsync(it) }
    }

    fun pauseAllActive() {
        val activeIds = _activeDownloads.value
            .filter {
                it.status == DownloadStatus.PROBING ||
                    it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.MERGING
            }
            .map { it.id }
        activeIds.forEach { pauseDownload(it) }
    }

    fun resumeDownload(id: String) {
        val item = _activeDownloads.value.firstOrNull { it.id == id } ?: return
        if (item.status == DownloadStatus.PAUSED || item.status == DownloadStatus.FAILED) {
            val resumed = item.copy(status = DownloadStatus.PROBING, errorMessage = null)
            _activeDownloads.update { list ->
                list.map { if (it.id == id) resumed else it }
            }
            persistItemAsync(resumed)
            DownloadForegroundService.startOrSync(context)
            val meta = requestMetaById[id]
            launchDownloadJob(resumed, meta?.first ?: defaultBrowserUa, meta?.second, lockFilename = false)
        }
    }

    fun removeDownload(id: String) {
        jobs[id]?.cancel()
        jobs.remove(id)
        requestMetaById.remove(id)
        _activeDownloads.update { list -> list.filterNot { it.id == id } }
        cleanupTempDir(id)
        cleanupShareDir(id)
        scope.launch {
            repository.deleteDownloadRecord(id)
        }
    }

    private fun launchDownloadJob(
        item: ActiveDownloadItem,
        userAgent: String,
        refererUrl: String?,
        lockFilename: Boolean
    ) {
        jobs[item.id]?.cancel()
        val job = scope.launch {
            try {
                val probe = runCatching { probeServer(item.url, userAgent, refererUrl) }.getOrNull()
                val totalBytes = probe?.contentLength ?: -1L
                val supportsRange = (probe?.acceptRanges == true) && totalBytes >= 256 * 1024L

                val candidateName = if (lockFilename) item.filename else (probe?.resolvedFilename ?: item.filename)
                val resolvedMime = probe?.resolvedMime
                    ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                    ?: if (candidateName.endsWith(".apk", ignoreCase = true)) {
                        "application/vnd.android.package-archive"
                    } else {
                        item.mimeType
                    }

                updateItem(item.id) {
                    it.copy(
                        filename = candidateName,
                        mimeType = resolvedMime,
                        totalBytes = totalBytes,
                        isMultiThreaded = supportsRange,
                        status = DownloadStatus.DOWNLOADING
                    )
                }

                val currentItem = _activeDownloads.value.first { it.id == item.id }
                val finalUri = if (supportsRange) {
                    try {
                        downloadIn8Chunks(currentItem, totalBytes, userAgent, refererUrl)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Fall back cleanly to single stream if CDN restricts parallel range connections
                        updateItem(item.id) { it.copy(isMultiThreaded = false) }
                        downloadSingleStreamWithSystemFallback(currentItem, totalBytes, userAgent, refererUrl)
                    }
                } else {
                    downloadSingleStreamWithSystemFallback(currentItem, totalBytes, userAgent, refererUrl)
                }

                updateItem(item.id) {
                    it.copy(
                        downloadedBytes = if (totalBytes > 0) totalBytes else it.downloadedBytes,
                        chunkProgress = List(8) { 1f },
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.COMPLETED,
                        localUri = finalUri.toString()
                    )
                }

                val completed = _activeDownloads.value.firstOrNull { it.id == item.id }
                if (completed != null) {
                    persistItemNow(completed)
                    DownloadForegroundService.postCompletedNotification(
                        context = context,
                        filename = completed.filename,
                        totalBytes = completed.totalBytes,
                        id = completed.id
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                updateItem(item.id) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = e.localizedMessage ?: "Download failed"
                    )
                }
                _activeDownloads.value.firstOrNull { it.id == item.id }?.let { failed ->
                    persistItemNow(failed)
                }
            } finally {
                jobs.remove(item.id)
            }
        }
        jobs[item.id] = job
    }

    private fun buildBrowserRequestBuilder(
        url: String,
        userAgent: String,
        refererUrl: String?
    ): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,application/octet-stream,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .apply {
                if (!refererUrl.isNullOrBlank()) {
                    header("Referer", refererUrl)
                }
            }
    }

    private data class ProbeResult(
        val contentLength: Long,
        val acceptRanges: Boolean,
        val resolvedFilename: String?,
        val resolvedMime: String?
    )

    private fun probeServer(url: String, userAgent: String, refererUrl: String?): ProbeResult? {
        val headReq = buildBrowserRequestBuilder(url, userAgent, refererUrl)
            .head()
            .build()

        runCatching {
            client.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
                    val disp = resp.header("Content-Disposition")
                    val mime = resp.header("Content-Type")?.substringBefore(";")?.trim()
                    val name = if (!disp.isNullOrBlank()) sanitizeFilename(URLUtil.guessFileName(url, disp, mime)) else null
                    return ProbeResult(len, acceptRanges, name, mime)
                }
            }
        }

        // Fallback Range probe for servers that disallow HEAD
        val rangeReq = buildBrowserRequestBuilder(url, userAgent, refererUrl)
            .header("Range", "bytes=0-0")
            .build()

        return runCatching {
            client.newCall(rangeReq).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) return null
                val contentRange = resp.header("Content-Range")
                val totalFromRange = contentRange?.substringAfterLast("/")?.toLongOrNull() ?: -1L
                val len = if (totalFromRange > 0) totalFromRange else (resp.header("Content-Length")?.toLongOrNull() ?: -1L)
                val acceptRanges = resp.code == 206 || resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
                val disp = resp.header("Content-Disposition")
                val mime = resp.header("Content-Type")?.substringBefore(";")?.trim()
                val name = if (!disp.isNullOrBlank()) sanitizeFilename(URLUtil.guessFileName(url, disp, mime)) else null
                ProbeResult(len, acceptRanges, name, mime)
            }
        }.getOrNull()
    }

    private suspend fun downloadIn8Chunks(
        item: ActiveDownloadItem,
        totalBytes: Long,
        userAgent: String,
        refererUrl: String?
    ): Uri = coroutineScope {
        val chunkCount = 8
        val chunkDir = File(context.cacheDir, "dl_${item.id}").apply { mkdirs() }
        val chunkSize = totalBytes / chunkCount
        val chunkBytesWritten = Array(chunkCount) { AtomicLong(0L) }
        val chunkTargets = LongArray(chunkCount)
        val chunkStarts = LongArray(chunkCount)
        val chunkEnds = LongArray(chunkCount)

        for (i in 0 until chunkCount) {
            val start = i * chunkSize
            val end = if (i == chunkCount - 1) totalBytes - 1 else (start + chunkSize - 1)
            chunkStarts[i] = start
            chunkEnds[i] = end
            chunkTargets[i] = end - start + 1
            val partFile = File(chunkDir, "part_$i.tmp")
            if (partFile.exists()) {
                chunkBytesWritten[i].set(partFile.length().coerceAtMost(chunkTargets[i]))
            }
        }

        val speedMonitorJob = launch {
            var lastBytes = chunkBytesWritten.sumOf { it.get() }
            var lastTimeNs = System.nanoTime()
            var smoothedSpeed = 0.0
            var lastPersistAtMs = System.currentTimeMillis()
            while (isActive) {
                delay(350)
                val nowNs = System.nanoTime()
                val elapsedSec = ((nowNs - lastTimeNs).coerceAtLeast(1_000_000L)) / 1_000_000_000.0
                lastTimeNs = nowNs
                val nowBytes = chunkBytesWritten.sumOf { it.get() }
                val delta = (nowBytes - lastBytes).coerceAtLeast(0L)
                lastBytes = nowBytes
                val instantSpeed = delta / elapsedSec
                smoothedSpeed = if (smoothedSpeed <= 0.0) instantSpeed else (smoothedSpeed * 0.65 + instantSpeed * 0.35)
                val progressList = List(chunkCount) { idx ->
                    val target = chunkTargets[idx].coerceAtLeast(1L)
                    (chunkBytesWritten[idx].get().toFloat() / target.toFloat()).coerceIn(0f, 1f)
                }
                updateItem(item.id) {
                    it.copy(
                        downloadedBytes = nowBytes,
                        chunkProgress = progressList,
                        speedBytesPerSec = smoothedSpeed.toLong().coerceAtLeast(0L)
                    )
                }
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastPersistAtMs >= 3000L) {
                    lastPersistAtMs = nowMs
                    _activeDownloads.value.firstOrNull { it.id == item.id }?.let { persistItemAsync(it) }
                }
            }
        }

        try {
            val workers = (0 until chunkCount).map { idx ->
                async(Dispatchers.IO) {
                    downloadChunkWithRetry(
                        url = item.url,
                        userAgent = userAgent,
                        refererUrl = refererUrl,
                        partFile = File(chunkDir, "part_$idx.tmp"),
                        chunkStart = chunkStarts[idx],
                        chunkEnd = chunkEnds[idx],
                        chunkTarget = chunkTargets[idx],
                        writtenCounter = chunkBytesWritten[idx],
                        chunkIndex = idx
                    )
                }
            }
            workers.awaitAll()
        } finally {
            speedMonitorJob.cancel()
        }

        updateItem(item.id) {
            it.copy(
                downloadedBytes = totalBytes,
                chunkProgress = List(chunkCount) { 1f },
                status = DownloadStatus.MERGING,
                speedBytesPerSec = 0L
            )
        }

        val partFiles = (0 until chunkCount).map { File(chunkDir, "part_$it.tmp") }
        val mergedUri = savePartsToDownloads(item.id, item.filename, item.mimeType, partFiles)
        cleanupTempDir(item.id)
        mergedUri
    }

    private suspend fun downloadChunkWithRetry(
        url: String,
        userAgent: String,
        refererUrl: String?,
        partFile: File,
        chunkStart: Long,
        chunkEnd: Long,
        chunkTarget: Long,
        writtenCounter: AtomicLong,
        chunkIndex: Int
    ) {
        val retryDelaysMs = longArrayOf(1200L, 2500L, 4500L, 7000L)
        var attempt = 0
        while (true) {
            val existing = if (partFile.exists()) partFile.length().coerceAtMost(chunkTarget) else 0L
            writtenCounter.set(existing)
            if (existing >= chunkTarget) return

            val resumeFrom = chunkStart + existing
            val req = buildBrowserRequestBuilder(url, userAgent, refererUrl)
                .header("Range", "bytes=$resumeFrom-$chunkEnd")
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 416 && existing >= chunkTarget) return
                    if (resp.code in listOf(429, 500, 502, 503, 504)) {
                        throw IOException("Temporary HTTP ${resp.code} on chunk $chunkIndex")
                    }
                    if (resp.code != 206) {
                        throw NonRetryableChunkException("HTTP ${resp.code} on chunk $chunkIndex")
                    }
                    val body = resp.body ?: throw IOException("Empty body on chunk $chunkIndex")
                    body.byteStream().use { input ->
                        BufferedOutputStream(FileOutputStream(partFile, existing > 0L), 256 * 1024).use { out ->
                            val buffer = ByteArray(256 * 1024)
                            while (coroutineContext.isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                val remaining = chunkTarget - writtenCounter.get()
                                if (remaining <= 0L) break
                                val toWrite = read.toLong().coerceAtMost(remaining).toInt()
                                out.write(buffer, 0, toWrite)
                                writtenCounter.addAndGet(toWrite.toLong())
                            }
                            out.flush()
                        }
                    }
                }
                if (writtenCounter.get() >= chunkTarget) return
                throw IOException("Incomplete chunk $chunkIndex (${writtenCounter.get()}/$chunkTarget)")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NonRetryableChunkException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= retryDelaysMs.size) throw e
                delay(retryDelaysMs[attempt])
                attempt++
            }
        }
    }

    private class NonRetryableChunkException(message: String) : IllegalStateException(message)

    private suspend fun downloadSingleStreamWithSystemFallback(
        item: ActiveDownloadItem,
        totalBytes: Long,
        userAgent: String,
        refererUrl: String?
    ): Uri {
        return try {
            downloadSingleStream(item, totalBytes, userAgent, refererUrl)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: HttpStatusException) {
            if (e.code == 403 || e.code == 401 || e.code == 429) {
                enqueueSystemDownloadManager(item, userAgent, refererUrl)
            } else {
                throw e
            }
        }
    }

    private class HttpStatusException(val code: Int) : IllegalStateException("HTTP $code")

    private suspend fun downloadSingleStream(
        item: ActiveDownloadItem,
        totalBytes: Long,
        userAgent: String,
        refererUrl: String?
    ): Uri = coroutineScope {
        val chunkDir = File(context.cacheDir, "dl_${item.id}").apply { mkdirs() }
        val singleFile = File(chunkDir, "part_0.tmp")
        val writtenCounter = AtomicLong(0L)
        var resolvedLength = totalBytes
        var resolvedFilename = item.filename
        var resolvedMime = item.mimeType

        val speedJob = launch {
            var lastBytes = 0L
            var lastTimeNs = System.nanoTime()
            var smoothedSpeed = 0.0
            var lastPersistAtMs = System.currentTimeMillis()
            while (isActive) {
                delay(350)
                val nowNs = System.nanoTime()
                val elapsedSec = ((nowNs - lastTimeNs).coerceAtLeast(1_000_000L)) / 1_000_000_000.0
                lastTimeNs = nowNs
                val nowBytes = writtenCounter.get()
                val instantSpeed = (nowBytes - lastBytes).coerceAtLeast(0L) / elapsedSec
                lastBytes = nowBytes
                smoothedSpeed = if (smoothedSpeed <= 0.0) instantSpeed else (smoothedSpeed * 0.65 + instantSpeed * 0.35)
                val frac = if (resolvedLength > 0) (nowBytes.toFloat() / resolvedLength.toFloat()).coerceIn(0f, 1f) else 0.5f
                updateItem(item.id) {
                    it.copy(
                        downloadedBytes = nowBytes,
                        totalBytes = resolvedLength,
                        filename = resolvedFilename,
                        chunkProgress = List(8) { frac },
                        speedBytesPerSec = smoothedSpeed.toLong().coerceAtLeast(0L)
                    )
                }
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastPersistAtMs >= 3000L) {
                    lastPersistAtMs = nowMs
                    _activeDownloads.value.firstOrNull { it.id == item.id }?.let { persistItemAsync(it) }
                }
            }
        }

        try {
            val req = buildBrowserRequestBuilder(item.url, userAgent, refererUrl).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw HttpStatusException(resp.code)
                val headerLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                if (headerLen > 0) resolvedLength = headerLen
                val disp = resp.header("Content-Disposition")
                val mime = resp.header("Content-Type")?.substringBefore(";")?.trim()
                if (!mime.isNullOrBlank() && mime != "application/octet-stream") {
                    resolvedMime = mime
                }
                if (!disp.isNullOrBlank()) {
                    resolvedFilename = sanitizeFilename(URLUtil.guessFileName(item.url, disp, resolvedMime))
                }

                val body = resp.body ?: throw IllegalStateException("Empty download response")
                body.byteStream().use { input ->
                    BufferedOutputStream(FileOutputStream(singleFile), 512 * 1024).use { output ->
                        val buffer = ByteArray(256 * 1024)
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            writtenCounter.addAndGet(read.toLong())
                        }
                        output.flush()
                    }
                }
            }
        } finally {
            speedJob.cancel()
        }

        updateItem(item.id) {
            it.copy(
                filename = resolvedFilename,
                mimeType = resolvedMime,
                totalBytes = if (resolvedLength > 0) resolvedLength else writtenCounter.get(),
                downloadedBytes = writtenCounter.get(),
                status = DownloadStatus.MERGING,
                speedBytesPerSec = 0L
            )
        }
        val savedUri = savePartsToDownloads(item.id, resolvedFilename, resolvedMime, listOf(singleFile))
        cleanupTempDir(item.id)
        savedUri
    }

    private suspend fun enqueueSystemDownloadManager(
        item: ActiveDownloadItem,
        userAgent: String,
        refererUrl: String?
    ): Uri {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cookie = runCatching { CookieManager.getInstance().getCookie(item.url) }.getOrNull()
        val request = DownloadManager.Request(Uri.parse(item.url)).apply {
            setTitle(item.filename)
            setDescription("Downloading via DewLeaf")
            setMimeType(item.mimeType)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, item.filename)
            addRequestHeader("User-Agent", userAgent)
            if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
            if (!refererUrl.isNullOrBlank()) addRequestHeader("Referer", refererUrl)
        }

        val dmId = dm.enqueue(request)
        val query = DownloadManager.Query().setFilterById(dmId)
        while (true) {
            delay(400)
            dm.query(query).use { cursor ->
                if (cursor != null && cursor.moveToFirst()) {
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val soFarIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val dmStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_RUNNING
                    val soFar = if (soFarIdx >= 0) cursor.getLong(soFarIdx) else 0L
                    val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                    val frac = if (total > 0) (soFar.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.35f

                    updateItem(item.id) {
                        it.copy(
                            downloadedBytes = soFar,
                            totalBytes = total,
                            chunkProgress = List(8) { frac }
                        )
                    }

                    when (dmStatus) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            return dm.getUriForDownloadedFile(dmId)
                                ?: Uri.parse("content://downloads/public_downloads/$dmId")
                        }
                        DownloadManager.STATUS_FAILED -> {
                            val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                            val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else -1
                            throw IllegalStateException("Download blocked by server (code $reason)")
                        }
                    }
                }
            }
        }
    }

    private fun savePartsToDownloads(
        downloadId: String,
        filename: String,
        mimeType: String,
        parts: List<File>
    ): Uri {
        val safeName = sanitizeFilename(filename)
        val effectiveMime = if (safeName.endsWith(".apk", ignoreCase = true)) {
            "application/vnd.android.package-archive"
        } else {
            mimeType
        }
        val buffer = ByteArray(512 * 1024)
        val appDownloadsRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val itemShareDir = File(appDownloadsRoot, downloadId).apply { mkdirs() }
        val shareFile = File(itemShareDir, safeName)

        FileOutputStream(shareFile).use { out ->
            parts.forEach { part ->
                FileInputStream(part).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, effectiveMime)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val publicUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (publicUri != null) {
                    resolver.openOutputStream(publicUri)?.use { out ->
                        FileInputStream(shareFile).use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(publicUri, values, null, null)
                }
            }
        }

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shareFile)
    }

    suspend fun openDownloadedFileAsync(item: ActiveDownloadItem): DownloadOpenResult {
        val uriString = item.localUri ?: return DownloadOpenResult.FAILED
        val safeName = sanitizeFilename(item.filename)
        val isApk = safeName.endsWith(".apk", ignoreCase = true)
        val effectiveMime = if (isApk) {
            "application/vnd.android.package-archive"
        } else {
            item.mimeType
        }

        val resolvedOpenUri = withContext(Dispatchers.IO) {
            val rawUri = Uri.parse(uriString)
            val appDownloadsRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            val directFile = File(File(appDownloadsRoot, item.id), safeName)
            if (directFile.exists() && directFile.length() > 0L) {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", directFile)
            } else if (rawUri.authority == "${context.packageName}.fileprovider") {
                rawUri
            } else {
                // Convert any MediaStore/DownloadManager URI into an app FileProvider URI so ACTION_VIEW + grant works directly
                runCatching {
                    val cacheDir = File(context.cacheDir, "open_cache").apply { mkdirs() }
                    val cachedFile = File(cacheDir, safeName)
                    context.contentResolver.openInputStream(rawUri)?.use { input ->
                        FileOutputStream(cachedFile).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                    if (cachedFile.exists() && cachedFile.length() > 0L) {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cachedFile)
                    } else rawUri
                }.getOrDefault(rawUri)
            }
        }

        return withContext(Dispatchers.Main) {
            if (!isApk) {
                val openedDirect = runCatching {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(resolvedOpenUri, effectiveMime)
                        clipData = ClipData.newRawUri("", resolvedOpenUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)

                if (openedDirect) return@withContext DownloadOpenResult.OPENED
            } else {
                // Android 8+ blocks direct in-app APK install without REQUEST_INSTALL_PACKAGES (restricted by Play Policy).
                // Try direct ACTION_VIEW first in case the OS installer accepts it; otherwise open system Downloads/Files cleanly.
                val openedApk = runCatching {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(resolvedOpenUri, effectiveMime)
                        clipData = ClipData.newRawUri("", resolvedOpenUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (intent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(intent)
                        true
                    } else false
                }.getOrDefault(false)

                if (openedApk) return@withContext DownloadOpenResult.OPENED
            }

            val openedDownloads = runCatching {
                val downloadsIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(downloadsIntent)
                true
            }.getOrDefault(false)

            when {
                openedDownloads && isApk -> DownloadOpenResult.APK_OPENED_FILES
                openedDownloads -> DownloadOpenResult.OPENED_FOLDER
                else -> DownloadOpenResult.FAILED
            }
        }
    }

    private fun updateItem(id: String, transform: (ActiveDownloadItem) -> ActiveDownloadItem) {
        _activeDownloads.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
    }

    private fun persistItemAsync(item: ActiveDownloadItem) {
        scope.launch {
            persistItemNow(item)
        }
    }

    private suspend fun persistItemNow(item: ActiveDownloadItem) {
        runCatching {
            repository.saveDownloadRecord(
                DownloadRecordEntity(
                    id = item.id,
                    filename = item.filename,
                    url = item.url,
                    totalBytes = item.totalBytes,
                    downloadedBytes = item.downloadedBytes,
                    status = item.status.name,
                    localUri = item.localUri,
                    mimeType = item.mimeType
                )
            )
        }
    }

    private fun computeSavedChunkProgress(id: String, totalBytes: Long): List<Float> {
        if (totalBytes <= 0L) return List(8) { 0f }
        val chunkDir = File(context.cacheDir, "dl_$id")
        if (!chunkDir.exists()) return List(8) { 0f }
        val chunkSize = totalBytes / 8
        return List(8) { idx ->
            val start = idx * chunkSize
            val end = if (idx == 7) totalBytes - 1 else (start + chunkSize - 1)
            val target = (end - start + 1).coerceAtLeast(1L)
            val part = File(chunkDir, "part_$idx.tmp")
            if (part.exists()) (part.length().toFloat() / target.toFloat()).coerceIn(0f, 1f) else 0f
        }
    }

    private fun computeSavedDiskBytes(id: String): Long {
        val chunkDir = File(context.cacheDir, "dl_$id")
        if (!chunkDir.exists()) return 0L
        return (0 until 8).sumOf { idx ->
            val f = File(chunkDir, "part_$idx.tmp")
            if (f.exists()) f.length() else 0L
        }
    }

    private fun cleanupTempDir(id: String) {
        File(context.cacheDir, "dl_$id").deleteRecursively()
    }

    private fun cleanupShareDir(id: String) {
        val appDownloadsRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        File(appDownloadsRoot, id).deleteRecursively()
    }

    private fun guessMimeFromUrl(url: String): String {
        val ext = MimeTypeMap.getFileExtensionFromUrl(url).lowercase()
        if (ext == "apk" || url.substringBefore("?").lowercase().endsWith(".apk")) {
            return "application/vnd.android.package-archive"
        }
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun sanitizeFilename(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifBlank { "download.bin" }
    }
}
