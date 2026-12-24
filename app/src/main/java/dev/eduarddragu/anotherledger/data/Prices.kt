package dev.eduarddragu.anotherledger.data

import android.util.Log
import dev.eduarddragu.anotherledger.domain.Quote
import dev.eduarddragu.anotherledger.domain.Yahoo
import dev.eduarddragu.anotherledger.domain.holdings
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Shared price-fetch status so Home and Investments stay in sync. */
data class PriceSyncState(
  val updating: Boolean = false,
  val missing: List<String> = emptyList(),
  /** The last run got no price at all: no network, or Yahoo turned it away. */
  val failed: Boolean = false,
)

/**
 * Fetches the last price of every position held from Yahoo Finance: the only thing in the app that goes
 * on the network (CLAUDE.md). Yahoo learns which instruments are asked for, nothing else: no account,
 * no amounts.
 */
object Prices {
  private val running = Mutex()
  private val sync = MutableStateFlow(PriceSyncState())
  val state: StateFlow<PriceSyncState> = sync

  /** Prices older than this are fetched again when a screen asks for fresh ones. */
  const val STALE_SECONDS = 30 * 60L

  /** When a position was last asked for in vain: without it, one that Yahoo doesn't know would refetch everything at every visit to Home. */
  private val tried = ConcurrentHashMap<String, Long>()

  /** True when a position's price, or the last vain attempt at it, is older than [STALE_SECONDS]. */
  fun stale(now: Long = System.currentTimeMillis() / 1000): Boolean {
    val l = Store.ledger.value
    return l.holdings().any { h -> now - maxOf(l.prices[h.isin]?.at ?: 0, tried[h.isin] ?: 0) > STALE_SECONDS }
  }

  /**
   * Updates what it can and returns the names it couldn't price (no symbol found, or no answer).
   * One run at a time: a second call while one runs waits and then finds the prices fresh.
   */
  suspend fun refresh(force: Boolean = false): List<String> =
    running.withLock {
      if (!force && !stale()) return@withLock sync.value.missing
      sync.value = sync.value.copy(updating = true)
      try {
        withContext(Dispatchers.IO) {
          val ledger = Store.ledger.value
          val holdings = ledger.holdings()
          val foundTickers = ConcurrentHashMap<String, String>()
          val quotes = ConcurrentHashMap<String, Quote>()
          val rates = ConcurrentHashMap<String, Double>()
          val rateLock = Mutex()
          val now = System.currentTimeMillis() / 1000

          val missing =
            coroutineScope {
              holdings.map { h ->
                async {
                  val symbol =
                    ledger.tickers[h.isin]
                      ?: Yahoo.direct(h.isin)
                      ?: get(Yahoo.searchUrl(h.isin))?.let(Yahoo::firstSymbol)?.also { foundTickers[h.isin] = it }
                  val pair = symbol?.let { get(Yahoo.chartUrl(it)) }?.let(Yahoo::price) ?: return@async h.name
                  val (price, currency) = pair
                  val rate =
                    if (currency == "EUR") 1.0
                    else
                      rates[currency]
                        ?: rateLock.withLock {
                          rates[currency]
                            ?: get(Yahoo.chartUrl(Yahoo.fx(currency)))?.let(Yahoo::price)?.first?.also { rates[currency] = it }
                        }
                  if (rate == null) h.name
                  else {
                    quotes[h.isin] = Quote(Yahoo.cents(price, rate), now)
                    null
                  }
                }
              }.awaitAll().filterNotNull()
            }

          // Nothing at all means no network: the next visit tries again.
          if (quotes.isNotEmpty()) holdings.filter { !quotes.containsKey(it.isin) }.forEach { tried[it.isin] = now }
          Store.update { current ->
            // Existing/manual tickers always win over auto-discovered ones; skip quotes for symbols edited in-flight.
            val freshQuotes = quotes.filterKeys { isin -> current.tickers[isin] == ledger.tickers[isin] }
            current.copy(tickers = foundTickers + current.tickers, prices = current.prices + freshQuotes)
          }
          sync.value = PriceSyncState(updating = false, missing = missing, failed = quotes.isEmpty() && holdings.isNotEmpty())
          missing
        }
      } catch (e: Exception) {
        sync.value = sync.value.copy(updating = false)
        throw e
      }
    }

  /** A GET with a browser's User-Agent (Yahoo turns away Java's default), or null on any failure. */
  private fun get(url: String): String? =
    runCatching {
      val c = URL(url).openConnection() as HttpURLConnection
      c.connectTimeout = 8_000
      c.readTimeout = 8_000
      c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)")
      try {
        if (c.responseCode != 200) null else c.inputStream.use { it.readBytes().decodeToString() }
      } finally {
        c.disconnect()
      }
    }.onFailure { Log.w("Prices", "request failed", it) }.getOrNull()
}
