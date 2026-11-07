package org.rsmod.api.market

import com.github.michaelbull.logging.InlineLogger
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * Live Grand Exchange prices: the OSRS Wiki's real-time price feed (the one RuneLite uses), the
 * price of an item being the middle of its latest instant-buy and instant-sell trades.
 *
 * Fetched on a background thread when first used and every [REFRESH_MINUTES] after, so the game
 * thread never waits on the network. Each successful fetch is saved to [CACHE_FILE] and loaded at
 * startup, so prices are there straight away (and the server still works offline).
 */
public object LivePrices {
    private val logger = InlineLogger()
    private val prices = ConcurrentHashMap<Int, Int>()

    @Volatile private var started = false

    /** The live price of the (unnoted) item [id], or null if it doesn't trade on the real GE. */
    public operator fun get(id: Int): Int? {
        start()
        return prices[id]
    }

    public val count: Int
        get() = prices.size

    public fun start() {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
            CACHE_FILE.takeIf(File::isFile)?.let { runCatching { load(it.readText()) } }
            val thread =
                Thread({
                    while (true) {
                        try {
                            refresh()
                        } catch (e: Exception) {
                            logger.warn { "Live GE prices: refresh failed (${e.message}); keeping the last ones." }
                        }
                        Thread.sleep(REFRESH_MINUTES * 60_000L)
                    }
                }, "live-ge-prices")
            thread.isDaemon = true
            thread.start()
        }
    }

    private fun refresh() {
        val request =
            HttpRequest.newBuilder(URI(LATEST_URL))
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build()
        val body = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body()
        val loaded = load(body)
        if (loaded > 0) {
            CACHE_FILE.parentFile?.mkdirs()
            CACHE_FILE.writeText(body)
            logger.info { "Live GE prices: $loaded items updated." }
        }
    }

    /** Reads `{"data":{"<id>":{"high":h,"highTime":t,"low":l,"lowTime":t},...}}`. */
    private fun load(json: String): Int {
        var loaded = 0
        for (match in ENTRY.findAll(json)) {
            val id = match.groupValues[1].toIntOrNull() ?: continue
            val fields = match.groupValues[2]
            val high = HIGH.find(fields)?.groupValues?.get(1)?.toLongOrNull()
            val low = LOW.find(fields)?.groupValues?.get(1)?.toLongOrNull()
            val price =
                when {
                    high != null && low != null -> (high + low) / 2
                    else -> high ?: low ?: continue
                }
            prices[id] = price.coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
            loaded++
        }
        return loaded
    }

    private const val LATEST_URL = "https://prices.runescape.wiki/api/v1/osrs/latest"
    private const val USER_AGENT = "OpenRune private server - home Grand Exchange price feed"
    private const val REFRESH_MINUTES = 10
    private val CACHE_FILE = File(".data/market/live-prices.json")
    private val ENTRY = Regex("\"(\\d+)\":\\{([^}]*)\\}")
    private val HIGH = Regex("\"high\":(\\d+)")
    private val LOW = Regex("\"low\":(\\d+)")
}
