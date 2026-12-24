package com.example.shield

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger

object ContentShieldEngine {

    private val blockedAdsCounter = AtomicInteger(0)

    fun getBlockedAdsCount(): Int = blockedAdsCounter.get()

    fun incrementBlockedAds(): Int = blockedAdsCounter.incrementAndGet()

    fun resetBlockedAdsCount() {
        blockedAdsCounter.set(0)
    }

    // Explicit file-host, CDN, open-source, video stream, and app download domains that must NEVER be falsely blocked.
    private val downloadSafeHostAllowlist = setOf(
        "github.com",
        "githubassets.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com",
        "f-droid.org",
        "apkmirror.com",
        "apkpure.com",
        "uptodown.com",
        "mediafire.com",
        "drive.google.com",
        "docs.google.com",
        "mega.nz",
        "dropbox.com",
        "archive.org",
        "sourceforge.net",
        "play.google.com",
        "cdn.jsdelivr.net",
        "unpkg.com",
        "youtube.com",
        "youtu.be",
        "youtube-nocookie.com",
        "googlevideo.com",
        "ytimg.com",
        "ggpht.com",
        "youtubei.googleapis.com",
        "googleapis.com",
        "googleusercontent.com",
        "gstatic.com"
    )

    private val downloadFileExtensions = arrayOf(
        ".apk", ".apks", ".xapk", ".zip", ".rar", ".7z", ".tar", ".gz",
        ".pdf", ".epub", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx",
        ".mp3", ".m4a", ".wav", ".ogg", ".mp4", ".mkv", ".webm", ".iso", ".bin"
    )

