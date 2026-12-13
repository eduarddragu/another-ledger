package dev.eduarddragu.anotherledger.domain

import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Yahoo Finance's unofficial endpoints, read without a key: a search that turns an ISIN into a symbol,
 * and a chart whose meta carries the last price and its currency. Pure: the network is in data/Prices.
 * A search by ISIN often finds one listing only, not in euro (an Irish ETF gives its London line in
 * USD), so a price in another currency is converted at Yahoo's own rate ("USDEUR=X"): the same instrument
 * on another exchange is worth the same once converted.
 */
object Yahoo {
  private val isin = Regex("[A-Z]{2}[A-Z0-9]{9}[0-9]")
  private val json = Json { ignoreUnknownKeys = true }

  /** The symbol to ask for without a search: Trade Republic names crypto by its own symbol ("BTC"), Yahoo as "BTC-EUR". Null for an ISIN. */
  fun direct(key: String): String? = if (isin.matches(key)) null else key.uppercase() + "-EUR"

  fun searchUrl(isin: String) = "https://query2.finance.yahoo.com/v1/finance/search?q=${enc(isin)}&quotesCount=5&newsCount=0"

  fun chartUrl(symbol: String) = "https://query1.finance.yahoo.com/v8/finance/chart/${enc(symbol)}?interval=1d&range=1d"

  /** The FX symbol that turns [currency] into euro. */
  fun fx(currency: String) = "${currency}EUR=X"

  /** The first symbol a search found, or null. */
  fun firstSymbol(body: String): String? =
    runCatching { json.parseToJsonElement(body).jsonObject["quotes"]?.jsonArray?.firstNotNullOfOrNull { (it as? JsonObject)?.get("symbol")?.jsonPrimitive?.contentOrNull } }.getOrNull()

  /** A chart's last price and its currency; pence (GBp) come back as pounds. Null when the answer has neither. */
  fun price(body: String): Pair<Double, String>? =
    runCatching {
      val meta = json.parseToJsonElement(body).jsonObject["chart"]!!.jsonObject["result"]!!.jsonArray[0].jsonObject["meta"]!!.jsonObject
      val price = meta["regularMarketPrice"]!!.jsonPrimitive.doubleOrNull!!
      val currency = meta["currency"]!!.jsonPrimitive.contentOrNull!!
      if (currency == "GBp" || currency == "GBX") price / 100 to "GBP" else price to currency.uppercase()
    }.getOrNull()?.takeIf { it.first > 0 }

  /** A price in euro cents, at [toEur] euro per unit of its currency. */
  fun cents(price: Double, toEur: Double = 1.0): Long = Math.round(price * toEur * 100)

  private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