    // Strict adult/18+ domain keywords & known adult TLDs/hosts.
    private val strictAdultDomains = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com",
        "youporn.com", "spankbang.com", "eporner.com", "brazzers.com", "onlyfans.com",
        "chaturbate.com", "bongacams.com", "stripchat.com", "livejasmin.com",
        "rule34.xxx", "nhentai.net", "hanime.tv", "hentaihaven.xxx", "tube8.com",
        "beeg.com", "tnaflix.com", "motherless.com", "ixxx.com", "sunporno.com"
    )

    private val strictAdultHostTokens = arrayOf(
        "porn", "xxx", "hentai", "xvideos", "xnxx", "xhamster", "redtube",
        "youporn", "spankbang", "chaturbate", "camgirl", "livejasmin",
        "stripchat", "bongacams", "sexvideo", "nsfw", "erotic", "escort",
        "fapello", "brazzers", "bangbros", "naughtyamerica"
    )

    private val adultPathTokens = arrayOf(
        "porn", "hentai", "xvideos", "xnxx", "xxx-video", "sex-tape", "nsfw-"
    )

    // Known intrusive ad, popunder, redirect & tracker hosts blocked at network level with zero lag.
    private val adTrackerHosts = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googletagmanager.com",
        "google-analytics.com",
        "analytics.google.com",
        "connect.facebook.net",
        "adnxs.com",
        "adsrvr.org",
        "admob.com",
        "amazon-adsystem.com",
        "adroll.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "exoclick.com",
        "exosrv.com",
        "juicyads.com",
        "trafficjunky.net",
        "trafficfactory.biz",
        "trafficstars.com",
        "adsterra.com",
        "highperformanceformat.com",
        "highperformancedformats.com",
        "profitablegatecpm.com",
        "effectivegatecpm.com",
        "profitableratecpm.com",
        "hilltopads.com",
        "hilltopads.net",
        "clickadu.com",
        "monetag.com",
        "admaven.com",
        "ad-maven.com",
        "adcash.com",
        "galaksion.com",
        "evadav.com",
        "richpush.co",
        "richads.com",
        "bidvertiser.com",
        "infolinks.com",
        "yllix.com",
        "a-ads.com",
        "tsyndicate.com",
        "realsrv.com",
        "pushground.com",
        "clickaine.com",
        "adspyglass.com",
        "onclickalgo.com",
        "onclickmega.com",
        "onclkds.com",
        "alwingulla.com",
        "acscdn.com",
        "dolohen.com",
        "taboola.com",
        "outbrain.com",
        "mgid.com",
        "revcontent.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "bidswitch.net",
        "moatads.com",
        "scorecardresearch.com",
        "hotjar.com",
        "segment.io",
        "segment.com",
        "mixpanel.com",
        "amplitude.com",
        "quantserve.com",
        "chartbeat.com",
        "doubleverify.com",
        "adsafeprotected.com",
        "mediavine.com",
        "adthrive.com",
        "sharethrough.com",
        "33across.com",
        "casalemedia.com",
        "lijit.com",
        "spotxchange.com",
        "teads.tv",
        "smartadserver.com",
        "yieldmo.com",
        "indexexchange.com",
        "onetag-sys.com",
        "id5-sync.com",
        "nr-data.net",
        "mc.yandex.ru",
        "bat.bing.com",
        "clarity.ms",
        "ads-twitter.com",
        "analytics.tiktok.com",
        "adcolony.com",
        "unityads.unity3d.com",
        "vungle.com",
        "applovin.com"
    )

    private val adPathPatterns = arrayOf(
        "/pagead/",
        "/adsbygoogle",
        "/prebid",
        "/popunder",
        "/interstitial",
        "/gpt/pubads",
        "/adserver/",
        "/banner_ad"
    )

    // Trusted high-performance web apps & sites that bypass heavy AI DOM/PixelCopy scans so GPU/FPS stays maximal.
    private val instantTrustedHosts = setOf(
        "youtube.com",
        "youtu.be",
        "music.youtube.com",
        "github.com",
        "gitlab.com",
        "f-droid.org",
        "quran.com",
        "sunnah.com",
        "wikipedia.org",
        "wikimedia.org",
        "duckduckgo.com",
        "archive.org",
        "sourceforge.net",
        "stackoverflow.com",
        "stackexchange.com",
        "developer.android.com",
        "kotlinlang.org",
        "docs.google.com",
        "drive.google.com",
        "mail.google.com",
        "play.google.com",
        "translate.google.com",
        "maps.google.com",
        "chatgpt.com",
        "claude.ai",
        "gemini.google.com",
        "aistudio.google.com",
        "ai.google.dev",
        "accounts.google.com",
        "googleapis.com",
        "googleusercontent.com",
        "gstatic.com",
        "figma.com",
        "canva.com",
        "notion.so",
        "linkedin.com",
        "whatsapp.com",
        "telegram.org"
    )

    fun isTrustedFastHost(url: String): Boolean {
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return false
        if (hostMatches(host, instantTrustedHosts)) {
            return true
        }
        return (host == "www.google.com" || host == "google.com") && uri.path == "/search"
    }

    private fun hostMatches(host: String, domainSet: Set<String>): Boolean {
        if (host.isBlank()) return false
        if (host in domainSet) return true
        var dotIndex = host.indexOf('.')
        while (dotIndex != -1) {
            val suffix = host.substring(dotIndex + 1)
            if (suffix in domainSet) return true
            dotIndex = host.indexOf('.', dotIndex + 1)
        }
        return false
    }

    fun shouldBlockResource(uri: Uri, adBlockEnabled: Boolean): Boolean {
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return false

        // Fast O(1) domain hash lookup for safe streams, Google/AI Studio CDNs, and open-source portals
        if (hostMatches(host, downloadSafeHostAllowlist)) return false

        if (adBlockEnabled && hostMatches(host, adTrackerHosts)) return true

        if (host.endsWith(".xxx") || host.endsWith(".porn") || host.endsWith(".sex") || host.endsWith(".adult")) {
            return true
        }
        if (hostMatches(host, strictAdultDomains)) return true
        for (token in strictAdultHostTokens) {
            if (host.contains(token)) return true
        }

        val lowerPath = uri.encodedPath?.lowercase().orEmpty()
        if (lowerPath.isNotEmpty()) {
            for (ext in downloadFileExtensions) {
                if (lowerPath.endsWith(ext)) return false
            }
            if (adBlockEnabled) {
                for (pattern in adPathPatterns) {
                    if (lowerPath.contains(pattern)) return true
                }
            }
        }

        val lowerQuery = uri.encodedQuery?.lowercase().orEmpty()
        if (lowerPath.isNotEmpty() || lowerQuery.isNotEmpty()) {
            for (token in adultPathTokens) {
                if (lowerPath.contains(token) || lowerQuery.contains(token)) {
                    return true
                }
            }
        }

        return false
    }

    fun isProtectedDownloadOrSafeHost(url: String): Boolean {
        val lower = url.lowercase()
        if (downloadFileExtensions.any { ext ->
                lower.endsWith(ext) || lower.contains("$ext?") || lower.contains("$ext#")
            }
        ) {
            return true
        }
        val host = Uri.parse(url).host?.lowercase().orEmpty()
        return hostMatches(host, downloadSafeHostAllowlist)
    }

    fun isStrictlyAdultUrl(url: String): Boolean {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("data:")) return false
        if (isProtectedDownloadOrSafeHost(url)) return false

        val uri = Uri.parse(url)
        val host = uri.host?.lowercase().orEmpty()
        if (host.endsWith(".xxx") || host.endsWith(".porn") || host.endsWith(".sex") || host.endsWith(".adult")) {
            return true
        }
        if (hostMatches(host, strictAdultDomains)) {
            return true
        }
        if (strictAdultHostTokens.any { token -> host.contains(token) }) {
            return true
        }

        // Check query/path only for unmistakable explicit keywords, never blocking normal words or file names.
        val pathAndQuery = (uri.path.orEmpty() + " " + uri.query.orEmpty()).lowercase()
        return listOf("porn", "hentai", "xvideos", "xnxx", "xxx-video", "sex-tape", "nsfw-").any {
            pathAndQuery.contains(it)
        }
    }

    fun isAdOrTrackerHost(url: String): Boolean {
        if (isProtectedDownloadOrSafeHost(url)) return false
        val host = Uri.parse(url).host?.lowercase().orEmpty()
        return hostMatches(host, adTrackerHosts)
    }

    fun emptyBlockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    fun enforceSafeSearchIfNeeded(inputUrl: String): String {
        val trimmed = inputUrl.trim()
        if (trimmed.isEmpty()) return ""

        // If user entered a search query rather than a domain/URL:
        val looksLikeUrl = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            (!trimmed.contains(" ") && trimmed.contains("."))

        val resolved = if (looksLikeUrl) {
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) trimmed else "https://$trimmed"
        } else {
            val encoded = Uri.encode(trimmed)
            "https://www.google.com/search?q=$encoded&safe=active"
        }

        // Append safe=active to Google searches without altering download/file/other links
        val uri = Uri.parse(resolved)
        val host = uri.host?.lowercase().orEmpty()
        if ((host == "www.google.com" || host == "google.com") && uri.path == "/search") {
            if (uri.getQueryParameter("safe") == null) {
                return uri.buildUpon().appendQueryParameter("safe", "active").build().toString()
            }
        }
        if (host == "duckduckgo.com" && uri.getQueryParameter("q") != null) {
            if (uri.getQueryParameter("kp") == null) {
                return uri.buildUpon().appendQueryParameter("kp", "1").build().toString()
            }
        }
        return resolved
    }

    // Collapses known ad slots silently while explicitly preserving download buttons and links.
    const val AD_COLLAPSE_CSS_JS = """
        (function() {
            if (window.__noorStyleApplied) return;
            window.__noorStyleApplied = true;
            var style = document.createElement('style');
            style.id = 'noor-shield-style';
            style.textContent = `
                ins.adsbygoogle,
                iframe[id^="google_ads"],
                iframe[src*="doubleclick"],
                iframe[src*="googlesyndication"],
                iframe[src*="exoclick"],
                iframe[src*="juicyads"],
                iframe[src*="popads"],
                iframe[src*="adsterra"],
                iframe[src*="propellerads"],
                iframe[src*="highperformanceformat"],
                iframe[src*="realsrv"],
                iframe[src*="trafficstars"],
                a[href*="doubleclick.net"],
                a[href*="popads.net"],
                div[id^="div-gpt-ad"],
                div[id*="popunder"],
                div[class*="adsbygoogle"],
                div[class*="ad-banner"]:not([class*="download"]):not([class*="upload"]),
                div[class*="ad-container"]:not([class*="download"]):not([class*="upload"]),
                div[class*="ad-wrapper"]:not([class*="download"]):not([class*="upload"]),
                div[class*="ad-slot"]:not([class*="download"]):not([class*="upload"]),
                div[class*="popup-ad"],
                div[class*="sticky-ad"] {
                    display: none !important;
                    visibility: hidden !important;
                    height: 0 !important;
                    max-height: 0 !important;
                    pointer-events: none !important;
                }
                .noor-ai-blackout {
                    background: #050811 !important;
                    background-color: #050811 !important;
                    border: 1px solid rgba(148, 163, 184, 0.25) !important;
                    border-radius: 10px !important;
                    position: relative !important;
                    overflow: hidden !important;
                    pointer-events: none !important;
                }
                .noor-ai-blackout * {
                    opacity: 0 !important;
                    visibility: hidden !important;
                }
                .noor-ai-blackout::after {
                    content: "Shielded by DewLeaf AI";
                    position: absolute;
                    inset: 0;
                    display: flex;
                    align-items: center;
                    justify-content: center;
                    color: #94a3b8;
                    font-size: 11px;
                    font-family: sans-serif;
                    font-weight: 600;
                    letter-spacing: 0.4px;
                    opacity: 1 !important;
                    visibility: visible !important;
                }
            `;
            (document.head || document.documentElement).appendChild(style);
        })();
    """

    // Extracts compact DOM candidate nodes so Firebase AI can inspect images, ads, and banners.
    const val EXTRACT_PAGE_INSPECTION_JS = """
        (function() {
            try {
                var nodes = document.querySelectorAll('img, video, iframe, ins, aside, [class*="ad"], [id*="ad"], [class*="banner"], [class*="promo"], [class*="thumb"], [class*="card"]');
                var candidates = [];
                var idx = 0;
                for (var i = 0; i < nodes.length && candidates.length < 36; i++) {
                    var el = nodes[i];
                    var rect = el.getBoundingClientRect();
                    if (rect.width < 28 || rect.height < 28) continue;
                    var tag = el.tagName.toLowerCase();
                    var text = (el.innerText || '').trim().replace(/\s+/g, ' ').slice(0, 100);
                    var alt = (el.getAttribute('alt') || '').slice(0, 80);
                    var src = (el.getAttribute('src') || el.getAttribute('data-src') || '').slice(0, 140);
                    var cls = (el.className && typeof el.className === 'string') ? el.className.slice(0, 80) : '';
                    var idAttr = (el.id || '').slice(0, 50);
                    // Skip tiny UI icons or obvious download buttons
                    var combined = (text + ' ' + cls + ' ' + idAttr + ' ' + alt).toLowerCase();
                    if (tag !== 'img' && tag !== 'iframe' && combined.includes('download')) continue;
                    var noorId = el.getAttribute('data-noor-id');
                    if (!noorId) {
                        noorId = 'n' + idx++;
                        el.setAttribute('data-noor-id', noorId);
                    }
                    candidates.push({
                        id: noorId,
                        tag: tag,
                        cls: cls,
                        domId: idAttr,
                        alt: alt,
                        src: src,
                        text: text,
                        w: Math.round(rect.width),
                        h: Math.round(rect.height)
                    });
                }
                var bodySample = (document.body ? document.body.innerText : '').trim().replace(/\s+/g, ' ').slice(0, 1400);
                return JSON.stringify({
                    url: location.href,
                    title: document.title || '',
                    textSample: bodySample,
                    candidates: candidates
                });
            } catch (e) {
                return JSON.stringify({ url: location.href, title: document.title || '', textSample: '', candidates: [] });
            }
        })();
    """

    fun buildBlackoutScript(noorIds: List<String>): String {
        if (noorIds.isEmpty()) return ""
        val escaped = noorIds.joinToString(",") { id ->
            val clean = id.replace("\"", "").replace("'", "").replace("\\", "")
            "\"$clean\""
        }
        return """
            (function() {
                var ids = [$escaped];
                ids.forEach(function(id) {
                    var el = document.querySelector('[data-noor-id="' + id + '"]');
                    if (el) {
                        el.classList.add('noor-ai-blackout');
                    }
                });
            })();
        """.trimIndent()
    }
}
