package com.flipfinder.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Bundle
import android.os.SystemClock
import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import android.graphics.Paint as AndroidPaint
import androidx.compose.ui.geometry.Offset
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.Button as AndroidButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ProtocolException
import javax.net.ssl.SSLException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private const val WORKER_URL =
  "https://flipfinder-api.timsgleasman.workers.dev/"
private const val AMAZON_FEE_PERCENT = 15.0
private const val DEFAULT_DELIVERY_ZIP = "13440"
// Additional conservative title screening alongside marketplace adult-only flags.
private val excludedResearchProduct = Regex(
  """\b(?:firearm|firearms|ammunition|handgun|rifle|shotgun|gun|knife|knives|weapon|weapons|taser|pepper spray|vape|vaping|nicotine|tobacco|cigarette|cigar|alcohol|whiskey|whisky|vodka|beer|wine|cannabis|marijuana|thc|cbd|pornography|adult toy|sex toy|gambling|lottery|prescription|steroid|supplement|fireworks|explosive)\b""",
  RegexOption.IGNORE_CASE)
private fun excludedResearchTitle(value: String): Boolean = excludedResearchProduct.containsMatchIn(value)
private val scanSizes = listOf(10, 20, 30, 50, 100, 200, 300, 500)
private val hybridScanSizes = scanSizes + listOf(1000, 2000)
private data class WideHybridBudget(val catalogFamilies: Int, val initialPrices: Int,
  val ebaySearches: Int, val supplySearches: Int, val supplyDetails: Int,
  val supplyLookups: Int, val followUpPrices: Int, val additionalPages: Int)
private fun wideHybridBudget(limit: Int): WideHybridBudget? = when {
  limit >= 2000 -> WideHybridBudget(220, 640, 1150, 112, 160, 80, 120, 80)
  limit >= 1000 -> WideHybridBudget(160, 400, 700, 72, 100, 48, 80, 45)
  limit >= 500 -> WideHybridBudget(100, 240, 400, 48, 64, 32, 60, 30)
  limit >= 300 -> WideHybridBudget(72, 160, 270, 32, 40, 20, 40, 20)
  limit >= 200 -> WideHybridBudget(40, 120, 190, 24, 28, 14, 40, 12)
  limit >= 100 -> WideHybridBudget(28, 60, 100, 16, 16, 8, 20, 6)
  else -> null
}
private val targetDealSizes = listOf(5, 10, 25, 50, 100)
private val targetScanRoundSizes = listOf(50, 100, 200, 300, 500)
private const val TARGET_SCAN_WAVE_SIZE = 10
private const val EBAY_PAGE_MAX = 50
private const val SCAN_WAVE_SIZE = 50
private const val RESULT_DISPLAY_STEP = 10
private const val DISCOVERY_PAGE_SIZE = 20
private const val DAY_MS = 86_400_000L
private const val RECENT_LISTING_MS = DAY_MS
private const val MIN_HISTORY_DAYS = 2
private const val MAX_STORED_OBSERVATIONS = 100_000


val productCategories = listOf(
  "Electronics", "Toys & Games", "Tools & Home Improvement",
  "Home & Kitchen", "Clothing & Shoes", "Sports & Outdoors",
  "Collectibles", "Automotive", "Health & Beauty", "Other"
)

// Automatic discovery uses ordinary product keywords and actual eBay US category IDs.
// Each scan rotates product types. Quantity mode preferentially explores multi-unit titles.
private data class DiscoverySeed(val term: String, val categoryId: String)
private data class DiscoveryQuery(val keyword: String, val category: String, val categoryId: String? = null)
// Separate manual market lane: no predefined product-family keyword required.
// A broad intent is mandatory for top-level categories; verified child IDs may
// be browsed with no text. Bands are item-price ranges, not profit evidence.
private data class MarketCategory(val id: String, val child: Boolean)
private data class MarketSweepRequest(val category: String, val categoryId: String,
  val keyword: String, val minCents: Long, val maxCents: Long, val sort: String) {
  val label: String get() = if (keyword.isBlank()) "open category" else keyword
  val source: DiscoveryQuery get() = DiscoveryQuery("market $label $minCents-$maxCents $sort", category, categoryId)
  val query: DiscoveryQuery get() = DiscoveryQuery(keyword, category, categoryId)
}
private val marketCategories = mapOf(
  "Electronics" to listOf(MarketCategory("171961",true),MarketCategory("165",true),MarketCategory("182094",true),
    MarketCategory("31530",true),MarketCategory("15052",true),MarketCategory("48446",true)),
  "Toys & Games" to listOf(MarketCategory("180349",true),MarketCategory("220",false)),
  "Tools & Home Improvement" to listOf(MarketCategory("631",false),MarketCategory("159907",false)),
  "Home & Kitchen" to listOf(MarketCategory("20625",false),MarketCategory("11700",false)),
  "Clothing & Shoes" to listOf(MarketCategory("11450",false)),
  "Sports & Outdoors" to listOf(MarketCategory("888",false)),
  "Collectibles" to listOf(MarketCategory("13777",true),MarketCategory("1",false)),
  "Automotive" to listOf(MarketCategory("6030",true),MarketCategory("6028",false)),
  "Health & Beauty" to listOf(MarketCategory("11854",true),MarketCategory("26395",false)),
  "Other" to listOf(MarketCategory("58271",true),MarketCategory("14339",false),MarketCategory("1281",false))
)
private val marketPriceBands = listOf(1L to 1500L,1501L to 3500L,3501L to 7500L,
  7501L to 15000L,15001L to 30000L,30001L to 100000000L)
private fun marketSweepPlan(categories: List<String>, budget: Int, cursor: Int,
  minCents: Long = 1L, maxCents: Long = 100000000L): List<MarketSweepRequest> {
  val groups = categories.distinct().mapNotNull { category ->
    val selected = marketCategories[category] ?: return@mapNotNull null
    val plans = mutableListOf<MarketSweepRequest>()
    // Rotate price bands across categories, then sort and intent. Include
    // full high-price coverage and do not assume a cheap listing is profitable.
    val bandStart = Math.floorMod(cursor + productCategories.indexOf(category), marketPriceBands.size)
    val bands = marketPriceBands.drop(bandStart) + marketPriceBands.take(bandStart)
    val categoryStart = Math.floorMod(cursor, selected.size)
    val ids = selected.drop(categoryStart) + selected.take(categoryStart)
    val topTerms = if (category == "Automotive") listOf("genuine","lot","new","sealed")
      else listOf("sealed","lot","new","closeout")
    for (round in 0..3) for ((index, cat) in ids.withIndex()) for ((bandIndex, band) in bands.withIndex()) {
      val lo = maxOf(minCents,band.first); val hi = minOf(maxCents,band.second)
      if (hi < lo) continue
      val phase = Math.floorMod(cursor + bandIndex + index + round,4)
      val keyword = if (cat.child && round < 2) "" else topTerms[phase]
      val sort = if (Math.floorMod(cursor + bandIndex + round,2) == 0) "newlyListed" else "price"
      plans.add(MarketSweepRequest(category,cat.id,keyword,lo,hi,sort))
    }
    plans.distinct().takeIf { it.isNotEmpty() }
  }
  if (groups.isEmpty() || budget <= 0) return emptyList()
  val rotation = Math.floorMod(cursor,groups.size)
  val ordered = groups.drop(rotation) + groups.take(rotation)
  val out = mutableListOf<MarketSweepRequest>()
  for (i in 0 until (ordered.maxOfOrNull { it.size } ?: 0)) for (g in ordered) {
    g.getOrNull(i)?.let { out.add(it) }
    if (out.size >= budget) return out
  }
  return out
}
private fun marketKeywordFallback(plan: MarketSweepRequest, cursor: Int): MarketSweepRequest {
  val terms = if (plan.category == "Automotive") listOf("genuine","lot","new","sealed")
    else listOf("sealed","lot","new","closeout")
  val band = marketPriceBands.indexOfFirst { plan.minCents in it.first..it.second }.coerceAtLeast(0)
  return plan.copy(keyword = terms[Math.floorMod(cursor + band + plan.categoryId.hashCode(), terms.size)])
}
private fun marketKeywordRequired(error: Exception): Boolean =
  error is WorkerRequestException && !error.throttled && error.upstreamStatus == 409 &&
    error.message.orEmpty().contains("Top level category browsing is not allowed", ignoreCase = true)

private fun marketSupplyPages(total: Int): Int =
  if (total <= 1) 0 else minOf(total - 1,maxOf(1,(total * 60 + 50) / 100))
private fun marketSupplyDetails(limit: Int): Int = minOf(160,maxOf(1,(limit * 48) / 100))
private fun marketSupplyLookups(limit: Int): Int = minOf(96,maxOf(1,(limit * 30) / 100))
private val discoverySeeds = mapOf(
  "Electronics" to listOf(
    DiscoverySeed("USB cable", "293"), DiscoverySeed("HDMI cable", "293"),
    DiscoverySeed("keyboard cover", "58058"), DiscoverySeed("phone case", "9394"),
    DiscoverySeed("mouse pad", "58058"), DiscoverySeed("screen protector", "9394")),
  "Toys & Games" to listOf(
    DiscoverySeed("board game", "220"), DiscoverySeed("jigsaw puzzle", "220"),
    DiscoverySeed("building blocks", "220"), DiscoverySeed("toy cars", "220"),
    DiscoverySeed("card game for kids", "220"), DiscoverySeed("wooden puzzle", "220")),
  "Tools & Home Improvement" to listOf(
    DiscoverySeed("tool organizer", "631"), DiscoverySeed("paint brush", "631"),
    DiscoverySeed("drawer organizer", "159907"), DiscoverySeed("furniture felt pads", "159907"),
    DiscoverySeed("storage hooks", "159907"), DiscoverySeed("sanding block", "631")),
  "Home & Kitchen" to listOf(
    DiscoverySeed("food storage containers", "20625"), DiscoverySeed("coffee filters", "20625"),
    DiscoverySeed("baking mat", "20625"), DiscoverySeed("kitchen towel", "20625"),
    DiscoverySeed("pillowcase", "11700"), DiscoverySeed("microfiber cloth", "11700")),
  "Clothing & Shoes" to listOf(
    DiscoverySeed("socks", "11450"), DiscoverySeed("gloves winter", "11450"),
    DiscoverySeed("shoe laces", "11450"), DiscoverySeed("cotton t shirt", "11450"),
    DiscoverySeed("beanie", "11450"), DiscoverySeed("fabric belt", "11450")),
  "Sports & Outdoors" to listOf(
    DiscoverySeed("tennis balls", "888"), DiscoverySeed("golf balls", "888"),
    DiscoverySeed("yoga mat", "888"), DiscoverySeed("sports towel", "888"),
    DiscoverySeed("badminton shuttlecocks", "888"), DiscoverySeed("basketball", "888")),
  "Collectibles" to listOf(
    DiscoverySeed("postcard", "1"), DiscoverySeed("collectible ornament", "1"),
    DiscoverySeed("decorative figurine", "1"), DiscoverySeed("refrigerator magnet", "1"),
    DiscoverySeed("collectible pin", "1"), DiscoverySeed("souvenir keychain", "1")),
  "Automotive" to listOf(
    DiscoverySeed("car cup holder", "6028"), DiscoverySeed("car seat organizer", "6028"),
    DiscoverySeed("car floor mat", "6028"), DiscoverySeed("microfiber car towel", "6028"),
    DiscoverySeed("car sun shade", "6028"), DiscoverySeed("car storage organizer", "6028")),
  "Health & Beauty" to listOf(
    DiscoverySeed("hair styling putty", "26395"), DiscoverySeed("shampoo", "26395"),
    DiscoverySeed("hair brush", "26395"), DiscoverySeed("hair clips", "26395"),
    DiscoverySeed("bar soap", "26395"), DiscoverySeed("washcloth", "26395")),
  "Other" to listOf(
    DiscoverySeed("pencils", "25298"), DiscoverySeed("notebooks", "25298"),
    DiscoverySeed("craft felt", "14339"), DiscoverySeed("scrapbook paper", "14339"),
    DiscoverySeed("pet brush", "1281"), DiscoverySeed("pet toy balls", "1281"))
)
private val extraDiscoverySeeds = mapOf(
  "Electronics" to listOf(DiscoverySeed("charging cable", "293"), DiscoverySeed("cable clips", "293"), DiscoverySeed("laptop sleeve", "58058"), DiscoverySeed("webcam cover", "58058"), DiscoverySeed("USB hub", "58058"), DiscoverySeed("tablet stand", "9394")),
  "Toys & Games" to listOf(DiscoverySeed("dominoes", "220"), DiscoverySeed("foam puzzle", "220"), DiscoverySeed("toy animals", "220"), DiscoverySeed("drawing stencil", "220"), DiscoverySeed("educational flash cards", "220"), DiscoverySeed("marbles game", "220")),
  "Tools & Home Improvement" to listOf(DiscoverySeed("measuring tape", "631"), DiscoverySeed("paint roller cover", "631"), DiscoverySeed("cabinet knob", "159907"), DiscoverySeed("shelf liner", "159907"), DiscoverySeed("furniture sliders", "159907"), DiscoverySeed("picture hanging hooks", "159907")),
  "Home & Kitchen" to listOf(DiscoverySeed("silicone spatula", "20625"), DiscoverySeed("dish drying mat", "20625"), DiscoverySeed("measuring cups", "20625"), DiscoverySeed("tea towels", "20625"), DiscoverySeed("bath mat", "11700"), DiscoverySeed("laundry bags", "11700")),
  "Clothing & Shoes" to listOf(DiscoverySeed("cotton handkerchief", "11450"), DiscoverySeed("shoe inserts", "11450"), DiscoverySeed("winter scarf", "11450"), DiscoverySeed("headband", "11450"), DiscoverySeed("rain hat", "11450"), DiscoverySeed("ankle socks", "11450")),
  "Sports & Outdoors" to listOf(DiscoverySeed("table tennis balls", "888"), DiscoverySeed("pickleball balls", "888"), DiscoverySeed("swim cap", "888"), DiscoverySeed("sports cones", "888"), DiscoverySeed("exercise mat", "888"), DiscoverySeed("sports bag", "888")),
  "Collectibles" to listOf(DiscoverySeed("collectible patches", "1"), DiscoverySeed("decorative magnets", "1"), DiscoverySeed("miniature figurines", "1"), DiscoverySeed("souvenir spoon", "1"), DiscoverySeed("decorative tin", "1"), DiscoverySeed("vintage postcard set", "1")),
  "Automotive" to listOf(DiscoverySeed("car trash bag", "6028"), DiscoverySeed("seat belt pad", "6028"), DiscoverySeed("cup holder insert", "6028"), DiscoverySeed("car detailing cloth", "6028"), DiscoverySeed("trunk organizer", "6028"), DiscoverySeed("car document holder", "6028")),
  "Health & Beauty" to listOf(DiscoverySeed("comb set", "26395"), DiscoverySeed("soap holder", "26395"), DiscoverySeed("bath sponge", "26395"), DiscoverySeed("shower cap", "26395"), DiscoverySeed("hair ties", "26395"), DiscoverySeed("toothbrush holder", "26395")),
  "Other" to listOf(DiscoverySeed("index cards", "25298"), DiscoverySeed("pencil case", "25298"), DiscoverySeed("craft stickers", "14339"), DiscoverySeed("yarn", "14339"), DiscoverySeed("pet food mat", "1281"), DiscoverySeed("pet grooming comb", "1281"))
)

// Profit discovery is a hypothesis, not a claim that any specific brand is profitable.
// Known product families, replenishable items and identity-rich products are better
// starting points for barcode/model comparison than extremely broad generic terms.
private val profitDiscoverySeeds = mapOf(
  "Electronics" to listOf(
    DiscoverySeed("Logitech mouse", "58058"), DiscoverySeed("SanDisk memory card", "293"),
    DiscoverySeed("Brother genuine toner", "58058"), DiscoverySeed("Epson ink cartridge", "58058"),
    DiscoverySeed("Belkin charger", "9394"), DiscoverySeed("HP genuine ink", "58058")),
  "Toys & Games" to listOf(
    DiscoverySeed("LEGO sealed set", "220"), DiscoverySeed("Hot Wheels sealed", "220"),
    DiscoverySeed("Melissa Doug puzzle", "220"), DiscoverySeed("Ravensburger puzzle", "220"),
    DiscoverySeed("Playmobil set", "220"), DiscoverySeed("Hasbro board game", "220")),
  "Tools & Home Improvement" to listOf(
    DiscoverySeed("3M sanding discs", "631"), DiscoverySeed("Bosch drill bits", "631"),
    DiscoverySeed("DeWalt sanding sheets", "631"), DiscoverySeed("Scotch furniture pads", "159907"),
    DiscoverySeed("Command replacement strips", "159907"), DiscoverySeed("Frost King weatherstrip", "159907")),
  "Home & Kitchen" to listOf(
    DiscoverySeed("Swiffer refills", "11700"), DiscoverySeed("Bissell vacuum bags", "11700"),
    DiscoverySeed("Brita replacement filters", "20625"), DiscoverySeed("Melitta coffee filters", "20625"),
    DiscoverySeed("OXO kitchen tools", "20625"), DiscoverySeed("Rubbermaid containers", "20625")),
  "Clothing & Shoes" to listOf(
    DiscoverySeed("Hanes socks", "11450"), DiscoverySeed("Gold Toe socks", "11450"),
    DiscoverySeed("Fruit of the Loom socks", "11450"), DiscoverySeed("Carhartt beanie", "11450"),
    DiscoverySeed("Dickies socks", "11450"), DiscoverySeed("Dr Scholls insoles", "11450")),
  "Sports & Outdoors" to listOf(
    DiscoverySeed("Penn tennis balls", "888"), DiscoverySeed("Wilson tennis balls", "888"),
    DiscoverySeed("Titleist golf balls", "888"), DiscoverySeed("Callaway golf balls", "888"),
    DiscoverySeed("Franklin pickleball balls", "888"), DiscoverySeed("Yonex shuttlecocks", "888")),
  "Collectibles" to listOf(
    DiscoverySeed("Hallmark ornament boxed", "1"), DiscoverySeed("Funko Pop boxed", "1"),
    DiscoverySeed("Department 56 ornament", "1"), DiscoverySeed("Disney collectible figurine", "1"),
    DiscoverySeed("Hallmark keepsake", "1"), DiscoverySeed("Enesco figurine boxed", "1")),
  "Automotive" to listOf(
    DiscoverySeed("Bosch wiper blades", "6028"), DiscoverySeed("Rain-X wiper blades", "6028"),
    DiscoverySeed("FRAM cabin air filter", "6028"), DiscoverySeed("Meguiars microfiber towel", "6028"),
    DiscoverySeed("3M automotive detailing pads", "6028"), DiscoverySeed("STP air filter", "6028")),
  "Health & Beauty" to listOf(
    DiscoverySeed("Old Spice deodorant", "26395"), DiscoverySeed("Dove bar soap", "26395"),
    DiscoverySeed("Tigi hair styling", "26395"), DiscoverySeed("Burt Bees lip balm", "26395"),
    DiscoverySeed("Olay body wash", "26395"), DiscoverySeed("Neutrogena facial cleanser", "26395")),
  "Other" to listOf(
    DiscoverySeed("Pilot G2 pens", "25298"), DiscoverySeed("Sharpie markers", "25298"),
    DiscoverySeed("Avery labels", "25298"), DiscoverySeed("Crayola colored pencils", "14339"),
    DiscoverySeed("Fiskars craft punch", "14339"), DiscoverySeed("Kong dog toy", "1281"))
)
private val expandedDiscoverySeeds = mapOf(
  "Electronics" to listOf(
    DiscoverySeed("Brother label printer rolls", "58058"),
    DiscoverySeed("Casio calculator", "58058"),
    DiscoverySeed("Epson maintenance box", "58058"),
    DiscoverySeed("Fujitsu scanner consumables", "58058"),
    DiscoverySeed("Logitech presentation remote", "58058"),
    DiscoverySeed("Kensington trackball", "58058"),
    DiscoverySeed("TP Link network switch", "58058"),
    DiscoverySeed("Netgear WiFi adapter", "58058"),
    DiscoverySeed("Anker card reader", "58058"),
    DiscoverySeed("Sony camera battery charger", "58058"),
    DiscoverySeed("Wacom pen nibs", "58058"),
    DiscoverySeed("Canon photo paper", "58058"),
    DiscoverySeed("Zebra thermal labels", "58058"),
    DiscoverySeed("Dymo label printer refill", "58058"),
    DiscoverySeed("Texas Instruments graphing calculator accessories", "58058"),
    DiscoverySeed("Panasonic cordless phone battery", "58058"),
    DiscoverySeed("Verbatim optical media", "58058"),
    DiscoverySeed("StarTech adapter", "58058")),
  "Toys & Games" to listOf(
    DiscoverySeed("ThinkFun Rush Hour game", "220"),
    DiscoverySeed("Melissa Doug wooden train", "220"),
    DiscoverySeed("Schleich animal figurines", "220"),
    DiscoverySeed("Brio railway track", "220"),
    DiscoverySeed("Ravensburger 3D puzzle", "220"),
    DiscoverySeed("Exploding Kittens card game", "220"),
    DiscoverySeed("Gamewright card game", "220"),
    DiscoverySeed("Learning Resources math counters", "220"),
    DiscoverySeed("Kinetic Sand play set", "220"),
    DiscoverySeed("Crayola Color Wonder", "220"),
    DiscoverySeed("Perler bead kit", "220"),
    DiscoverySeed("Bananagrams game", "220"),
    DiscoverySeed("Fisher Price Little People set", "220"),
    DiscoverySeed("Mattel Uno game", "220"),
    DiscoverySeed("Playmobil accessories sealed", "220"),
    DiscoverySeed("Hape wooden toys", "220"),
    DiscoverySeed("Briarpatch board game", "220"),
    DiscoverySeed("Sassy baby toy", "220")),
  "Tools & Home Improvement" to listOf(
    DiscoverySeed("Kreg pocket hole plugs", "631"),
    DiscoverySeed("Loctite threadlocker", "631"),
    DiscoverySeed("Gorilla mounting tape", "631"),
    DiscoverySeed("Makita sanding belts", "631"),
    DiscoverySeed("Irwin drill bit set", "631"),
    DiscoverySeed("Klein cable ties", "631"),
    DiscoverySeed("Dremel polishing wheels", "631"),
    DiscoverySeed("Festool sanding discs", "631"),
    DiscoverySeed("Wooster paint roller", "631"),
    DiscoverySeed("Purdy paint brush", "631"),
    DiscoverySeed("Norton abrasive discs", "631"),
    DiscoverySeed("OOK picture hanging kit", "631"),
    DiscoverySeed("Duck weather seal", "631"),
    DiscoverySeed("GE appliance light bulb", "631"),
    DiscoverySeed("Leviton wallplate", "631"),
    DiscoverySeed("Lutron wall switch", "631"),
    DiscoverySeed("M-D door sweep", "631"),
    DiscoverySeed("Howard wood care", "631")),
  "Home & Kitchen" to listOf(
    DiscoverySeed("Zojirushi replacement gasket", "20625"),
    DiscoverySeed("Nespresso descaling kit", "20625"),
    DiscoverySeed("Cuisinart coffee filter", "20625"),
    DiscoverySeed("Hamilton Beach water filter", "20625"),
    DiscoverySeed("KitchenAid mixer accessories", "20625"),
    DiscoverySeed("OXO replacement brush heads", "20625"),
    DiscoverySeed("Nordic Ware baking pan", "20625"),
    DiscoverySeed("Pyrex food storage lid", "20625"),
    DiscoverySeed("Ball canning jar lids", "20625"),
    DiscoverySeed("Ziploc vacuum sealer bags", "20625"),
    DiscoverySeed("Hefty storage bags", "20625"),
    DiscoverySeed("Glad food wrap", "20625"),
    DiscoverySeed("Fellowes air purifier filter", "20625"),
    DiscoverySeed("Honeywell air purifier filter", "20625"),
    DiscoverySeed("Bona hardwood floor mop refill", "20625"),
    DiscoverySeed("Libman mop refill", "20625"),
    DiscoverySeed("Miele vacuum bags", "20625"),
    DiscoverySeed("Sodastream bottle", "20625")),
  "Clothing & Shoes" to listOf(
    DiscoverySeed("Thorlos running socks", "11450"),
    DiscoverySeed("Balega running socks", "11450"),
    DiscoverySeed("Darn Tough wool socks", "11450"),
    DiscoverySeed("Wigwam hiking socks", "11450"),
    DiscoverySeed("Skechers insoles", "11450"),
    DiscoverySeed("Superfeet insoles", "11450"),
    DiscoverySeed("Spenco insoles", "11450"),
    DiscoverySeed("Hickory shoe trees", "11450"),
    DiscoverySeed("Kiwi shoe polish", "11450"),
    DiscoverySeed("Sof Sole shoe cleaner", "11450"),
    DiscoverySeed("Jobst compression socks", "11450"),
    DiscoverySeed("Hanes womens socks", "11450"),
    DiscoverySeed("Russell athletic socks", "11450"),
    DiscoverySeed("Carhartt thermal socks", "11450"),
    DiscoverySeed("Dockers dress socks", "11450"),
    DiscoverySeed("Champion athletic socks", "11450"),
    DiscoverySeed("Frogg Toggs rain poncho", "11450"),
    DiscoverySeed("Heat Holders socks", "11450")),
  "Sports & Outdoors" to listOf(
    DiscoverySeed("Gamma tennis overgrip", "888"),
    DiscoverySeed("Babolat tennis string", "888"),
    DiscoverySeed("HEAD tennis grip", "888"),
    DiscoverySeed("Wilson racket dampener", "888"),
    DiscoverySeed("Pride golf tees", "888"),
    DiscoverySeed("FootJoy golf glove", "888"),
    DiscoverySeed("Bridgestone golf balls", "888"),
    DiscoverySeed("Srixon golf balls", "888"),
    DiscoverySeed("Stiga table tennis balls", "888"),
    DiscoverySeed("JOOLA table tennis paddle case", "888"),
    DiscoverySeed("Dunlop squash balls", "888"),
    DiscoverySeed("Speedo swim caps", "888"),
    DiscoverySeed("TYR swim goggles", "888"),
    DiscoverySeed("Aqua Sphere goggles", "888"),
    DiscoverySeed("Coleman lantern mantles", "888"),
    DiscoverySeed("Nalgene water bottle cap", "888"),
    DiscoverySeed("CamelBak bite valve", "888"),
    DiscoverySeed("Park Tool bicycle accessories", "888")),
  "Collectibles" to listOf(
    DiscoverySeed("Department 56 village accessories", "1"),
    DiscoverySeed("Lenox ornament boxed", "1"),
    DiscoverySeed("Jim Shore figurine boxed", "1"),
    DiscoverySeed("Precious Moments figurine boxed", "1"),
    DiscoverySeed("Waterford ornament boxed", "1"),
    DiscoverySeed("Swarovski ornament boxed", "1"),
    DiscoverySeed("Hallmark Star Wars ornament", "1"),
    DiscoverySeed("Hallmark miniature ornament", "1"),
    DiscoverySeed("Willow Tree figurine boxed", "1"),
    DiscoverySeed("Enesco Disney Traditions", "1"),
    DiscoverySeed("Royal Doulton figurine boxed", "1"),
    DiscoverySeed("Ultra Pro binder pages", "1"),
    DiscoverySeed("BCW coin holders", "1"),
    DiscoverySeed("BCW comic boards", "1"),
    DiscoverySeed("Ultra Pro sleeves", "1"),
    DiscoverySeed("Topps sealed trading cards", "1"),
    DiscoverySeed("Donruss sealed cards", "1"),
    DiscoverySeed("Pokemon sealed card accessories", "1")),
  "Automotive" to listOf(
    DiscoverySeed("WIX cabin air filter", "6028"),
    DiscoverySeed("ACDelco oil filter", "6028"),
    DiscoverySeed("Motorcraft oil filter", "6028"),
    DiscoverySeed("Mobil 1 oil filter", "6028"),
    DiscoverySeed("Purolator oil filter", "6028"),
    DiscoverySeed("Denso wiper blade", "6028"),
    DiscoverySeed("Michelin wiper blade", "6028"),
    DiscoverySeed("Trico wiper blade", "6028"),
    DiscoverySeed("K&N cabin filter", "6028"),
    DiscoverySeed("Bosch spark plug", "6028"),
    DiscoverySeed("NGK spark plug", "6028"),
    DiscoverySeed("Lisle automotive tool", "6028"),
    DiscoverySeed("Meguiars polishing pad", "6028"),
    DiscoverySeed("Mothers detailing brush", "6028"),
    DiscoverySeed("3D car care microfiber", "6028"),
    DiscoverySeed("Chemical Guys buffing pad", "6028"),
    DiscoverySeed("Armor All cleaning wipes", "6028"),
    DiscoverySeed("Rain X windshield treatment", "6028")),
  "Health & Beauty" to listOf(
    DiscoverySeed("Conair hair clips", "26395"),
    DiscoverySeed("Scunci hair elastics", "26395"),
    DiscoverySeed("Goody hair brush", "26395"),
    DiscoverySeed("Revlon eyelash curler", "26395"),
    DiscoverySeed("Tweezerman tweezers", "26395"),
    DiscoverySeed("Denman hair brush", "26395"),
    DiscoverySeed("Cetaphil cleansing bar", "26395"),
    DiscoverySeed("Vanicream cleansing bar", "26395"),
    DiscoverySeed("Basis soap bar", "26395"),
    DiscoverySeed("Aveeno body wash", "26395"),
    DiscoverySeed("Irish Spring bar soap", "26395"),
    DiscoverySeed("Suave shampoo", "26395"),
    DiscoverySeed("Mitchum deodorant", "26395"),
    DiscoverySeed("Secret deodorant", "26395"),
    DiscoverySeed("Degree deodorant", "26395"),
    DiscoverySeed("Dove shampoo", "26395"),
    DiscoverySeed("Olay cleansing cloths", "26395"),
    DiscoverySeed("Neutrogena makeup remover", "26395")),
  "Other" to listOf(
    DiscoverySeed("Pentel mechanical pencil refills", "25298"),
    DiscoverySeed("Paper Mate eraser", "25298"),
    DiscoverySeed("Prismacolor colored pencils", "25298"),
    DiscoverySeed("Staedtler pencil set", "25298"),
    DiscoverySeed("Tombow correction tape", "25298"),
    DiscoverySeed("Bic Wite Out", "25298"),
    DiscoverySeed("Sakura Pigma Micron pens", "25298"),
    DiscoverySeed("Expo dry erase erasers", "25298"),
    DiscoverySeed("Zebra mildliner markers", "25298"),
    DiscoverySeed("Fellowes laminating pouches", "25298"),
    DiscoverySeed("Swingline staples", "25298"),
    DiscoverySeed("Bostitch staples", "25298"),
    DiscoverySeed("Avery binder dividers", "25298"),
    DiscoverySeed("Post it index flags", "25298"),
    DiscoverySeed("Scotch tape dispensers", "25298"),
    DiscoverySeed("Elmers glue sticks", "25298"),
    DiscoverySeed("UHU glue stick", "25298"),
    DiscoverySeed("Faber Castell graphite pencils", "25298"))
)

private fun discoverySeedPool(category: String, profitMode: Boolean): List<DiscoverySeed> =
  (if (profitMode) profitDiscoverySeeds[category].orEmpty() + discoverySeeds.getValue(category)
  else discoverySeeds.getValue(category) + extraDiscoverySeeds[category].orEmpty()) +
    expandedDiscoverySeeds[category].orEmpty()

private data class ProfitYield(val samples: Double, val reward: Double) {
  // A neutral prior limits the effect of lucky first results.
  val score: Double get() = (reward + 0.5) / (samples + 5.0)
  val proven: Boolean get() = samples >= 4.0 && reward > 0.0
}
private fun profitLearningKey(source: String): String =
  "freshDiscoveryV3|$source"
private fun profitYield(context: Context, source: String): ProfitYield {
  val p = discoveryPrefs(context)
  val key = profitLearningKey(source)
  val n = p.getFloat("profitN:$key", 0f).toDouble().coerceAtLeast(0.0)
  val reward = p.getFloat("profitReward:$key", 0f).toDouble().coerceIn(0.0, n)
  return ProfitYield(n, reward)
}

private fun discoveryPrefs(context: Context) =
  context.getSharedPreferences("FlipFinderDiscoveryV2", Context.MODE_PRIVATE)

private const val DISCOVERY_COOLDOWN_MS = 7L * DAY_MS
private fun familyVisitedAt(context: Context, lane: String, query: DiscoveryQuery): Long =
  discoveryPrefs(context).getLong("freshFamilyV1:$lane:${discoveryKey(query)}", 0L)

private fun noteFamilyVisit(context: Context, lane: String, query: DiscoveryQuery) {
  discoveryPrefs(context).edit().putLong("freshFamilyV1:$lane:${discoveryKey(query)}", System.currentTimeMillis()).apply()
}

// Actual completed listing checks only; skipped summaries do not extend the cooldown.
// Seed from retained discovery history and dated archives on upgrade; actual
// completed listing checks refresh the new cache across modes and restarts.
private fun readDiscoveryCooldown(context: Context, now: Long): Map<String, Long> {
  val found = mutableMapOf<String, Long>()
  fun add(key: String, at: Long) {
    if (at !in (now - DISCOVERY_COOLDOWN_MS)..now) return
    val id = discoveryListingIdentity(key) ?: return
    found[id] = maxOf(found[id] ?: 0L, at)
  }
  for (key in listOf("freshVerifiedV1", KNOWN_LISTING_KEY)) {
    val raw = discoveryPrefs(context).getString(key, "{}") ?: "{}"
    val rows = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    val keys = rows.keys()
    while (keys.hasNext()) { val id = keys.next(); add(id, rows.optLong(id, 0L)) }
  }
  runCatching { loadScanHistory(context) }.getOrDefault(emptyList()).forEach {
    discoveryListingIdentity(it.key, it.ebayUrl)?.let { id -> add(id, it.timestamp) }
  }
  return found
}

private fun recordDiscoveryCooldown(context: Context, verified: Collection<String>) {
  if (verified.isEmpty()) return
  val now = System.currentTimeMillis()
  val seen = readDiscoveryCooldown(context, now).toMutableMap()
  for (key in verified) discoveryListingIdentity(key)?.let { seen[it] = now }
  val data = JSONObject()
  seen.entries.sortedByDescending { it.value }.take(35_000).forEach { data.put(it.key, it.value) }
  discoveryPrefs(context).edit().putString("freshVerifiedV1", data.toString()).apply()
}

private fun coolingDiscoveryListing(listing: EbayListing, recent: Map<String, Long>): Boolean =
  discoveryListingIdentity(listingKey(listing), listing.url)?.let { it in recent } == true

// First four available pages are visited cyclically. Use the same chosen
// offset throughout a scan (including a prefetched page and sibling ASINs).
private class FreshPageRotation(private val context: Context, private val enabled: Boolean) {
  private val memoryKey = "freshPagePositionsV1"
  private val stored = if (enabled) runCatching {
    JSONObject(discoveryPrefs(context).getString(memoryKey, "{}") ?: "{}")
  }.getOrDefault(JSONObject()) else JSONObject()
  private val initial = mutableMapOf<String, Int>()
  private val next = mutableMapOf<String, Int>()
  private fun key(lane: String, query: DiscoveryQuery, pageSize: Int): String =
    "$lane:$pageSize:${discoveryKey(query)}"
  fun offset(lane: String, query: DiscoveryQuery, pageSize: Int): Int {
    if (!enabled) return 0
    val key = key(lane, query, pageSize)
    return initial.getOrPut(key) {
      val entry = stored.optJSONObject(key)
      val now = System.currentTimeMillis()
      val at = entry?.optLong("at", 0L) ?: 0L
      val value = entry?.optInt("offset", 0) ?: 0
      value.takeIf { at in (now - 30L * DAY_MS)..now && it in 0..(3 * pageSize) && it % pageSize == 0 } ?: 0
    }
  }
  fun observed(lane: String, query: DiscoveryQuery, pageSize: Int, offset: Int, page: EbaySearchPage) {
    if (!enabled || offset != this.offset(lane, query, pageSize)) return
    val key = key(lane, query, pageSize)
    next[key] = if (page.hasMore && offset < 3 * pageSize) offset + pageSize else 0
  }
  fun save() {
    if (next.isEmpty()) return
    val now = System.currentTimeMillis()
    next.forEach { (key, offset) -> stored.put(key, JSONObject().put("offset", offset).put("at", now)) }
    val active = mutableListOf<Pair<String, Long>>()
    val keys = stored.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      val at = stored.optJSONObject(key)?.optLong("at", 0L) ?: 0L
      if (at in (now - 30L * DAY_MS)..now) active.add(key to at)
    }
    val bounded = JSONObject()
    active.sortedByDescending { it.second }.take(6000).forEach { (key, _) ->
      bounded.put(key, stored.optJSONObject(key))
    }
    discoveryPrefs(context).edit().putString(memoryKey, bounded.toString()).apply()
  }
}

private fun discoveryKey(q: DiscoveryQuery): String = "${q.category}|${q.categoryId}|${q.keyword}"
private fun hybridFamilyEvidence(context: Context, source: DiscoveryQuery): ProfitYield {
  val p = discoveryPrefs(context)
  val key = discoveryKey(source)
  val n = p.getFloat("hybridIdentityFreshN:$key", 0f).toDouble().coerceAtLeast(0.0)
  val hits = p.getFloat("hybridIdentityFreshHit:$key", 0f).toDouble().coerceIn(0.0, n)
  return ProfitYield(n, hits)
}

// Hybrid allocates search pages within the existing Browse allowance, not
// three separate full scans. Compare completed runs under comparable filters.
private data class HybridLaneEvidence(
  val runs: Int = 0, val supplyRequests: Int = 0, val reverseRequests: Int = 0,
  val supplyDeals: Int = 0, val reverseDeals: Int = 0
) {
  fun supplyPercent(): Int {
    if (runs < 3 || supplyRequests < 40 || reverseRequests < 40 || supplyDeals + reverseDeals < 2) return 25
    val supply = supplyDeals.toDouble() / supplyRequests
    val reverse = reverseDeals.toDouble() / reverseRequests
    return when {
      supply > reverse * 1.5 && supplyDeals >= 2 -> 35
      reverse > supply * 1.5 && reverseDeals >= 2 -> 15
      else -> 25
    }
  }
  fun next(supply: Int, reverse: Int, supplyHits: Int, reverseHits: Int): HybridLaneEvidence {
    val divisor = if (supplyRequests + reverseRequests >= 100000) 2 else 1
    return HybridLaneEvidence(minOf(10000, runs + 1),
      supplyRequests / divisor + supply, reverseRequests / divisor + reverse,
      supplyDeals / divisor + supplyHits, reverseDeals / divisor + reverseHits)
  }
}
private fun hybridSupplyPages(total: Int, percent: Int): Int =
  if (total <= 1) 0 else minOf(total - 1, maxOf(1, (total * percent.coerceIn(15, 35) + 50) / 100))

private fun hybridLaneSignature(config: ScanConfig): String =
  listOf(config.queries.map { it.category }.distinct().sorted().joinToString("|"),
    config.targetCriteria.toString(), config.fbaExtra, config.extraCosts, config.deliveryZip,
    config.usOriginOnly, config.cloudCandidates, config.cloudDiscovery, config.scarcityDiscovery,
    // Don't compare wide searches against tiny pilot runs.
    config.limit >= 100, "eligibility_approval_included_fresh_v3").joinToString("|")

private fun loadHybridLaneEvidence(context: Context, signature: String): HybridLaneEvidence {
  val p = discoveryPrefs(context)
  if (p.getString("hybridLaneSignatureV1", "") != signature) return HybridLaneEvidence()
  return HybridLaneEvidence(p.getInt("hybridLaneRunsV1", 0).coerceAtLeast(0),
    p.getInt("hybridLaneSupplyRequestsV1", 0).coerceAtLeast(0),
    p.getInt("hybridLaneReverseRequestsV1", 0).coerceAtLeast(0),
    p.getInt("hybridLaneSupplyDealsV1", 0).coerceAtLeast(0),
    p.getInt("hybridLaneReverseDealsV1", 0).coerceAtLeast(0))
}
private fun saveHybridLaneEvidence(context: Context, signature: String, e: HybridLaneEvidence) {
  discoveryPrefs(context).edit().putString("hybridLaneSignatureV1", signature)
    .putInt("hybridLaneRunsV1", e.runs)
    .putInt("hybridLaneSupplyRequestsV1", e.supplyRequests)
    .putInt("hybridLaneReverseRequestsV1", e.reverseRequests)
    .putInt("hybridLaneSupplyDealsV1", e.supplyDeals)
    .putInt("hybridLaneReverseDealsV1", e.reverseDeals).apply()
}

private fun initialDiscoveryOffset(context: Context, q: DiscoveryQuery): Int =
  discoveryPrefs(context).getInt("offset:${discoveryKey(q)}", 0).let {
    if (it in 0..9990 && it % DISCOVERY_PAGE_SIZE == 0) it else 0
  }

private fun automaticDiscovery(
  context: Context, categories: Set<String>, limit: Int, quantityMode: Boolean,
  completeCycle: Boolean = false, profitMode: Boolean = true
): List<DiscoveryQuery> {
  val prefs = discoveryPrefs(context)
  val selected = productCategories.filter { it in categories && it in discoverySeeds }
  if (selected.isEmpty()) return emptyList()
  val rotationKey = if (profitMode) "profitRotation" else "rotation"
  val rotationCount = prefs.getInt(rotationKey, 0) and Int.MAX_VALUE
  val rotation = rotationCount % selected.size
  val ordered = selected.drop(rotation) + selected.take(rotation)
  val variants = if (quantityMode) listOf("lot", "", "pack", "multipack") else listOf("")
  val streamsPerCategory = when {
    completeCycle -> selected.maxOf { discoverySeedPool(it, profitMode).size * variants.size }
    // Inspect more independent sources before spending Amazon calls, even in small scans.
    profitMode -> when {
      limit >= selected.size * 40 -> 5
      limit >= selected.size * 15 -> 3
      else -> 2
    }
    limit >= selected.size * 40 -> 4
    limit >= selected.size * 20 -> 2
    else -> 1
  }
  val streams = ordered.associateWith { category ->
    val seeds = discoverySeedPool(category, profitMode)
    val cycle = seeds.size * variants.size
    val cursorKey = if (profitMode) "profitSeed:$category" else "seed:$category"
    val cursor = (prefs.getInt(cursorKey, 0) and Int.MAX_VALUE) % cycle
    val rotated = (0 until cycle).map { stream ->
      val index = (cursor + stream) % cycle
      val seed = seeds[index % seeds.size]
      val variant = variants[(index / seeds.size + index % variants.size) % variants.size]
      val term = if (variant.isBlank()) seed.term else "${seed.term} $variant"
      DiscoveryQuery(term, category, seed.categoryId)
    }.distinctBy { discoveryKey(it) }
    if (!profitMode) rotated else {
      val stats = rotated.associateWith { profitYield(context, discoveryKey(it)) }
      val winners = rotated.filter { stats.getValue(it).proven }
        .sortedByDescending { stats.getValue(it).score }
      // Alternate proven keywords and rotating exploration. A completely new
      // query pool still works on the first scan; a losing keyword is not banned.
      val result = mutableListOf<DiscoveryQuery>()
      val seen = mutableSetOf<DiscoveryQuery>()
      var a = 0
      var b = 0
      var exploit = rotationCount % 3 != 2
      while (result.size < rotated.size) {
        while (a < winners.size && winners[a] in seen) a++
        while (b < rotated.size && rotated[b] in seen) b++
        val next = when {
          exploit && a < winners.size -> winners[a++]
          b < rotated.size -> rotated[b++]
          a < winners.size -> winners[a++]
          else -> break
        }
        if (seen.add(next)) result.add(next)
        exploit = !exploit
      }
      result
    }
  }
  return (0 until streamsPerCategory).flatMap { stream ->
    ordered.mapNotNull { category -> streams.getValue(category).getOrNull(stream) }
  }.distinctBy { discoveryKey(it) }
}

private fun advanceDiscoveryRotation(context: Context, queries: List<DiscoveryQuery>, quantityMode: Boolean,
    profitMode: Boolean) {
  val prefs = discoveryPrefs(context)
  val edit = prefs.edit()
  val rotationKey = if (profitMode) "profitRotation" else "rotation"
  edit.putInt(rotationKey, ((prefs.getInt(rotationKey, 0) and Int.MAX_VALUE) + 1) % 100_000)
  queries.groupingBy { it.category }.eachCount().forEach { (category, count) ->
    val cycle = discoverySeedPool(category, profitMode).size * if (quantityMode) 4 else 1
    val cursorKey = if (profitMode) "profitSeed:$category" else "seed:$category"
    val old = (prefs.getInt(cursorKey, 0) and Int.MAX_VALUE) % cycle
    edit.putInt(cursorKey, (old + count) % cycle)
  }
  edit.apply()
}

private val reverseBulkSeeds = mapOf(
  "Electronics" to listOf(
    DiscoverySeed("Brother genuine toner", "58058"), DiscoverySeed("Canon genuine ink cartridge", "58058"),
    DiscoverySeed("Energizer rechargeable batteries", "293"), DiscoverySeed("SanDisk USB flash drive", "293"),
    DiscoverySeed("Anker USB cable", "293"), DiscoverySeed("Duracell AA batteries", "293")),
  "Toys & Games" to listOf(
    DiscoverySeed("Bicycle playing cards", "220"), DiscoverySeed("UNO card game", "220"),
    DiscoverySeed("Hot Wheels sealed", "220"), DiscoverySeed("Melissa Doug reusable sticker book", "220"),
    DiscoverySeed("Crayola washable markers", "220"), DiscoverySeed("Ravensburger puzzle", "220")),
  "Tools & Home Improvement" to listOf(
    DiscoverySeed("Command replacement strips", "159907"), DiscoverySeed("Bosch drill bits", "631"),
    DiscoverySeed("3M sanding discs", "631"), DiscoverySeed("Scotch furniture pads", "159907"),
    DiscoverySeed("Frost King weatherstrip", "159907"), DiscoverySeed("DeWalt sanding sheets", "631")),
  "Home & Kitchen" to listOf(
    DiscoverySeed("Brita replacement filters", "20625"), DiscoverySeed("Melitta coffee filters", "20625"),
    DiscoverySeed("Swiffer refills", "11700"), DiscoverySeed("Bissell vacuum bags", "11700"),
    DiscoverySeed("Scotch Brite sponges", "11700"), DiscoverySeed("Rubbermaid food containers", "20625")),
  "Clothing & Shoes" to listOf(
    DiscoverySeed("Gold Toe socks", "11450"), DiscoverySeed("Fruit of the Loom socks", "11450"),
    DiscoverySeed("Dickies socks", "11450"), DiscoverySeed("Hanes socks", "11450"),
    DiscoverySeed("Carhartt beanie", "11450"), DiscoverySeed("Dr Scholls insoles", "11450")),
  "Sports & Outdoors" to listOf(
    DiscoverySeed("Wilson tennis balls", "888"), DiscoverySeed("Franklin pickleball balls", "888"),
    DiscoverySeed("Penn tennis balls", "888"), DiscoverySeed("Titleist golf balls", "888"),
    DiscoverySeed("Tourna tennis overgrip", "888"), DiscoverySeed("Yonex shuttlecocks", "888")),
  "Collectibles" to listOf(
    DiscoverySeed("Hallmark keepsake ornaments", "1"), DiscoverySeed("Funko Pop boxed", "1"),
    DiscoverySeed("Hallmark ornament boxed", "1"), DiscoverySeed("Department 56 ornament", "1"),
    DiscoverySeed("Enesco figurine boxed", "1"), DiscoverySeed("Disney collectible figurine", "1")),
  "Automotive" to listOf(
    DiscoverySeed("Meguiars microfiber towel", "6028"), DiscoverySeed("3M automotive detailing pads", "6028"),
    DiscoverySeed("FRAM cabin air filter", "6028"), DiscoverySeed("Bosch wiper blades", "6028"),
    DiscoverySeed("Rain-X wiper blades", "6028"), DiscoverySeed("STP air filter", "6028")),
  "Health & Beauty" to listOf(
    DiscoverySeed("Dove bar soap", "26395"), DiscoverySeed("Colgate manual toothbrush", "26395"),
    DiscoverySeed("Oral B replacement brush heads", "26395"), DiscoverySeed("Old Spice deodorant", "26395"),
    DiscoverySeed("Burt Bees lip balm", "26395"), DiscoverySeed("Olay body wash", "26395")),
  "Other" to listOf(
    DiscoverySeed("Pilot G2 pens", "25298"), DiscoverySeed("Sharpie permanent markers", "25298"),
    DiscoverySeed("Paper Mate ballpoint pens", "25298"), DiscoverySeed("Avery labels", "25298"),
    DiscoverySeed("Pentel mechanical pencils", "25298"), DiscoverySeed("Post it notes", "25298"),
    DiscoverySeed("Crayola colored pencils", "14339"), DiscoverySeed("Kong dog toy", "1281"))
)
private val wideReverseSeeds = mapOf(
  "Electronics" to listOf(DiscoverySeed("Panasonic CR2032 batteries", "293"), DiscoverySeed("Epson genuine ink", "58058"),
    DiscoverySeed("Kingston USB flash drive", "293"), DiscoverySeed("Verbatim recordable discs", "58058"),
    DiscoverySeed("Texas Instruments calculator", "58058"), DiscoverySeed("Energizer lithium AA batteries", "293")),
  "Toys & Games" to listOf(DiscoverySeed("Play-Doh modeling compound", "220"), DiscoverySeed("Crayola crayons", "220"),
    DiscoverySeed("Bicycle poker playing cards", "220"), DiscoverySeed("Melissa Doug Water Wow", "220"),
    DiscoverySeed("Hasbro card game", "220"), DiscoverySeed("Matchbox sealed cars", "220")),
  "Tools & Home Improvement" to listOf(DiscoverySeed("Dremel sanding bands", "631"), DiscoverySeed("Milwaukee drill bits", "631"),
    DiscoverySeed("3M electrical tape", "159907"), DiscoverySeed("Duck brand duct tape", "159907"),
    DiscoverySeed("Scotch mounting tape", "159907"), DiscoverySeed("Hillman picture hangers", "159907")),
  "Home & Kitchen" to listOf(DiscoverySeed("Reynolds parchment paper", "20625"), DiscoverySeed("Ziploc storage bags", "20625"),
    DiscoverySeed("Glad food storage bags", "20625"), DiscoverySeed("Bona cleaning pads", "11700"),
    DiscoverySeed("O-Cedar mop refills", "11700"), DiscoverySeed("Keurig water filters", "20625")),
  "Clothing & Shoes" to listOf(DiscoverySeed("Hanes crew socks", "11450"), DiscoverySeed("Dickies work socks", "11450"),
    DiscoverySeed("Dr Scholls shoe insoles", "11450"), DiscoverySeed("Sof Sole insoles", "11450"),
    DiscoverySeed("Kiwi shoe laces", "11450"), DiscoverySeed("Fruit of the Loom ankle socks", "11450")),
  "Sports & Outdoors" to listOf(DiscoverySeed("Dunlop tennis balls", "888"), DiscoverySeed("Wilson tennis overgrip", "888"),
    DiscoverySeed("JOOLA table tennis balls", "888"), DiscoverySeed("Franklin baseball practice balls", "888"),
    DiscoverySeed("Speedo swim goggles", "888"), DiscoverySeed("GAMMA tennis grip", "888")),
  "Collectibles" to listOf(DiscoverySeed("Ultra Pro card sleeves", "1"), DiscoverySeed("BCW trading card sleeves", "1"),
    DiscoverySeed("Hallmark keepsake boxed", "1"), DiscoverySeed("Funko Pop sealed box", "1"),
    DiscoverySeed("Penny coin holders", "1"), DiscoverySeed("BCW comic book bags", "1")),
  "Automotive" to listOf(DiscoverySeed("Armor All microfiber cloth", "6028"), DiscoverySeed("Chemical Guys microfiber towels", "6028"),
    DiscoverySeed("NGK spark plugs", "6028"), DiscoverySeed("Purolator air filter", "6028"),
    DiscoverySeed("Rain-X wiper blade", "6028"), DiscoverySeed("Meguiars applicator pads", "6028")),
  "Health & Beauty" to listOf(DiscoverySeed("Crest toothbrush", "26395"), DiscoverySeed("Oral B manual toothbrush", "26395"),
    DiscoverySeed("Dial bar soap", "26395"), DiscoverySeed("Dove deodorant", "26395"),
    DiscoverySeed("Goody hair elastics", "26395"), DiscoverySeed("Cetaphil facial cleanser", "26395")),
  "Other" to listOf(DiscoverySeed("Pilot G2 black pens", "25298"), DiscoverySeed("Pentel EnerGel pens", "25298"),
    DiscoverySeed("BIC Round Stic pens", "25298"), DiscoverySeed("Expo dry erase markers", "25298"),
    DiscoverySeed("Paper Mate Flair pens", "25298"), DiscoverySeed("Scotch transparent tape", "25298"),
    DiscoverySeed("Ticonderoga pencils", "25298"), DiscoverySeed("Avery shipping labels", "25298"),
    DiscoverySeed("Kong tennis balls", "1281"), DiscoverySeed("Chuckit tennis balls", "1281"))
)
private val deepReverseSeeds = mapOf(
  "Electronics" to listOf(DiscoverySeed("Energizer MAX AA batteries", "293"), DiscoverySeed("Energizer MAX AAA batteries", "293"),
    DiscoverySeed("Brother genuine toner cartridge", "58058"), DiscoverySeed("Canon genuine ink multipack", "58058"),
    DiscoverySeed("Panasonic Eneloop AA", "293"), DiscoverySeed("Duracell AAA batteries", "293")),
  "Toys & Games" to listOf(DiscoverySeed("Crayola colored pencils", "220"), DiscoverySeed("ThinkFun puzzle game", "220"),
    DiscoverySeed("Melissa Doug scratch art", "220"), DiscoverySeed("Mattel card game", "220"), DiscoverySeed("Hasbro Play-Doh cans", "220"),
    DiscoverySeed("Ravensburger jigsaw puzzle", "220")),
  "Tools & Home Improvement" to listOf(DiscoverySeed("3M painter tape", "159907"), DiscoverySeed("Norton sanding sheets", "631"),
    DiscoverySeed("Diablo sanding discs", "631"), DiscoverySeed("Kreg pocket hole screws", "631"),
    DiscoverySeed("Command picture hanging strips", "159907"), DiscoverySeed("Duck packing tape", "159907")),
  "Home & Kitchen" to listOf(DiscoverySeed("Keurig rinse pods", "20625"), DiscoverySeed("Scotch Brite scrub sponges", "11700"),
    DiscoverySeed("Swiffer wet mopping pads", "11700"), DiscoverySeed("Mr Clean Magic Eraser", "11700"),
    DiscoverySeed("Rubbermaid TakeAlongs", "20625"), DiscoverySeed("Reynolds aluminum foil", "20625")),
  "Clothing & Shoes" to listOf(DiscoverySeed("Hanes mens crew socks", "11450"), DiscoverySeed("Gold Toe crew socks", "11450"),
    DiscoverySeed("Fruit of the Loom work socks", "11450"), DiscoverySeed("Dickies crew socks", "11450"),
    DiscoverySeed("Sof Sole shoe laces", "11450"), DiscoverySeed("Hanes ankle socks", "11450")),
  "Sports & Outdoors" to listOf(DiscoverySeed("Franklin X-40 pickleball balls", "888"), DiscoverySeed("Franklin X-26 pickleball balls", "888"),
    DiscoverySeed("Wilson Championship tennis balls", "888"), DiscoverySeed("Penn Championship tennis balls", "888"),
    DiscoverySeed("Tourna grip tape", "888"), DiscoverySeed("Butterfly table tennis balls", "888")),
  "Collectibles" to listOf(DiscoverySeed("Ultra Pro top loaders", "1"), DiscoverySeed("BCW card holders", "1"),
    DiscoverySeed("Ultra Pro deck boxes", "1"), DiscoverySeed("BCW coin flips", "1"), DiscoverySeed("Hallmark Keepsake miniature ornament", "1"),
    DiscoverySeed("BCW graded card sleeves", "1")),
  "Automotive" to listOf(DiscoverySeed("Meguiars applicator pads", "6028"), DiscoverySeed("Mothers microfiber towels", "6028"),
    DiscoverySeed("Chemical Guys microfiber wash mitt", "6028"), DiscoverySeed("Rain X glass wipes", "6028"),
    DiscoverySeed("Bosch cabin air filter", "6028"), DiscoverySeed("Turtle Wax cleaning cloth", "6028")),
  "Health & Beauty" to listOf(DiscoverySeed("Dove beauty bar unscented", "26395"), DiscoverySeed("Crest manual toothbrush", "26395"),
    DiscoverySeed("Colgate 360 toothbrush", "26395"), DiscoverySeed("Oral B floss picks", "26395"),
    DiscoverySeed("Goody hair ties", "26395"), DiscoverySeed("Wet Brush detangler", "26395")),
  "Other" to listOf(DiscoverySeed("Pilot G2 refills", "25298"), DiscoverySeed("Paper Mate InkJoy pens", "25298"),
    DiscoverySeed("Sharpie fine point markers", "25298"), DiscoverySeed("Zebra ballpoint pens", "25298"),
    DiscoverySeed("Scotch laminating pouches", "25298"), DiscoverySeed("Avery address labels", "25298"))
)
private val identityReverseSeeds = mapOf(
  "Electronics" to listOf(
    DiscoverySeed("Brother genuine drum unit", "58058"),
    DiscoverySeed("HP genuine LaserJet toner cartridge", "58058"),
    DiscoverySeed("Epson genuine ink bottle", "58058"),
    DiscoverySeed("Canon genuine toner cartridge", "58058"),
    DiscoverySeed("SanDisk Extreme SD card", "293"),
    DiscoverySeed("Logitech wireless presenter", "58058")),
  "Toys & Games" to listOf(
    DiscoverySeed("LEGO Technic sealed set", "220"),
    DiscoverySeed("LEGO Creator sealed set", "220"),
    DiscoverySeed("Hasbro Nerf darts refill pack", "220"),
    DiscoverySeed("Mattel Hot Wheels track accessories", "220"),
    DiscoverySeed("Ravensburger board game", "220"),
    DiscoverySeed("ThinkFun logic game", "220")),
  "Tools & Home Improvement" to listOf(
    DiscoverySeed("Diablo reciprocating saw blades", "631"),
    DiscoverySeed("Milwaukee Shockwave impact bits", "631"),
    DiscoverySeed("DeWalt screwdriver bit set", "631"),
    DiscoverySeed("Bosch oscillating multi tool blades", "631"),
    DiscoverySeed("Dremel EZ Lock cutoff wheels", "631"),
    DiscoverySeed("3M respirator replacement filters", "631")),
  "Home & Kitchen" to listOf(
    DiscoverySeed("GE genuine refrigerator water filter", "11700"),
    DiscoverySeed("Whirlpool EveryDrop water filter", "11700"),
    DiscoverySeed("Frigidaire PureSource water filter", "11700"),
    DiscoverySeed("Bissell genuine vacuum filters", "11700"),
    DiscoverySeed("FoodSaver vacuum seal rolls", "11700"),
    DiscoverySeed("Ninja genuine blender replacement cup", "11700")),
  "Clothing & Shoes" to listOf(
    DiscoverySeed("Carhartt work socks", "11450"),
    DiscoverySeed("Gold Toe mens dress socks", "11450"),
    DiscoverySeed("Hanes mens undershirts", "11450"),
    DiscoverySeed("Fruit of the Loom mens undershirts", "11450"),
    DiscoverySeed("Dickies work gloves", "11450"),
    DiscoverySeed("New Balance insoles", "11450")),
  "Sports & Outdoors" to listOf(
    DiscoverySeed("Wilson Pro Overgrip tennis", "888"),
    DiscoverySeed("Tourna tennis overgrip", "888"),
    DiscoverySeed("Titleist Pro V1 golf balls new", "888"),
    DiscoverySeed("Callaway Chrome Soft golf balls new", "888"),
    DiscoverySeed("Speedo swim goggles", "888"),
    DiscoverySeed("Franklin X-40 outdoor pickleballs", "888")),
  "Collectibles" to listOf(
    DiscoverySeed("Ultra Pro top loaders standard", "1"),
    DiscoverySeed("BCW trading card sleeves", "1"),
    DiscoverySeed("Ultra Pro magnetic card holders", "1"),
    DiscoverySeed("Funko Pop sealed figure", "1"),
    DiscoverySeed("Hallmark Keepsake ornament boxed", "1"),
    DiscoverySeed("BCW comic book bags", "1")),
  "Automotive" to listOf(
    DiscoverySeed("Bosch ICON wiper blade", "6028"),
    DiscoverySeed("FRAM Ultra Synthetic oil filter", "6028"),
    DiscoverySeed("WIX engine oil filter", "6028"),
    DiscoverySeed("Rain X Latitude wiper blade", "6028"),
    DiscoverySeed("NGK genuine spark plug", "6028"),
    DiscoverySeed("Meguiars finishing pads", "6028")),
  "Health & Beauty" to listOf(
    DiscoverySeed("Oral B genuine replacement brush heads", "26395"),
    DiscoverySeed("Philips Sonicare genuine brush heads", "26395"),
    DiscoverySeed("Gillette genuine razor refill cartridges", "26395"),
    DiscoverySeed("Schick genuine razor refill cartridges", "26395"),
    DiscoverySeed("CeraVe facial cleanser", "26395"),
    DiscoverySeed("Dove sensitive skin beauty bar", "26395")),
  "Other" to listOf(
    DiscoverySeed("Brother genuine P touch tape", "25298"),
    DiscoverySeed("Dymo genuine label tape", "25298"),
    DiscoverySeed("Pentel EnerGel refills", "25298"),
    DiscoverySeed("Uni ball Signo gel pens", "25298"),
    DiscoverySeed("Zebra Sarasa gel pens", "25298"),
    DiscoverySeed("3M Scotch tape refill", "25298"))
)

private fun reverseSeedPool(category: String, adaptive: Boolean, quantityMode: Boolean, wide: Boolean = false): List<DiscoverySeed> {
  if (adaptive && quantityMode && wide) {
    val focused = (identityReverseSeeds[category].orEmpty() + reverseBulkSeeds[category].orEmpty() +
      profitDiscoverySeeds[category].orEmpty() + wideReverseSeeds[category].orEmpty() +
      deepReverseSeeds[category].orEmpty()).distinctBy { it.term.lowercase(Locale.US) }
    val focusedTerms = focused.map { it.term.lowercase(Locale.US) }.toSet()
    val broad = (expandedDiscoverySeeds[category].orEmpty() + discoverySeeds.getValue(category) + extraDiscoverySeeds[category].orEmpty())
      .distinctBy { it.term.lowercase(Locale.US) }.filter { it.term.lowercase(Locale.US) !in focusedTerms }
    val mixed = mutableListOf<DiscoverySeed>()
    for (i in 0 until maxOf((focused.size + 2) / 3, broad.size)) {
      mixed.addAll(focused.drop(i * 3).take(3))
      broad.getOrNull(i)?.let { mixed.add(it) }
    }
    return mixed
  }
  return if (adaptive && quantityMode) (reverseBulkSeeds[category].orEmpty() +
    profitDiscoverySeeds[category].orEmpty() + discoverySeeds.getValue(category) +
    extraDiscoverySeeds[category].orEmpty() + expandedDiscoverySeeds[category].orEmpty()).distinctBy { it.term.lowercase(Locale.US) }
  else if (adaptive) (profitDiscoverySeeds[category].orEmpty() + discoverySeeds.getValue(category) +
    extraDiscoverySeeds[category].orEmpty() + expandedDiscoverySeeds[category].orEmpty()).distinctBy { it.term }
  else discoverySeeds.getValue(category) + extraDiscoverySeeds[category].orEmpty() + expandedDiscoverySeeds[category].orEmpty()
}

// Amazon-first discovery starts from product-family keywords, never bulk-lot
// marketing terms. Separate rotation and observations keep both modes independent.
private fun reverseDiscoveryQueries(context: Context, categories: Set<String>, limit: Int,
  adaptive: Boolean, quantityMode: Boolean, wideHybrid: Boolean = false): List<DiscoveryQuery> {
  val prefs = discoveryPrefs(context)
  val selected = productCategories.filter { it in categories && it in discoverySeeds }
  if (selected.isEmpty()) return emptyList()
  val bulkFocused = adaptive && quantityMode
  val wide = wideHybrid && bulkFocused && wideHybridBudget(limit) != null
  val rotationKey = if (wide) "reverseWideBulkRotation" else if (bulkFocused) "reverseBulkRotation" else "reverseRotation"
  val cursorPrefix = if (wide) "reverseWideIdentitySeed" else if (bulkFocused) "reverseBulkSeed" else "reverseSeed"
  val rotationCount = prefs.getInt(rotationKey, 0) and Int.MAX_VALUE
  val rotation = rotationCount % selected.size
  val ordered = selected.drop(rotation) + selected.take(rotation)
  // Keep one family per chosen category before adding subsequent families.
  // Wide Hybrid scales both the family and pricing budgets.
  val extraFamilies = if (bulkFocused && limit >= 50)
    minOf(if (limit >= 100) 10 else 6, selected.size) else 0
  val budget = if (wideHybrid && bulkFocused) wideHybridBudget(limit)?.catalogFamilies
    ?: minOf(20, maxOf(selected.size, (limit + 9) / 10 + extraFamilies))
    else minOf(20, maxOf(selected.size, (limit + 9) / 10 + extraFamilies))
  val groups = ordered.map { category ->
    val seeds = reverseSeedPool(category, adaptive, quantityMode, wide)
    val cursor = (prefs.getInt("$cursorPrefix:$category", 0) and Int.MAX_VALUE) % seeds.size
    val queries = (seeds.drop(cursor) + seeds.take(cursor)).map { DiscoveryQuery(it.term, category, it.categoryId) }
    (if (!adaptive || rotationCount % 3 == 2) queries else {
      val learned = queries.filter { profitYield(context, "reverse|${discoveryKey(it)}").proven }
        .sortedByDescending { profitYield(context, "reverse|${discoveryKey(it)}").score }
      // Quantity discovery always explores the rotating family first. A proven
      // family can earn a second slot, never the only slot in a category.
      if (wide && budget / ordered.size >= 4) {
        val reserve = (budget / ordered.size / 4).coerceAtLeast(1)
        // Each block starts with rotating seeds; learned families earn a
        // bounded share, and every third scan remains entirely exploratory.
        (queries.take(3) + learned.take(reserve) + queries).distinctBy { discoveryKey(it) }
      } else if (bulkFocused) (queries.take(1) + learned.take(1) + queries).distinctBy { discoveryKey(it) }
      else (learned.take(1) + queries).distinctBy { discoveryKey(it) }
    }).sortedWith(compareBy<DiscoveryQuery> { familyVisitedAt(context, "catalog", it) }
      .thenBy { query -> if (expandedDiscoverySeeds[category].orEmpty().any { it.term == query.keyword }) 0 else 1 })
  }
  val result = mutableListOf<DiscoveryQuery>()
  for (i in 0 until (groups.maxOfOrNull { it.size } ?: 0)) {
    for (group in groups) {
      group.getOrNull(i)?.let { if (result.size < budget) result.add(it) }
    }
    if (result.size >= budget) break
  }
  return result
}
private fun advanceReverseDiscovery(context: Context, queries: List<DiscoveryQuery>, adaptive: Boolean,
  quantityMode: Boolean, wide: Boolean = false) {
  val prefs = discoveryPrefs(context)
  val edit = prefs.edit()
  val bulkFocused = adaptive && quantityMode
  val rotationKey = if (wide) "reverseWideBulkRotation" else if (bulkFocused) "reverseBulkRotation" else "reverseRotation"
  val cursorPrefix = if (wide) "reverseWideIdentitySeed" else if (bulkFocused) "reverseBulkSeed" else "reverseSeed"
  edit.putInt(rotationKey, ((prefs.getInt(rotationKey, 0) and Int.MAX_VALUE) + 1) % 100_000)
  for ((category, group) in queries.groupBy { it.category }) {
    val seeds = reverseSeedPool(category, adaptive, quantityMode, wide)
    val cycle = seeds.size
    val old = (prefs.getInt("$cursorPrefix:$category", 0) and Int.MAX_VALUE) % cycle
    // Advance over the contiguous seeds actually visited. A learned family
    // inserted from elsewhere must not skip an unsearched rotating seed.
    val visited = group.map { it.keyword }.toSet()
    val advance = if (bulkFocused) (0 until cycle)
      .takeWhile { seeds[(old + it) % cycle].term in visited }.size.let {
        if (wide) it else it.coerceAtLeast(1)
      } else group.size
    edit.putInt("$cursorPrefix:$category", (old + advance) % cycle)
  }
  edit.apply()
}

private data class DiscoveredPage(val query: DiscoveryQuery, val offset: Int, val keys: Set<String>, val hasMore: Boolean)

private fun readRecentListings(context: Context, now: Long): MutableMap<String, Long> {
  val json = runCatching { JSONObject(discoveryPrefs(context).getString("recent", "{}") ?: "{}") }.getOrDefault(JSONObject())
  val result = mutableMapOf<String, Long>()
  val keys = json.keys()
  while (keys.hasNext()) {
    val key = keys.next()
    val timestamp = json.optLong(key, 0)
    if (timestamp in (now - RECENT_LISTING_MS)..now) result[key] = timestamp
  }
  return result
}

private fun discoveryProgress(context: Context, query: DiscoveryQuery, offset: Int): Set<String> {
  val raw = discoveryPrefs(context).getString("progress:${discoveryKey(query)}", null) ?: return emptySet()
  val json = runCatching { JSONObject(raw) }.getOrNull() ?: return emptySet()
  if (json.optInt("offset", -1) != offset) return emptySet()
  val keys = json.optJSONArray("keys") ?: return emptySet()
  return (0 until minOf(keys.length(), DISCOVERY_PAGE_SIZE)).map { keys.optString(it) }.filter { it.isNotBlank() }.toSet()
}

private fun saveDiscoveryMemory(context: Context, pages: List<DiscoveredPage>, recent: Map<String, Long>) {
  val prefs = discoveryPrefs(context)
  val edit = prefs.edit()
  // Keep per-page progress even after the 24-hour global duplicate window expires.
  // Revisit partially consumed pages without repeatedly checking their first listing.
  for ((query, queryPages) in pages.groupBy { it.query }) {
    var offset = initialDiscoveryOffset(context, query)
    var progress = discoveryProgress(context, query, offset)
    for (page in queryPages.sortedBy { it.offset }) {
      if (page.offset < offset) continue
      if (page.offset != offset) break
      progress = page.keys.filter { it in recent || it in progress }.toSet()
      if (progress.size < page.keys.size) break
      offset = if (page.hasMore && offset + DISCOVERY_PAGE_SIZE < 10000) offset + DISCOVERY_PAGE_SIZE else 0
      progress = emptySet()
      if (offset == 0) break
    }
    edit.putInt("offset:${discoveryKey(query)}", offset)
    edit.putString("progress:${discoveryKey(query)}", JSONObject().put("offset", offset)
      .put("keys", JSONArray(progress.toList())).toString())
  }
  val json = JSONObject()
  val now = System.currentTimeMillis()
  recent.entries.asSequence().filter { it.value in (now - RECENT_LISTING_MS)..now }
    .sortedByDescending { it.value }.take(10_000).forEach { json.put(it.key, it.value) }
  edit.putString("recent", json.toString()).apply()
}


val inventoryStatuses = listOf(
  "Watching", "Purchased", "Listed on Amazon", "Sold", "Not Profitable"
)

data class QuantityEvidence(val count: Int?, val conflict: Boolean = false,
  val textConfirmed: Boolean = false)
data class QuantityPlan(val ebayUnits: Int, val amazonUnits: Int) {
  val sellablePacks: Int get() = ebayUnits / amazonUnits
  val leftovers: Int get() = ebayUnits % amazonUnits
}

data class ListingDetailEvidence(
  val sellerDescriptionPresent: Boolean = false,
  val statedLotCount: Int? = null,
  val individuallyBoxedClaim: Boolean = false,
  val capacitiesMl: Set<Double> = emptySet(),
  val spf: Set<String> = emptySet(),
  val supplyThicknessMils: Set<Double> = emptySet(),
  val supplySealClaim: Boolean = false,
  val supplySealContradiction: Boolean = false
)

private val promotionalRetailMark = Regex(
  """\b(?:promo(?:tional)?[-\s]+(?:imprints?|overprints?|logo(?:s)?|print(?:ed|ing)?)|(?:company|business|corporate|advertising|custom)[-\s]+(?:logos?|imprints?|overprints?)|(?:logo|name)[-\s]+imprinted|logoed|monogrammed|custom[-\s]+printed)\b""",
  RegexOption.IGNORE_CASE)
private val explicitlyUnpackagedRetail = Regex(
  """\b(?:no\s+(?:original|retail|manufacturer(?:'s)?|factory)\s+(?:packaging|boxes?|packs?)|without\s+(?:the\s+)?(?:original|retail|manufacturer(?:'s)?|factory)\s+(?:packaging|boxes?|packs?)|not\s+(?:individually\s+)?(?:retail[-\s]+)?(?:packaged|wrapped|boxed)|(?:loose|unpackaged|unboxed|unwrapped)\s+(?:markers?|pens?|pencils?|cartridges?|filters?|batteries|razors?|bars?|toothbrush(?:es)?|bears|counters|beads|sanding\s+sheets|sanding\s+discs|flash\s*cards|units|items)|(?:markers?|pens?|pencils?|cartridges?|filters?|batteries|razors?|bars?|toothbrush(?:es)?|bears|counters|beads|sanding\s+sheets|sanding\s+discs|flash\s*cards|units|items)\s+(?:are\s+|come\s+|sold\s+)?(?:loose|unpackaged|unboxed|unwrapped))\b""",
  RegexOption.IGNORE_CASE)
private fun retailSupplyDisqualification(vararg texts: String): String? {
  for (text in texts) {
    // Avoid treating "no promotional imprint" / "not loose" as a defect.
    fun affirmative(pattern: Regex): Boolean = pattern.findAll(text).any { hit ->
      val prefix = text.substring(maxOf(0, hit.range.first - 45), hit.range.first)
      !Regex("""\b(?:no|not|without|free\s+of)\s+(?:(?:any|a|an|the)\s+)?$""", RegexOption.IGNORE_CASE).containsMatchIn(prefix)
    }
    if (affirmative(promotionalRetailMark)) return "promotional/custom imprint"
    if (affirmative(explicitlyUnpackagedRetail) || (countedSupplyKind(texts.firstOrNull().orEmpty()) != null && affirmative(supplyLoosePack))) return "explicitly loose or missing retail packaging"
  }
  return null
}

data class EbayListing(
  val title: String,
  val price: Double,
  val currency: String,
  val condition: String,
  val url: String,
  val shipping: Double?,
  val shippingText: String,
  val identifiers: List<String>,
  val brand: String,
  val model: String,
  val listingId: String = "",
  val models: List<String> = emptyList(),
  val packQuantity: Int? = null,
  val pieceCount: Int? = null,
  val color: String = "",
  val size: String = "",
  val choiceListing: Boolean = false,
  val alternativeListing: Boolean = false,
  val detailed: Boolean = false,
  val restricted: Boolean = false,
  val quantityEvidence: QuantityEvidence = QuantityEvidence(null),
  val ambiguousLot: Boolean = false,
  val deliveryUnavailable: Boolean = false,
  val importCost: Double? = null,
  val originCountry: String = "",
  val deliveryWindow: String = "",
  val sellerFeedback: String = "",
  val sellerName: String = "",
  val deliveryZip: String = DEFAULT_DELIVERY_ZIP,
  val availability: String = "",
  val material: String = "",
  val reportedPackHints: List<Int> = emptyList(),
  val capturedComponentAbsence: Set<String> = emptySet(),
  val sellerDetail: ListingDetailEvidence = ListingDetailEvidence(),
  val capturedRetailDisqualification: String? = null
) {
  internal val identityFacts by lazy { IdentityFacts(title, brand, model, models, identifiers, size) }
  internal val titleCounts by lazy { explicitCounts(title) }
  internal val saleCountConflict by lazy { explicitSaleCountConflictUncached(this, quantityEvidence.count) }
  internal val componentEvidence by lazy { componentAbsenceEvidence(title) + capturedComponentAbsence }
  internal val retailDisqualification by lazy { retailSupplyDisqualification(title) ?: capturedRetailDisqualification }
  internal val catalogPackReference by lazy { verifiedCatalogPack(title, brand, models + model, identifiers) }
  private val variantReasons by lazy { java.util.IdentityHashMap<AmazonProduct, String?>() }
  internal fun cachedVariantReason(product: AmazonProduct, compute: () -> String?): String? =
    synchronized(variantReasons) {
      if (variantReasons.containsKey(product)) variantReasons[product]
      else {
        if (variantReasons.size >= 64) variantReasons.clear()
        compute().also { variantReasons[product] = it }
      }
    }
}

data class AmazonCategoryRank(val categoryId: String, val category: String, val rank: Int)

data class AmazonProduct(
  val title: String,
  val asin: String,
  val brand: String,
  val url: String,
  val imageUrl: String,
  val identifiers: List<String>,
  val model: String,
  val mainCategoryRanks: List<AmazonCategoryRank>,
  val subcategoryRanks: List<AmazonCategoryRank>,
  val models: List<String> = emptyList(),
  val packQuantity: Int? = null,
  val pieceCount: Int? = null,
  val color: String = "",
  val size: String = "",
  val isParent: Boolean = false,
  val quantityEvidence: QuantityEvidence = QuantityEvidence(null),
  val material: String = "",
  val countAttributes: String = ""
) {
  // Rank sorting uses the primary broad category rank, never a niche subcategory.
  val rank: Int? get() = mainCategoryRanks.firstOrNull()?.rank
  // Keep the original catalog size for display. Compare the explicitly
  // stated per-unit measure when the catalog size describes one outer pack.
  internal val measuredPackUnitSize: String? by lazy {
    measuredAmazonOuterPack(title, size)?.takeIf {
      !quantityEvidence.conflict && quantityEvidence.textConfirmed &&
        quantityEvidence.count == it.count
    }?.unitSize
  }
  internal val comparisonSize by lazy { measuredPackUnitSize ?: size }
  internal val identityFacts by lazy { IdentityFacts(title, brand, model, models, identifiers, comparisonSize) }
  internal val physicalPackCount by lazy {
    resolveAmazonQuantityEvidence(title, emptyList(), size).let {
      if (!it.conflict && it.textConfirmed) it.count else null
    }
  }
  internal val catalogPackReference by lazy { verifiedCatalogPack(title, brand, models + model, identifiers) }
}

data class AmazonOffer(
  val fulfillment: String,
  val listingPrice: Double,
  val shipping: Double,
  val totalPrice: Double,
  val currency: String,
  val sellerName: String = "",
  val sellerId: String = "",
  val channel: String = fulfillment,
  val feedbackPercent: Double? = null,
  val feedbackCount: Int? = null
)

data class FbaFeeQuote(val asin: String, val price: Double, val total: Double,
  val referral: Double?, val fulfillment: Double?, val estimatedAt: String)

private fun feeCents(value: Double): Long = Math.round(value * 100.0)

data class AmazonPriceResult(
  val lowestOffer: AmazonOffer?,
  val nextLowestFba: AmazonOffer?,
  val featuredPrice: Double?,
  val offerCount: Int,
  val lowestFbm: AmazonOffer? = null,
  val noCurrentOffer: Boolean = false,
  val lowestFba: AmazonOffer? = null,
  val offers: List<AmazonOffer> = emptyList(),
  val observedAt: Long = System.currentTimeMillis(),
  val fbaFeeQuotes: List<FbaFeeQuote> = emptyList()
) {
  fun fbaFeeAt(price: Double): FbaFeeQuote? =
    fbaFeeQuotes.firstOrNull { feeCents(it.price) == feeCents(price) }
}

// Public US referral schedule, checked December 19, 2026.
// Ranking categories are NOT authoritative fee categories; infer only from clear names.
private data class ReferralEstimate(val dollars: Double, val description: String, val inferred: Boolean)
private fun referralEstimate(categoryNames: List<String>, price: Double, fallback: Double, automatic: Boolean): ReferralEstimate {
  fun rounded(amount: Double) = Math.round(amount * 100.0) / 100.0
  fun rate(percent: Double, minimum: Double = 0.30, closing: Double = 0.0) =
    rounded(maxOf(price * percent / 100.0, minimum) + closing)
  fun tier(first: Double, threshold: Double, next: Double) =
    rounded(maxOf(0.30, minOf(price, threshold) * first / 100.0 + maxOf(0.0, price - threshold) * next / 100.0))
  if (!automatic) return ReferralEstimate(rounded(price * fallback / 100.0), "Manual percentage", false)
  val categories = categoryNames.map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), " ").trim() }.toSet()
  fun has(vararg names: String) = names.any { it in categories }
  fun estimate(name: String, dollars: Double) = ReferralEstimate(dollars, "$name (inferred)", true)
  return when {
    has("amazon device accessories") -> estimate("Device accessories · 45%", rate(45.0))
    has("electronics accessories", "computer accessories", "cell phone accessories",
      "camera accessories") -> estimate("Electronics accessories · tiered", tier(15.0, 100.0, 8.0))
    has("base equipment power tools", "power tools") -> estimate("Power tools · 12%", rate(12.0))
    has("video game consoles", "game consoles") -> estimate("Consoles · 8%", rate(8.0, 0.0))
    has("computers", "consumer electronics", "full size appliances", "appliances full size") ->
      estimate("Computers / electronics · 8%", rate(8.0))
    has("automotive", "automotive and powersports", "industrial scientific", "industrial and scientific",
      "business industrial and scientific supplies") -> estimate("Automotive / industrial · 12%", rate(12.0))
    has("clothing", "clothing and accessories", "apparel") ->
      estimate("Clothing · price based", rate(if (price <= 15.0) 5.0 else if (price <= 20.0) 10.0 else 17.0))
    has("footwear", "shoes") -> estimate("Footwear · 15%", rate(15.0))
    has("beauty", "beauty personal care", "beauty health and personal care",
      "health and personal care", "health and beauty") ->
      estimate("Beauty / personal care · price based", rate(if (price <= 10.0) 8.0 else 15.0))
    has("baby products") -> estimate("Baby products · price based", rate(if (price <= 10.0) 8.0 else 15.0))
    has("books", "dvd", "movies tv", "music", "software") ->
      estimate("Media · 15% + closing fee", rate(15.0, 0.0, 1.80))
    has("video games", "video games and gaming accessories") -> estimate("Video games · 15%", rate(15.0, 0.0))
    has("furniture") -> estimate("Furniture · tiered", tier(15.0, 200.0, 10.0))
    has("jewelry") -> estimate("Jewelry · tiered", tier(20.0, 250.0, 5.0))
    has("watches") -> estimate("Watches · tiered", tier(16.0, 1500.0, 3.0))
    has("toys games", "toys and games", "home kitchen", "home and kitchen",
      "sports outdoors", "sports and outdoors", "tools home improvement", "tools and home improvement",
      "office products", "musical instruments", "lawn garden", "patio lawn garden", "arts crafts sewing") ->
      estimate("Standard category · 15%", rate(15.0))
    else -> ReferralEstimate(rate(fallback), "Uncertain fee category · fallback", false)
  }
}

// Listing permission is independent of product identity and estimated profit.
// A clear response is NOT a guarantee of authenticity, FBA acceptance or sales.
data class SellerEligibility(val status: String = "unknown", val checkedAt: Long = 0L,
  val expiresAt: Long = 0L) {
  val currentStatus: String get() {
    val now = System.currentTimeMillis()
    return if (status in listOf("clear", "approval_required", "restricted") &&
      checkedAt > 0L && checkedAt <= now + 300000L && expiresAt > now && expiresAt > checkedAt &&
      expiresAt - checkedAt <= 3L * 24 * 60 * 60 * 1000) status else "unknown"
  }
  val clear: Boolean get() = currentStatus == "clear"
  val approvalRequired: Boolean get() = currentStatus == "approval_required"
  // Approval is a potentially obtainable permission, not an outright ban.
  // Both are ASIN/account-level New-condition evidence, not FBA clearance.
  val discoverable: Boolean get() = clear || approvalRequired
  val blocked: Boolean get() = currentStatus == "restricted"
  val label: String get() = when (currentStatus) {
    "clear" -> "No listing restrictions returned"
    "approval_required" -> "Amazon approval required · obtain before purchase/listing"
    "restricted" -> "Amazon listing restricted"
    else -> if (status == "unknown") "Eligibility unknown · review only" else "Eligibility check expired · review only"
  }
}

data class ScannerDeal(
  val ebay: EbayListing,
  val amazon: AmazonProduct,
  val pricing: AmazonPriceResult,
  val buyingTotal: Double,
  val sellingPrice: Double,
  val estimatedFee: Double,
  val profit: Double,
  val margin: Double,
  val feePercent: Double,
  val otherCosts: Double,
  val roi: Double,
  val category: String,
  val matchReason: String,
  val matchConfidence: MatchConfidence,
  val quantityPlan: QuantityPlan? = null,
  val historicalPrices: List<PriceObservation> = emptyList(),
  val basis: EstimateBasis = EstimateBasis.CURRENT,
  val historyPeriod: HistoryPeriod = HistoryPeriod.D90,
  val baseExtraPerSale: Double = 0.0,
  val fbaExtraPerSale: Double = 0.0,
  val fbmExtraPerSale: Double = 0.0,
  val autoReferralFees: Boolean = false,
  val referralRateInput: Double = feePercent,
  val referralDescription: String = "Manual percentage",
  val inferredReferral: Boolean = false,
  val fulfillmentAssumption: String = "Unknown",
  val sourceAtScan: String = "",
  val sellerEligibility: SellerEligibility = SellerEligibility()
) {
  val eligibleConfidence: Boolean get() = matchConfidence != MatchConfidence.LOW && sellerEligibility.discoverable
  // The whole listing is purchased once. Only the cost of the units in
  // complete sellable packs is allocated to their estimated profit.
  val sales: Int get() = quantityPlan?.sellablePacks ?: 1
  val allocatedBuyingTotal: Double
    get() = quantityPlan?.let { buyingTotal * ((it.sellablePacks * it.amazonUnits).toDouble() / it.ebayUnits) }
      ?: buyingTotal
  val leftoverInventoryCost: Double get() = buyingTotal - allocatedBuyingTotal
  val profitPerSale: Double get() = profit / sales
  val cashSurplus: Double get() = sellingPrice - buyingTotal - estimatedFee - otherCosts
  val hasEstimate: Boolean get() = basis != EstimateBasis.UNPRICED

  fun estimatedExtra(fulfillment: String): Double = baseExtraPerSale + fbaExtraPerSale

  val activeFeeQuote: FbaFeeQuote? get() =
    if (hasEstimate) pricing.fbaFeeAt(sellingPrice / sales) else null

  fun atPrice(price: Double, newBasis: EstimateBasis, fulfillment: String = "Unknown",
    period: HistoryPeriod = historyPeriod): ScannerDeal {
    val quote = pricing.fbaFeeAt(price)
    if (quote == null || price <= 0.0 || ebay.importCost == null)
      return copy(sellingPrice = 0.0, estimatedFee = 0.0, otherCosts = 0.0,
        profit = 0.0, margin = 0.0, roi = 0.0, feePercent = 0.0,
        referralDescription = "ASIN-specific FBA fee estimate unavailable",
        inferredReferral = false, fulfillmentAssumption = "FBA",
        basis = EstimateBasis.UNPRICED, historyPeriod = period)
    val revenue = quote.price * sales
    // Amazon's total already includes fulfillment and referral; apply per complete pack.
    val fee = quote.total * sales
    val extra = estimatedExtra("FBA") * sales
    val net = revenue - allocatedBuyingTotal - fee - extra
    val investment = allocatedBuyingTotal + fee + extra
    return copy(sellingPrice = revenue, estimatedFee = fee, otherCosts = extra,
      feePercent = if (revenue > 0) fee / revenue * 100.0 else 0.0,
      referralDescription = "Amazon SP-API · ASIN-specific FBA estimate",
      inferredReferral = false, fulfillmentAssumption = "FBA",
      profit = net, margin = if (revenue > 0) net / revenue * 100 else 0.0,
      roi = if (investment > 0) net / investment * 100 else 0.0,
      basis = newBasis, historyPeriod = period)
  }

  val fulfillmentCostMissing: Boolean get() = activeFeeQuote == null

  // A research review score, not a sale likelihood or a comparison of ranks
  // across categories. Missing costs and weak matching reduce the score.
  val reviewScore: Int get() {
    if (!hasEstimate || profitPerSale <= 0.0 || cashSurplus <= 0.0 ||
      accessoryHostConflict(ebay, amazon) || manufacturerIdentityConflict(ebay, amazon) ||
      functionalComponentConflict(ebay.componentEvidence, amazon.title) != null ||
      productFormConflict(ebay.identityFacts, amazon.identityFacts) != null ||
      refrigeratorModelConflict(ebay.title, amazon.title) ||
      retailContentsConflict(ebay.title, amazon.title, ebay.size, amazon.size) ||
      (quantityPlan != null && retailPlanConflict(ebay.title, amazon.title, quantityPlan.ebayUnits, quantityPlan.amazonUnits, ebay.size, amazon.size)) ||
      explicitSaleCountConflict(ebay, quantityPlan?.ebayUnits ?: ebay.quantityEvidence.count) ||
      (quantityPlan != null && !ebay.quantityEvidence.textConfirmed)) return 0
    val identity = when (matchConfidence) {
      MatchConfidence.HIGH -> 30.0
      MatchConfidence.MEDIUM -> 20.0
      MatchConfidence.LOW -> 8.0
    }
    val net = (profitPerSale / 40.0).coerceIn(0.0, 1.0) * 25.0
    val m = (margin / 30.0).coerceIn(0.0, 1.0) * 20.0
    val r = (roi / 60.0).coerceIn(0.0, 1.0) * 15.0
    val estimates = (if (basis == EstimateBasis.CURRENT) 4.0 else 0.0) +
      (if (!fulfillmentCostMissing) 4.0 else 0.0) +
      (if (activeFeeQuote != null) 2.0 else 0.0)
    // Unverified identity must not look high priority just because a
    // hypothetical price spread is unusually large.
    val scoreCap = when (matchConfidence) {
      MatchConfidence.LOW -> 49
      MatchConfidence.MEDIUM -> 79
      MatchConfidence.HIGH -> 100
    }
    return (identity + net + m + r + estimates).toInt().coerceIn(0, scoreCap)
  }

  fun maximumItemPrice(targetPerPack: Double): Double {
    val fraction = quantityPlan?.let { it.sellablePacks * it.amazonUnits.toDouble() / it.ebayUnits } ?: 1.0
    val beforePurchase = sellingPrice - estimatedFee - otherCosts
    return minOf(beforePurchase, (beforePurchase - targetPerPack * sales) / fraction) -
      (ebay.shipping ?: 0.0) - (ebay.importCost ?: 0.0)
  }
}

enum class EstimateBasis { CURRENT, HISTORICAL, UNPRICED }
enum class HistoryPeriod(val label: String, val days: Int?) {
  D30("30D", 30), D90("90D", 90), D180("180D", 180), Y1("1Y", 365), LIFETIME("Lifetime", null)
}
data class PriceObservation(val timestamp: Long, val price: Double)
private data class PriceHistoryStats(val points: List<PriceObservation>, val median: Double,
  val low: Double, val high: Double) {
  val sufficientlySampled: Boolean get() = points.size >= MIN_HISTORY_DAYS
}

private fun historyStats(points: List<PriceObservation>, period: HistoryPeriod,
  now: Long = System.currentTimeMillis()): PriceHistoryStats? {
  // Exclude today's observation so the current offer never supplies its own historical evidence.
  val today = now / DAY_MS
  val firstDay = period.days?.let { today - it } ?: 0L
  val selected = points.filter { it.timestamp / DAY_MS in firstDay until today && it.price.isFinite() && it.price > 0 }
    .groupBy { it.timestamp / DAY_MS }.values.mapNotNull { it.maxByOrNull { sample -> sample.timestamp } }
    .sortedBy { it.timestamp }
  if (selected.isEmpty()) return null
  val prices = selected.map { it.price }.sorted()
  val mid = prices.size / 2
  val median = if (prices.size % 2 == 0) prices[mid - 1] / 2 + prices[mid] / 2 else prices[mid]
  return PriceHistoryStats(selected, median, prices.first(), prices.last())
}

private fun dateLabel(ms: Long): String =
  DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

private enum class MarketKind(val label: String, val color: Color) {
  AMAZON("Amazon", Color(0xFFEBCB42)), FBA("FBA", Color(0xFFEC78B6)),
  FBM("FBM", Color(0xFF69A8F5)), RANK("Rank", Color(0xFF529A62)),
  LOWEST("Lowest", Color(0xFFB5C4D8))
}
private data class MarketEvent(val timestamp: Long, val kind: MarketKind, val value: Double?,
  val category: String = "", val imported: Boolean = false)
private fun rankCategory(product: AmazonProduct?): String =
  product?.mainCategoryRanks?.firstOrNull()?.let { it.categoryId.ifBlank { it.category } }.orEmpty()
private object MarketUi {
  var revision by mutableStateOf(0)
  var activeChart by mutableStateOf<Any?>(null)
}
private fun timeLabel(ms: Long): String =
  DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.US)
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

private class PriceObservationStore(context: Context) : SQLiteOpenHelper(
  context.applicationContext, context.noBackupFilesDir.resolve("flipfinder_price_observations.db").absolutePath, null, 2
) {
  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE observations (asin TEXT NOT NULL, day INTEGER NOT NULL, timestamp INTEGER NOT NULL, price REAL NOT NULL, PRIMARY KEY(asin, day))")
    db.execSQL("CREATE INDEX observation_age ON observations(timestamp)")
    createMarketTable(db)
  }
  private fun createMarketTable(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS market_events (asin TEXT NOT NULL, kind TEXT NOT NULL, timestamp INTEGER NOT NULL, value REAL, category TEXT NOT NULL, imported INTEGER NOT NULL, PRIMARY KEY(asin,kind,timestamp))")
    db.execSQL("CREATE INDEX IF NOT EXISTS market_age ON market_events(timestamp)")
  }
  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (oldVersion < 2) createMarketTable(db)
  }
  fun writeEvents(asin: String, events: List<MarketEvent>, retainDays: Int?) {
    require(asin.matches(Regex("[A-Z0-9]{10}")))
    val db = writableDatabase
    db.beginTransaction()
    try {
      events.forEach { event ->
        val values = ContentValues().apply {
          put("asin", asin); put("kind", event.kind.name); put("timestamp", event.timestamp)
          if (event.value == null) putNull("value") else put("value", event.value)
          put("category", event.category); put("imported", if (event.imported) 1 else 0)
        }
        db.insertWithOnConflict("market_events", null, values, SQLiteDatabase.CONFLICT_REPLACE)
      }
      if (retainDays != null) db.delete("market_events", "timestamp < ?",
        arrayOf((System.currentTimeMillis() - retainDays.toLong() * DAY_MS).toString()))
      db.execSQL("DELETE FROM market_events WHERE rowid IN (SELECT rowid FROM market_events ORDER BY timestamp DESC,rowid DESC LIMIT -1 OFFSET $MAX_STORED_OBSERVATIONS)")
      db.setTransactionSuccessful()
    } finally { db.endTransaction() }
  }
  fun recordSnapshot(asin: String, pricing: AmazonPriceResult, product: AmazonProduct?, retainDays: Int?) {
    val at = pricing.observedAt
    val events = listOf(
      MarketEvent(at, MarketKind.AMAZON, pricing.offers.firstOrNull { it.channel == "Amazon" }?.totalPrice),
      MarketEvent(at, MarketKind.FBA, pricing.offers.firstOrNull { it.channel == "FBA" }?.totalPrice),
      MarketEvent(at, MarketKind.FBM, pricing.offers.firstOrNull { it.channel == "FBM" }?.totalPrice),
      MarketEvent(at, MarketKind.RANK, product?.rank?.toDouble(), rankCategory(product)),
      MarketEvent(at, MarketKind.LOWEST, pricing.lowestOffer?.totalPrice)
    )
    writeEvents(asin, events, retainDays)
    pricing.lowestOffer?.let { record(asin, it.totalPrice, at, retainDays) }
  }
  fun events(asin: String, retainDays: Int?): List<MarketEvent> {
    val cutoff = retainDays?.let { System.currentTimeMillis() - it.toLong() * DAY_MS } ?: 0L
    val result = mutableListOf<MarketEvent>()
    readableDatabase.query("market_events", arrayOf("timestamp","kind","value","category","imported"),
      "asin=? AND timestamp>=?", arrayOf(asin, cutoff.toString()), null, null, "timestamp ASC").use { c ->
      while (c.moveToNext()) {
        val kind = MarketKind.values().firstOrNull { it.name == c.getString(1) } ?: continue
        result.add(MarketEvent(c.getLong(0), kind, if (c.isNull(2)) null else c.getDouble(2),
          c.getString(3), c.getInt(4) == 1))
      }
    }
    return result
  }

  fun record(asin: String, price: Double, timestamp: Long, retainDays: Int?) {
    if (!asin.matches(Regex("[A-Z0-9]{10}")) || !price.isFinite() || price <= 0) return
    val db = writableDatabase
    db.beginTransaction()
    try {
      val values = ContentValues().apply {
        put("asin", asin); put("day", timestamp / DAY_MS); put("timestamp", timestamp); put("price", price)
      }
      db.insertWithOnConflict("observations", null, values, SQLiteDatabase.CONFLICT_REPLACE)
      if (retainDays != null) db.delete("observations", "day < ?", arrayOf((timestamp / DAY_MS - retainDays).toString()))
      // Bounded storage: oldest observations are evicted only when the local cap is exceeded.
      db.execSQL("DELETE FROM observations WHERE rowid IN (SELECT rowid FROM observations ORDER BY timestamp DESC,rowid DESC LIMIT -1 OFFSET $MAX_STORED_OBSERVATIONS)")
      db.setTransactionSuccessful()
    } finally { db.endTransaction() }
  }

  fun prior(asin: String, retainDays: Int?): List<PriceObservation> {
    val day = System.currentTimeMillis() / DAY_MS
    val start = retainDays?.let { day - it } ?: 0L
    val result = mutableListOf<PriceObservation>()
    readableDatabase.query("observations", arrayOf("timestamp", "price"), "asin=? AND day>=? AND day<?",
      arrayOf(asin, start.toString(), day.toString()), null, null, "timestamp ASC").use { cursor ->
      while (cursor.moveToNext()) result.add(PriceObservation(cursor.getLong(0), cursor.getDouble(1)))
    }
    return result + events(asin, retainDays).mapNotNull {
      if (it.kind == MarketKind.LOWEST && it.value != null && it.timestamp / DAY_MS < day)
        PriceObservation(it.timestamp, it.value) else null
    }
  }

  fun prune(retainDays: Int?) {
    if (retainDays != null) {
      writableDatabase.delete("observations", "day < ?",
        arrayOf((System.currentTimeMillis() / DAY_MS - retainDays).toString()))
      writableDatabase.delete("market_events", "timestamp < ?",
        arrayOf((System.currentTimeMillis() - retainDays.toLong() * DAY_MS).toString()))
    }
  }
  fun clear() {
    val db = writableDatabase
    db.beginTransaction()
    try {
      db.delete("observations", null, null)
      db.delete("market_events", null, null)
      db.setTransactionSuccessful()
    } finally { db.endTransaction() }
  }
}

enum class MatchConfidence(val label: String, val priority: Int) {
  HIGH("High", 3), MEDIUM("Medium", 2), LOW("Low", 1)
}

private data class Match(
  val product: AmazonProduct,
  val reason: String,
  val confidence: MatchConfidence,
  val score: Double,
  val quantityPlan: QuantityPlan? = null
)
private data class ScanCandidate(val listing: EbayListing, val category: String, val sourceKey: String = "")
private data class PendingMatch(val candidate: ScanCandidate, val match: Match)
private data class BatchPriceResult(
  val prices: Map<String, AmazonPriceResult>,
  val errors: Map<String, String>,
  val unassignedError: String,
  val throttled: Boolean = false
)

enum class ScannerSort {
  PROFIT, RANK, NAME, BUYING_PRICE, MARGIN, ROI, MATCH_PRIORITY, REVIEW_SCORE, TOTAL_LOT_PROFIT
}

data class Deal(
  val name: String,
  val ebayPrice: Double,
  val amazonPrice: Double,
  val shipping: Double,
  val feePercent: Double,
  val otherCosts: Double,
  val category: String = "Other",
  val ebayUrl: String = "",
  val amazonUrl: String = "",
  val notes: String = "",
  val status: String = "Watching",
  val sourceKey: String = "",
  val estimateAvailable: Boolean = true,
  val imageUrl: String = "",
  val rankAtScan: Int? = null,
  val confidenceAtScan: String = "",
  val basisAtScan: String = "",
  val quantityLabel: String = "",
  val lotCostAtScan: Double? = null,
  val lotCashAtScan: Double? = null,
  val scarcityAtScan: String = ""
) {
  val profit: Double
    get() = amazonPrice - ebayPrice - shipping -
      (amazonPrice * feePercent / 100.0) - otherCosts
  val margin: Double
    get() = if (amazonPrice > 0) profit / amazonPrice * 100.0 else 0.0
  val investment: Double
    get() = ebayPrice + shipping + otherCosts +
      (amazonPrice * feePercent / 100.0)
  val roi: Double
    get() = if (investment > 0) profit / investment * 100.0 else 0.0
  val score: Int
    get() {
      val p = (profit.coerceAtLeast(0.0) / 50.0 * 40.0)
        .coerceIn(0.0, 40.0)
      val m = (margin.coerceAtLeast(0.0) / 30.0 * 30.0)
        .coerceIn(0.0, 30.0)
      val r = (roi.coerceAtLeast(0.0) / 100.0 * 30.0)
        .coerceIn(0.0, 30.0)
      return (p + m + r).toInt()
    }
  fun maximumBuyingPrice(targetProfit: Double): Double =
    amazonPrice - (amazonPrice * feePercent / 100.0) -
      shipping - otherCosts - targetProfit
}

private fun ScannerDeal.toSavedDeal(): Deal {
  val plan = quantityPlan
  val costShare = plan?.let { it.amazonUnits.toDouble() / it.ebayUnits } ?: 1.0
  val name = amazon.title + (plan?.let { " — per ${it.amazonUnits}-pack (allocated cost)" } ?: "")
  val sale = if (hasEstimate) sellingPrice / sales else 0.0
  val rate = if (hasEstimate) feePercent.coerceIn(0.0, 100.0) else 0.0
  val extra = if (hasEstimate) otherCosts / sales + (estimatedFee / sales - sale * rate / 100.0).coerceAtLeast(0.0) else 0.0
  val details = listOfNotNull(
    when (basis) {
      EstimateBasis.CURRENT -> "Price at scan; verify current prices and exact match."
      EstimateBasis.HISTORICAL -> "Historical ${historyPeriod.label} median scenario, not a current offer or completed sale."
      EstimateBasis.UNPRICED -> "Unpriced watch only. Enter a current selling price and applicable fees before relying on an estimate."
    },
    "${matchConfidence.label} priority: $matchReason",
    "Selling eligibility when saved: ${sellerEligibility.label}. Recheck your Amazon seller account before buying.",
    sourceAtScan.takeIf { it.isNotBlank() }?.let { "Discovery: $it" },
    "eBay title at scan: ${ebay.title}",
    "eBay item ${ebayItemNumber(ebay.listingId)} · seller: ${ebay.sellerName.ifBlank { "Unavailable" }}.",
    plan?.let { "Quantity-adjusted per Amazon pack: one eBay lot of ${it.ebayUnits} units costs ${money(buyingTotal)} with shipping; ${it.sellablePacks} complete ${it.amazonUnits}-packs, ${it.leftovers} leftover units retain ${money(leftoverInventoryCost)} of the cost. " +
      (if (hasEstimate) "Estimated profit for complete packs: ${money(profit)}. Cash surplus after full lot cost: ${money(cashSurplus)}. " else "") + "Verify retail packaging." },
    if (fulfillmentCostMissing && hasEstimate) "Fulfillment cost not included; verify fees." else null,
    if (hasEstimate) "Fees: $referralDescription. Fulfillment: $fulfillmentAssumption. eBay import charges: ${money(ebay.importCost ?: 0.0)} per lot." else null
  ).joinToString("\n")
  return Deal(name, ebay.price * costShare, sale, ((ebay.shipping ?: 0.0) + (ebay.importCost ?: 0.0)) * costShare, rate, extra,
    category, ebay.url, amazon.url, details, "Watching", listingKey(ebay) + "|" + amazon.asin, hasEstimate,
    imageUrl = amazon.imageUrl, rankAtScan = amazon.rank, confidenceAtScan = matchConfidence.label,
    basisAtScan = basis.name, quantityLabel = plan?.let { "${it.ebayUnits} units → ${it.sellablePacks} × ${it.amazonUnits}-pack · ${it.leftovers} leftover" }.orEmpty(),
    lotCostAtScan = buyingTotal.takeIf { plan != null }, lotCashAtScan = cashSurplus.takeIf { plan != null && hasEstimate },
    scarcityAtScan = scarcitySignal(this))
}

private fun Deal.compositeEstimateNeedsRecheck(): Boolean =
  (quantityLabel.isNotBlank() && componentPackageRisk(name)) ||
    notes.lineSequence().firstOrNull { it.startsWith("eBay title at scan: ") }
      ?.let {
        val sourceTitle = it.removePrefix("eBay title at scan: ")
        val catalogTitle = name.substringBefore(" — per ")
        functionalComponentConflict(sourceTitle, name) != null || productFormConflict(sourceTitle, name) != null ||
          refrigeratorModelConflict(sourceTitle, catalogTitle) || retailContentsConflict(sourceTitle, catalogTitle) ||
          retainedRetailPlanConflict(sourceTitle, catalogTitle, quantityLabel)
      } == true

private fun sameSavedDeal(a: Deal, b: Deal): Boolean {
  if (a.sourceKey.isNotBlank() && b.sourceKey.isNotBlank()) return a.sourceKey == b.sourceKey
  if (a.ebayUrl.isNotBlank() && b.ebayUrl.isNotBlank() && a.amazonUrl.isNotBlank() && b.amazonUrl.isNotBlank() &&
      a.ebayUrl == b.ebayUrl && a.amazonUrl == b.amazonUrl) return true
  return a.name.trim().equals(b.name.trim(), true) && a.ebayPrice == b.ebayPrice && a.amazonPrice == b.amazonPrice
}

private fun money(value: Double): String =
  "\$" + "%.2f".format(Locale.US, value)
private fun percent(value: Double): String =
  "%.1f".format(Locale.US, value) + "%"
private fun nonnegative(value: String): Double? =
  value.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
private fun finiteNumber(value: String): Double? =
  value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
private fun validFee(value: String): Double? =
  nonnegative(value)?.takeIf { it <= 100.0 }

private val normalizationPattern = Regex("[^a-z0-9]")
private fun normalized(value: String): String =
  value.lowercase(Locale.US).replace(normalizationPattern, "")

// Normalize valid GTIN lengths to the same representation, retaining leading zeros.
// Check digits help reject placeholders or invalid numbers.
private fun canonicalGtin(value: String): String? {
  val cleaned = value.trim().replace(Regex("[ -]"), "")
  if (cleaned.length !in listOf(8, 12, 13, 14) ||
    !cleaned.all { it in '0'..'9' } ||
    cleaned.all { it == '0' }) return null
  val sum = cleaned.dropLast(1).reversed().mapIndexed { i, char ->
    (char - '0') * if (i % 2 == 0) 3 else 1
  }.sum()
  if ((10 - sum % 10) % 10 != cleaned.last() - '0') return null
  return cleaned.padStart(14, '0')
}

private fun jsonIdentifiers(item: JSONObject): List<String> {
  val found = mutableListOf<String>()
  val groups = item.optJSONArray("identifiers") ?: JSONArray()
  for (i in 0 until groups.length()) {
    val values = groups.optJSONObject(i)?.optJSONArray("identifiers") ?: continue
    for (j in 0 until values.length()) {
      val identifier = values.optJSONObject(j) ?: continue
      val type = identifier.optString("identifierType", "")
      if (type.isNotBlank() &&
        type.uppercase(Locale.US) !in listOf("UPC", "EAN", "GTIN", "GTIN14", "GTIN13", "GTIN12", "GTIN8"))
        continue
      canonicalGtin(identifier.optString("identifier", ""))?.let { found.add(it) }
    }
  }
  val assigned = item.optJSONObject("attributes")
    ?.optJSONArray("externally_assigned_product_identifier") ?: JSONArray()
  for (i in 0 until assigned.length()) {
    val value = assigned.optJSONObject(i) ?: continue
    val type = value.optString("type", "").uppercase(Locale.US)
    if (type in setOf("UPC", "EAN", "GTIN", "GTIN14", "GTIN13", "GTIN12", "GTIN8")) {
      canonicalGtin(value.optString("value", ""))?.let { found.add(it) }
    }
  }
  return found.distinct()
}

private fun ebayAspect(item: JSONObject, requested: String): String {
  val aspects = item.optJSONArray("localizedAspects") ?: JSONArray()
  for (i in 0 until aspects.length()) {
    val aspect = aspects.optJSONObject(i) ?: continue
    if (aspect.optString("name").equals(requested, true)) {
      return aspect.optString("value", "").trim()
    }
  }
  return ""
}

private fun firstAspect(item: JSONObject, vararg names: String): String =
  names.asSequence().map { ebayAspect(item, it) }
    .firstOrNull { knownValue(it).isNotBlank() }.orEmpty()

private fun ebayIdentifiers(item: JSONObject): List<String> {
  val found = mutableListOf<String>()
  for (key in listOf("gtin", "upc", "ean")) {
    canonicalGtin(item.optString(key, ""))?.let { found.add(it) }
  }
  val gtins = item.optJSONArray("gtins") ?: JSONArray()
  for (i in 0 until gtins.length()) {
    canonicalGtin(gtins.optString(i))?.let { found.add(it) }
  }
  for (key in listOf("UPC", "EAN", "GTIN", "GTIN-14", "GTIN-13", "GTIN-12", "GTIN-8")) {
    canonicalGtin(ebayAspect(item, key))?.let { found.add(it) }
  }
  return found.distinct()
}

private fun ebayModels(item: JSONObject): List<String> =
  listOf(item.optString("mpn", ""), item.optString("model", ""),
    ebayAspect(item, "MPN"), ebayAspect(item, "Model"),
    ebayAspect(item, "Model Number"), ebayAspect(item, "LEGO Set Number"),
    ebayAspect(item, "Manufacturer Part Number"))
    .map { it.trim() }.filter { modelValue(it).isNotBlank() }.distinctBy { modelValue(it) }

private fun positiveInteger(value: String): Int? =
  value.trim().replace(",", "").toIntOrNull()?.takeIf { it > 0 }

private fun choiceListing(title: String): Boolean =
  Regex("\\b(?:you pick|you choose|choose your|pick your|your choice|select your|choose from|pick from|choice of|(?:choose|pick|select) (?:a |the )?(?:colou?r|size|style|model|variant)|assorted styles|various styles)\\b",
    RegexOption.IGNORE_CASE).containsMatchIn(title)

// A seller's structured brand/MPN can contradict the listing's title.
// Do not price expressly generic substitutes as the referenced brand.
private val explicitAftermarketWording = Regex(
  """\b(?:aftermarket|third[-\s]+party|remanufactured|re[-\s]?manufactured|non[-\s]?oem|""" +
    """not\s+oem|generic\s+(?:toner|ink|cartridges?|filters?)|""" +
    """compatible\s+(?:(?!with\b|for\b)[a-z0-9-]+\s+){0,4}""" +
    """(?:(?:toner|ink)\s+cartridges?|cartridges?|replacement\s+filters?)|""" +
    """refilled\s+(?:(?:toner|ink)\s+)?cartridges?)\b""",
  RegexOption.IGNORE_CASE)
private val genuineManufacturerWording = Regex(
  """\b(?:genuine|authentic|original|oem)\b""", RegexOption.IGNORE_CASE)

private fun alternativeListing(title: String, brand: String, evaluateReference: Boolean = true): Boolean {
  val text = title.trim().lowercase(Locale.US)
  val explicit = Regex(
    """\b(?:alt[.]?\s+(?:of|to|for)|alternative\s+(?:of|to|for)|""" +
      """generic\s+(?:bricks|building\s+blocks|building\s+set)|""" +
      """(?:non[-\s]?genuine|non[-\s]?authentic|not\s+(?:genuine|authentic|original|official)|""" +
      """knock[-\s]?off|look[-\s]?alike|off[-\s]?brand))\b"""
  )
  if (explicit.containsMatchIn(text) || explicitAftermarketWording.containsMatchIn(text)) return true
  val declaredBrand = brand.trim()
  if (knownValue(declaredBrand).isBlank()) return false
  val escaped = Regex.escape(declaredBrand.lowercase(Locale.US))
  val contradiction = Regex(
    """\b(?:not\s+(?:(?:a|an|real|genuine|authentic|original)\s+)*|""" +
      """non[-\s]|replica\s+of\s+|""" +
      """substitute\s+for\s+)""" + escaped + """\b"""
  )
  if (contradiction.containsMatchIn(text)) return true
  if (!evaluateReference) return false
  // Genuine Brother toner may say "compatible with Brother printers". The
  // manufacturer's name must describe the offered item, not just its host.
  val offered = offeredIdentity(title)
  return offered.reference.isNotBlank() && titleNamesBrand(offered.reference, brand) &&
    !titleNamesBrand(offered.offered, brand)
}

private fun isFactoryNew(listing: EbayListing): Boolean =
  listing.condition.trim().lowercase(Locale.US) in setOf(
    "new", "brand new", "new with tags", "new with box", "brand new with tags"
  )

// The Browse API ID is authoritative. Preserve a selected variation instead
// of stripping its routing information along with tracking parameters.
private val ebayBrowseId = Regex("""v1\|([0-9]+)\|([0-9]+)""")
private fun ebayItemNumber(id: String): String =
  ebayBrowseId.matchEntire(id)?.groupValues?.get(1).orEmpty()

private fun canonicalEbayUrl(id: String): String {
  val match = ebayBrowseId.matchEntire(id) ?: return ""
  val (item, variation) = match.destructured
  return "https://www.ebay.com/itm/$item" + if (variation == "0") "" else "?var=$variation"
}

private fun listingKey(listing: EbayListing): String =
  listing.listingId.ifBlank {
    listing.url.substringBefore('?').ifBlank {
      normalized(listing.title) + "|" + listing.price + "|" + listing.shipping
    }
  }

// Durable identity keys are separate from the short search rotation window.
private val savedBrowseIdentity = Regex("""^v1\|([0-9]+)\|([0-9]+)(?:\|[A-Z0-9]{10})?$""")
private val ebayIdentityUrl = Regex("""^https?://(?:[a-z0-9-]+\.)?ebay\.com/itm/(?:[^/?#]+/)?([0-9]+)(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
private val ebayVariationParam = Regex("""[?&]var=([0-9]+)(?:[&#]|$)""")
private fun discoveryListingIdentity(key: String, url: String = ""): String? {
  savedBrowseIdentity.matchEntire(key)?.let { return "v1|${it.groupValues[1]}|${it.groupValues[2]}" }
  val link = url.ifBlank { key }
  val item = ebayIdentityUrl.find(link)?.groupValues?.get(1) ?: return null
  val variation = ebayVariationParam.find(link)?.groupValues?.get(1) ?: "0"
  return "v1|$item|$variation"
}

// Report the original upstream status instead of hiding it behind HTTP 502.
private class WorkerRequestException(
  message: String,
  val throttled: Boolean,
  val retryAfterSeconds: Long?,
  val upstreamStatus: Int
) : IllegalStateException(message)

private class EbayUnavailableException(message: String) : IllegalStateException(message)
private fun unavailableEbayListing(error: Exception): Boolean =
  error is EbayUnavailableException ||
    (error is WorkerRequestException && error.upstreamStatus in setOf(404, 410))

private class ScanStoppedException : Exception("Scan stopped")

// Recover only transient transport failures. HTTP responses (including quota,
// validation and unavailable-offer errors) keep their existing handling.
// Never retry a certificate/TLS or protocol error as if it were an outage.
private fun retryableConnectionFailure(error: Exception): Boolean =
  error is IOException && error !is SSLException && error !is ProtocolException

private class ScanConnectionRecovery(
  private val stop: () -> Boolean,
  private val onStatus: (String) -> Unit,
  private val onRetry: () -> Unit,
  private val awaitResume: suspend (String) -> Unit
) {
  suspend fun <T> request(label: String, block: suspend () -> T): T {
    var failures = 0
    while (true) {
      if (stop()) throw ScanStoppedException()
      try {
        return block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (!retryableConnectionFailure(e)) throw e
        if (stop()) throw ScanStoppedException()
        failures++
        val retryDelays = longArrayOf(2_000L, 5_000L, 15_000L, 30_000L, 60_000L)
        val errorType = e.javaClass.simpleName
        if (failures > retryDelays.size) {
          awaitResume("$label — $errorType after ${retryDelays.size} automatic retries. " +
            "Check the connection and tap Resume scan. Completed results are retained while the process remains running.")
          failures = 0
        } else {
          onRetry()
          val waitMs = retryDelays[failures - 1]
          val deadline = SystemClock.elapsedRealtime() + waitMs
          var lastSeconds = -1L
          while (true) {
            if (stop()) throw ScanStoppedException()
            val remaining = deadline - SystemClock.elapsedRealtime()
            if (remaining <= 0L) break
            val seconds = (remaining + 999L) / 1000L
            if (seconds != lastSeconds) {
              onStatus("$label — $errorType. Retrying in ${seconds}s (retry $failures/${retryDelays.size}).")
              lastSeconds = seconds
            }
            delay(minOf(remaining, 250L))
          }
        }
      }
    }
  }
}

private fun workerError(path: String, code: Int, response: String): WorkerRequestException {
  val json = runCatching { JSONObject(response) }.getOrNull()
  val actualStatus = json?.optInt("upstreamStatus", code) ?: code
  val label = json?.optString("error", "")?.takeIf { it.isNotBlank() }
    ?: path.substringBefore('?')
  val detail = json?.optJSONObject("details")?.optJSONArray("errors")?.optJSONObject(0)
    ?: json?.optJSONArray("errors")?.optJSONObject(0)
  val detailCode = detail?.optString("code", "").orEmpty()
  val detailMessage = detail?.optString("message", "").orEmpty().take(120)
  val throttled = actualStatus == 429 || detailCode.equals("QuotaExceeded", true) ||
    detailCode.equals("TooManyRequests", true)
  val retry = json?.optString("retryAfter", "")?.toLongOrNull()?.takeIf { it >= 0 }
  val info = listOf(detailCode, detailMessage).filter { it.isNotBlank() }.joinToString(": ")
  return WorkerRequestException(
    "$label (HTTP $code, upstream $actualStatus)" + if (info.isNotBlank()) " — $info" else "",
    throttled, retry, actualStatus
  )
}

// All existing Worker routes and request/response formats are preserved.
private suspend fun workerGet(path: String, timeout: Int = 25000): JSONObject =
  withContext(Dispatchers.IO) {
    val connection = URL(WORKER_URL + path).openConnection() as HttpURLConnection
    try {
      connection.requestMethod = "GET"
      connection.connectTimeout = 15000
      connection.readTimeout = timeout
      val code = connection.responseCode
      val stream = if (code in 200..299) connection.inputStream else connection.errorStream
      val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
      if (code !in 200..299) {
        throw workerError(path, code, response)
      }
      val json = JSONObject(response)
      if (!json.optBoolean("success", true)) {
        throw IllegalStateException(json.optString("error", "Request failed.").take(200))
      }
      json
    } finally {
      connection.disconnect()
    }
  }

// Conservative default pacing for the Amazon usage plan. One shared mutex
// per operation also covers manual lookups in this process.
private val catalogLock = Mutex()
private val priceLock = Mutex()
private var lastCatalogRequest: Long? = null
private var lastPriceRequest: Long? = null

private suspend fun waitForAmazonSlot(
  deadline: Long,
  stop: () -> Boolean,
  onWait: (String) -> Unit,
  label: String
) {
  var lastSeconds = -1L
  while (true) {
    if (stop()) throw ScanStoppedException()
    val remaining = deadline - SystemClock.elapsedRealtime()
    if (remaining <= 0L) return
    val seconds = (remaining + 999L) / 1000L
    if (seconds != lastSeconds) {
      onWait("$label — waiting ${seconds}s for Amazon's request allowance")
      lastSeconds = seconds
    }
    delay(minOf(remaining, 250L))
  }
}

private suspend fun pacedAmazonGet(
  path: String,
  pricing: Boolean,
  stop: () -> Boolean = { false },
  onWait: (String) -> Unit = {},
  beforeRequest: suspend () -> Unit = {}
): JSONObject {
  val mutex = if (pricing) priceLock else catalogLock
  val interval = if (pricing) 31_000L else 700L
  val label = if (pricing) "Amazon pricing" else "Amazon catalog"
  return mutex.withLock {
    var retryDeadline = 0L
    for (attempt in 0..1) {
      val last = if (pricing) lastPriceRequest else lastCatalogRequest
      val next = if (last == null) 0L else last + interval
      waitForAmazonSlot(maxOf(next, retryDeadline), stop, onWait, label)
      beforeRequest()
      if (stop()) throw ScanStoppedException()
      val now = SystemClock.elapsedRealtime()
      if (pricing) lastPriceRequest = now else lastCatalogRequest = now
      try {
        return@withLock workerGet(path)
      } catch (e: WorkerRequestException) {
        // Retry once only when the upstream response explicitly indicates throttling.
        if (!e.throttled || attempt == 1 || (e.retryAfterSeconds ?: 0L) > 120L) throw e
        val retryMs = (e.retryAfterSeconds ?: if (pricing) 31L else 3L) * 1000L
        retryDeadline = SystemClock.elapsedRealtime() + maxOf(interval, retryMs)
      }
    }
    throw IllegalStateException("Amazon request did not complete.")
  }
}


private data class EbaySearchPage(
  val listings: List<EbayListing>, val hasMore: Boolean, val fingerprint: String
)

private suspend fun searchEbayPage(query: DiscoveryQuery, limit: Int, offset: Int,
  reverse: Boolean = false, gtin: String? = null, maxPrice: Double? = null,
  deliveryZip: String = DEFAULT_DELIVERY_ZIP, market: MarketSweepRequest? = null): EbaySearchPage {
  require(limit in 1..EBAY_PAGE_MAX && offset in 0..9999 && offset % limit == 0)
  val term = if (gtin != null) "gtin=${URLEncoder.encode(gtin, "UTF-8")}" else "q=${URLEncoder.encode(query.keyword, "UTF-8")}"
  val categoryParams = query.categoryId?.let { "&categoryId=$it" }.orEmpty()
  val newParam = if (query.categoryId != null || reverse) "&newOnly=1" else ""
  val ceiling = maxPrice?.let { kotlin.math.floor(it * 100.0) / 100.0 }?.takeIf { it >= 0.01 }
  val priceParam = ceiling?.let { "&maxPrice=${"%.2f".format(Locale.US, it)}" }.orEmpty()
  require(deliveryZip.matches(Regex("[0-9]{5}")))
  val path = if (market != null) {
    require(gtin == null && query == market.query && reverse)
    val marketTerm = if (market.keyword.isBlank()) "" else "q=${URLEncoder.encode(market.keyword, "UTF-8")}&"
    val lo = "%.2f".format(Locale.US,market.minCents / 100.0)
    val hi = "%.2f".format(Locale.US,market.maxCents / 100.0)
    "market-search?${marketTerm}categoryId=${market.categoryId}&newOnly=1&minPrice=$lo&maxPrice=$hi&sort=${market.sort}&limit=$limit&offset=$offset&zip=$deliveryZip"
  } else "search?$term&limit=$limit&offset=$offset$categoryParams$newParam$priceParam&zip=$deliveryZip"
  val json = workerGet(path, 20000)
  val contextApplied = json.optJSONObject("flipFinderSearch")
  if (contextApplied == null || contextApplied.optInt("shippingContextVersion", 0) < 1 ||
      contextApplied.optString("deliveryZip", "") != deliveryZip)
    throw IllegalStateException("Deploy the shipping-context Worker before scanning.")
  if (market != null && (contextApplied.optInt("marketSweepVersion",0) < 1 ||
      !contextApplied.optBoolean("fixedPriceOnly",false) ||
      contextApplied.optString("marketSort") != market.sort ||
      contextApplied.optBoolean("categoryOnly",false) != market.keyword.isBlank() ||
      kotlin.math.abs(contextApplied.optDouble("minPrice",-1.0) - market.minCents / 100.0) > 0.0001 ||
      kotlin.math.abs(contextApplied.optDouble("maxPrice",-1.0) - market.maxCents / 100.0) > 0.0001))
    throw IllegalStateException("Market Sweep requires the market-search Worker.")
  if (reverse) {
    val applied = json.optJSONObject("flipFinderSearch")
    if (applied == null || applied.optInt("reverseSearchVersion", 0) < 1 ||
        !applied.optBoolean("newOnly", false) ||
        (gtin != null && applied.optString("gtin") != gtin) ||
        (ceiling != null && kotlin.math.abs(applied.optDouble("maxPrice", -1.0) - ceiling) > 0.0001))
      throw IllegalStateException("Amazon-first needs the updated reverse-search Worker.")
  }
  if (query.categoryId != null) {
    val applied = json.optJSONObject("flipFinderSearch")
    if (applied == null || applied.optString("categoryId") != query.categoryId ||
        !applied.optBoolean("newOnly", false))
      throw IllegalStateException("Automatic category filters unavailable. Update the discovery Worker first.")
  }
  val items = json.optJSONArray("itemSummaries") ?: JSONArray()
  if (json.has("offset") && json.optInt("offset", -1) != offset)
    throw IllegalStateException("eBay page offset did not advance. Deploy the pagination Worker first.")
  val pageKeys = mutableListOf<String>()
  val results = mutableListOf<EbayListing>()
  for (i in 0 until items.length()) {
    val item = items.optJSONObject(i) ?: continue
    pageKeys.add(item.optString("itemId", "").ifBlank {
      item.optString("itemWebUrl", "").ifBlank { item.optString("title", "") }
    })
    val priceObject = item.optJSONObject("price") ?: continue
    val price = nonnegative(priceObject.optString("value")) ?: continue
    val currency = priceObject.optString("currency", "")
    val shippingQuote = ebayShipping(item, currency, deliveryZip)
    val shipping = shippingQuote.cost
    val models = ebayModels(item)
    val title = item.optString("title", "Untitled listing")
    val quantityEvidence = ebayQuantityEvidence(item, title)
    val listingId = item.optString("itemId", "")
    val safeUrl = canonicalEbayUrl(listingId)
    if (safeUrl.isBlank() || ebayAvailability(item) == "OUT_OF_STOCK") continue
    results.add(
      EbayListing(
        title = title,
        price = price,
        currency = currency,
        condition = item.optString("condition", "Not specified"),
        url = safeUrl,
        shipping = shipping,
        shippingText = shippingQuote.description,
        identifiers = ebayIdentifiers(item),
        brand = item.optString("brand", "").takeIf { knownValue(it).isNotBlank() }
          ?: ebayAspect(item, "Brand"),
        model = models.firstOrNull().orEmpty(),
        listingId = listingId,
        models = models,
        packQuantity = quantityEvidence.count,
        pieceCount = positiveInteger(firstAspect(item, "Number of Pieces", "Piece Count")),
        color = firstAspect(item, "Color", "Colour"),
        size = firstAspect(item, "Size"),
        choiceListing = choiceListing(title),
        alternativeListing = alternativeListing(title,
          item.optString("brand", "").takeIf { knownValue(it).isNotBlank() }
            ?: ebayAspect(item, "Brand")),
        restricted = item.optBoolean("adultOnly", false) || excludedResearchTitle(title),
        quantityEvidence = quantityEvidence,
        ambiguousLot = mixedLot.containsMatchIn(title),
        deliveryUnavailable = shippingQuote.pickupOnly,
        importCost = shippingQuote.importCost, originCountry = ebayOrigin(item),
        deliveryWindow = shippingQuote.deliveryWindow, sellerFeedback = ebayFeedback(item),
        sellerName = ebaySellerName(item), deliveryZip = deliveryZip,
        availability = ebayAvailability(item),
        material = firstAspect(item, "Material"),
        reportedPackHints = ebayReportedPackCounts(item).filter { it in 2..999 }.distinct(),
        capturedComponentAbsence = componentAbsenceEvidence(title, item.optString("shortDescription", "")),
        capturedRetailDisqualification = retailSupplyDisqualification(title, item.optString("shortDescription", ""))
      )
    )
  }
  val next = json.optString("next", "").takeIf { it.isNotBlank() && it != "null" }
  val total = json.optInt("total", -1)
  val hasMore = items.length() > 0 && offset + limit < 10000 &&
    (next != null || (items.length() >= limit && (total < 0 || offset + limit < total)))
  // Keep the fingerprint based on raw items, not only those with usable prices.
  return EbaySearchPage(results, hasMore, pageKeys.joinToString("|"))
}

private data class EbayShippingQuote(val cost: Double?, val description: String,
  val pickupOnly: Boolean = false, val locationMismatch: Boolean = false,
  val importCost: Double? = null, val deliveryWindow: String = "")

private fun isPickupOption(option: JSONObject): Boolean {
  val codes = listOf("type", "shippingServiceCode", "shippingServiceName", "shippingCarrierCode")
    .map { option.optString(it, "").lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") }
  return codes.any { it.contains("pickup") || it.contains("collectinperson") || it.contains("clickandcollect") }
}

private fun ebayOrigin(item: JSONObject): String =
  item.optJSONObject("itemLocation")?.optString("country", "").orEmpty().trim().uppercase(Locale.US)
    .takeIf { it.matches(Regex("[A-Z]{2}")) }.orEmpty()

private fun ebaySellerName(item: JSONObject): String =
  item.optJSONObject("seller")?.optString("username", "").orEmpty().trim()
    .takeUnless { it.equals("null", true) }.orEmpty()

// An explicit end date or out-of-stock estimate is negative evidence.
// Missing availability is not evidence of stock, nor proof of an ended listing.
private fun ebayAvailability(item: JSONObject): String {
  val endDate = item.optString("itemEndDate", "")
  val end = runCatching { Instant.parse(endDate) }.getOrNull()
  if (end != null && !end.isAfter(Instant.now())) return "OUT_OF_STOCK"
  val rows = item.optJSONArray("estimatedAvailabilities") ?: return ""
  val statuses = (0 until rows.length()).mapNotNull {
    rows.optJSONObject(it)?.optString("estimatedAvailabilityStatus", "")
      ?.takeIf { status -> status.isNotBlank() }
  }
  return when {
    statuses.any { it == "IN_STOCK" || it == "LIMITED_STOCK" } -> "IN_STOCK"
    statuses.isNotEmpty() && statuses.all { it == "OUT_OF_STOCK" } -> "OUT_OF_STOCK"
    else -> ""
  }
}

private fun ebayFeedback(item: JSONObject): String {
  val seller = item.optJSONObject("seller") ?: return ""
  val feedback = seller.optDouble("feedbackPercentage", Double.NaN)
  val count = seller.optLong("feedbackScore", -1L)
  return listOfNotNull(feedback.takeIf { it.isFinite() && it in 0.0..100.0 }?.let { percent(it) + " positive" },
    count.takeIf { it >= 0 }?.let { "$it feedback" }).joinToString(" · ")
}

private fun ebayShipping(item: JSONObject, currency: String, deliveryZip: String,
  origin: String = ebayOrigin(item)): EbayShippingQuote {
  val options = item.optJSONArray("shippingOptions") ?: JSONArray()
  var pickupOptions = 0
  var mismatchedLocations = 0
  val quotes = mutableListOf<EbayShippingQuote>()
  for (i in 0 until options.length()) {
    val option = options.optJSONObject(i) ?: continue
    // Pickup can be priced at zero, but is not shipping to the delivery ZIP.
    if (isPickupOption(option)) { pickupOptions++; continue }
    // If eBay explicitly returns a different destination, don't use that quote.
    val location = option.optJSONObject("shipToLocationUsedForEstimate")
    val country = location?.optString("country", "").orEmpty().trim().uppercase(Locale.US)
    val postal = location?.optString("postalCode", "").orEmpty().trim()
    if ((country.matches(Regex("[A-Z]{2}")) && country != "US") ||
        (postal.take(5).matches(Regex("[0-9]{5}")) && postal.take(5) != deliveryZip)) {
      mismatchedLocations++
      continue
    }
    val amount = option.optJSONObject("shippingCost") ?: continue
    // A missing or malformed amount never means zero, and no currency conversion
    // is assumed. A numeric 0.00 from eBay is a legitimate free delivery quote.
    if (amount.optString("currency", "").uppercase(Locale.US) != currency.uppercase(Locale.US)) continue
    val deliveryCost = nonnegative(amount.optString("value", "")) ?: continue
    val importObject = option.optJSONObject("importCharges")
    val importCost = if (importObject != null && importObject.optString("currency", "").equals(currency, true))
      nonnegative(importObject.optString("value", ""))
    else if (!option.has("importCharges") && origin == "US") 0.0 else null
    val dates = listOf(option.optString("minEstimatedDeliveryDate", ""), option.optString("maxEstimatedDeliveryDate", ""))
      .map { it.take(10) }.filter { it.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) }.distinct()
    quotes.add(EbayShippingQuote(deliveryCost,
      if (deliveryCost == 0.0) "Free shipping to ZIP $deliveryZip" else "$currency ${"%.2f".format(Locale.US, deliveryCost)} to ZIP $deliveryZip",
      importCost = importCost, deliveryWindow = dates.joinToString(" – ")))
  }
  val cheapest = quotes.filter { it.importCost != null }.minByOrNull { (it.cost ?: 0.0) + (it.importCost ?: 0.0) }
    ?: quotes.minByOrNull { it.cost ?: Double.MAX_VALUE }
  if (cheapest != null) return cheapest
  if (options.length() > 0 && pickupOptions == options.length())
    return EbayShippingQuote(null, "Pickup only; no delivery quote", pickupOnly = true)
  if (mismatchedLocations > 0)
    return EbayShippingQuote(null, "Shipping quote not valid for ZIP $deliveryZip", locationMismatch = true)
  return EbayShippingQuote(null, "Shipping quote unavailable for ZIP $deliveryZip")
}

private fun ebayReportedPackCounts(item: JSONObject): List<Int> {
  // Do not consult stock available, quantity remaining or Unit Quantity.
  val fields = listOf("Number in Pack", "Pack Quantity", "Package Quantity", "Number of Items")
  return fields.mapNotNull { positiveInteger(ebayAspect(item, it)) } +
    listOfNotNull(item.optInt("lotSize", 0).takeIf { it > 0 })
}

// Browse getItem can return the full HTML seller description. Convert it to
// bounded plain text without loading links, styles, images or scripts.
private fun ebaySellerDescription(item: JSONObject): String {
  val raw = item.optString("description", "").takeUnless { it.equals("null", true) }.orEmpty()
  if (raw.isBlank()) return ""
  val cleaned = raw.take(64_000).replace(Regex("""(?is)<(?:script|style)\b[^>]*>.*?</(?:script|style)>"""), " ")
  return if (Regex("""<[/!]?[a-zA-Z][^>]*>|&(?:nbsp|amp|lt|gt|quot|#\d+);""").containsMatchIn(cleaned))
    android.text.Html.fromHtml(cleaned, android.text.Html.FROM_HTML_MODE_LEGACY).toString().take(48_000)
  else cleaned.take(48_000)
}
private fun ebayDetailText(item: JSONObject, full: String): String =
  listOf(item.optString("shortDescription", "").take(4000), full).filter { it.isNotBlank() }.distinct().joinToString("\n")

private fun ebayQuantityEvidence(item: JSONObject, title: String,
  description: String = item.optString("shortDescription", "")): QuantityEvidence {
  // Structured fields alone remain only a clue, never confirmation of a lot.
  return resolveEbayQuantityEvidence(title, ebayReportedPackCounts(item), firstAspect(item, "Size"), description)
}

private suspend fun fetchEbayDetails(listing: EbayListing,
  deliveryZip: String = DEFAULT_DELIVERY_ZIP, strictFresh: Boolean = false): EbayListing {
  if (canonicalEbayUrl(listing.listingId).isBlank())
    throw IllegalStateException("Missing valid eBay listing ID")
  val encoded = URLEncoder.encode(listing.listingId, "UTF-8")
  require(deliveryZip.matches(Regex("[0-9]{5}")))
  val root = workerGet("ebay-item?itemId=$encoded&zip=$deliveryZip", 20000)
  val contextApplied = root.optJSONObject("flipFinderShipping")
  if (contextApplied == null || contextApplied.optInt("shippingContextVersion", 0) < 1 ||
      contextApplied.optString("deliveryZip", "") != deliveryZip)
    throw IllegalStateException("Deploy the shipping-context Worker before scanning.")
  if (root.optString("itemId", "") != listing.listingId)
    throw IllegalStateException("eBay returned a different listing ID")
  val availability = ebayAvailability(root)
  if (availability == "OUT_OF_STOCK")
    throw EbayUnavailableException("eBay reports the original listing ended or out of stock.")
  val priceObject = root.optJSONObject("price")
  val freshCurrency = priceObject?.optString("currency", "")?.takeIf { it.isNotBlank() }
  val freshPrice = priceObject?.optString("value", "")?.let { nonnegative(it) }
  if (strictFresh && (freshCurrency == null || freshPrice == null))
    throw IllegalStateException("eBay did not return a current item price.")
  val currency = freshCurrency ?: listing.currency
  val price = freshPrice ?: listing.price
  val origin = ebayOrigin(root).ifBlank { if (strictFresh) "" else listing.originCountry }
  val detailQuote = ebayShipping(root, currency, deliveryZip, origin)
  val summaryFallback = listing.shipping.takeIf {
    !strictFresh && currency == listing.currency && origin == listing.originCountry && !detailQuote.pickupOnly && !detailQuote.locationMismatch &&
      !listing.deliveryUnavailable
  }
  val shipping = detailQuote.cost ?: summaryFallback
  val quoteDescription = if (detailQuote.cost == null && summaryFallback != null)
    "$currency ${"%.2f".format(Locale.US, summaryFallback)} (eBay search quote to ZIP $deliveryZip)"
    else detailQuote.description
  val freshTitle = root.optString("title", "").trim()
  val freshCondition = root.optString("condition", "").trim()
  if (strictFresh && (freshTitle.isBlank() || freshCondition.isBlank()))
    throw IllegalStateException("eBay did not return current title and condition.")
  val title = freshTitle.ifBlank { listing.title }
  val detailModels = ebayModels(root)
  val summaryModels = listing.models.map { modelValue(it) }.toSet()
  val detailModelValues = detailModels.map { modelValue(it) }.toSet()
  val modelConflict = summaryModels.isNotEmpty() && detailModelValues.isNotEmpty() &&
    summaryModels.intersect(detailModelValues).isEmpty()
  val models = detailModels.ifEmpty { listing.models }
  val brand = root.optString("brand", "").takeIf { knownValue(it).isNotBlank() }
    ?: firstAspect(root, "Brand").ifBlank { listing.brand }
  val ids = (ebayIdentifiers(root) + listing.identifiers).distinct()
  val completeSellerText = ebaySellerDescription(root)
  val detailText = ebayDetailText(root, completeSellerText)
  val freshQuantity = ebayQuantityEvidence(root, title, detailText)
  val sellerEvidence = parseListingDetailEvidence(completeSellerText).let {
    if (root.optString("description", "").length > 48_000) it.copy(individuallyBoxedClaim = false) else it
  }.let { evidence ->
    if (countedSupplyKind(title) == null) evidence else evidence.copy(
      supplyThicknessMils = supplyThicknessMils(detailText) +
        supplyThicknessMils("Thickness: " + firstAspect(root, "Thickness", "Film Thickness", "Pouch Thickness")),
      supplySealClaim = root.optString("description", "").length <= 48_000 &&
        supplySealedPackagingClaim(detailText),
      supplySealContradiction = sellerBoxDisqualifier.containsMatchIn(detailText) ||
        supplyLoosePack.containsMatchIn(detailText) || explicitMixedDescription.containsMatchIn(detailText))
  }
  val mergedQuantity = if (strictFresh) freshQuantity
    else mergeQuantityEvidence(listing.quantityEvidence, freshQuantity)
  // A summary can be stale. A multi-unit estimate must still be supported
  // by the current item title or explicit description fetched in details.
  val verifiedQuantity = if (!mergedQuantity.conflict && (mergedQuantity.count ?: 0) > 1 &&
      (!freshQuantity.textConfirmed || freshTitle.isBlank())) QuantityEvidence(null)
    else mergedQuantity
  return listing.copy(
    title = title, price = price, currency = currency,
    condition = freshCondition.ifBlank { listing.condition },
    url = canonicalEbayUrl(listing.listingId),
    shipping = shipping,
    shippingText = quoteDescription,
    originCountry = origin,
    importCost = if (detailQuote.cost != null) detailQuote.importCost else if (summaryFallback != null) listing.importCost else null,
    deliveryWindow = if (detailQuote.cost != null) detailQuote.deliveryWindow else if (summaryFallback != null) listing.deliveryWindow else "",
    sellerFeedback = ebayFeedback(root).ifBlank { listing.sellerFeedback },
    sellerName = ebaySellerName(root).ifBlank { if (strictFresh) "" else listing.sellerName },
    deliveryZip = deliveryZip,
    availability = availability,
    deliveryUnavailable = detailQuote.pickupOnly || (shipping == null && listing.deliveryUnavailable),
    identifiers = ids, brand = brand, model = models.firstOrNull().orEmpty(),
    models = models,
    packQuantity = verifiedQuantity.count,
    pieceCount = positiveInteger(firstAspect(root, "Number of Pieces", "Piece Count"))
      ?: listing.pieceCount,
    color = firstAspect(root, "Color", "Colour").ifBlank { listing.color },
    size = firstAspect(root, "Size").ifBlank { listing.size },
    material = firstAspect(root, "Material").ifBlank { listing.material },
    reportedPackHints = ebayReportedPackCounts(root).filter { it in 2..999 }.distinct(),
    sellerDetail = sellerEvidence,
    capturedRetailDisqualification = retailSupplyDisqualification(title, detailText) ?:
      (if (strictFresh) null else listing.retailDisqualification),
    capturedComponentAbsence = componentAbsenceEvidence(title, detailText) +
      (if (strictFresh) emptySet() else listing.capturedComponentAbsence + listing.componentEvidence),
    choiceListing = listing.choiceListing || choiceListing(title) ||
      choiceListing(detailText) || modelConflict ||
      (root.optString("itemGroupType", "").equals("SELLER_DEFINED_VARIATIONS", true) &&
        listing.listingId.endsWith("|0")) ||
      (canonicalBrandKey(brand).isNotBlank() && listing.identityFacts.brandKey.isNotBlank() &&
        canonicalBrandKey(brand) != listing.identityFacts.brandKey),
    alternativeListing = listing.alternativeListing || alternativeListing(title, brand) ||
      alternativeListing(detailText, brand, evaluateReference = false),
    detailed = true,
    restricted = listing.restricted || root.optBoolean("adultOnly", false) || excludedResearchTitle(title),
    quantityEvidence = verifiedQuantity,
    ambiguousLot = listing.ambiguousLot || mixedLot.containsMatchIn(title) ||
      mixedLot.containsMatchIn(root.optString("shortDescription", "")) ||
      explicitMixedDescription.containsMatchIn(completeSellerText)
  )
}

private fun attributeValues(item: JSONObject, vararg keys: String): List<String> {
  val attributes = item.optJSONObject("attributes") ?: return emptyList()
  val found = mutableListOf<String>()
  for (key in keys) {
    val values = attributes.optJSONArray(key) ?: continue
    for (i in 0 until values.length()) {
      val obj = values.optJSONObject(i) ?: continue
      val marketplace = obj.optString("marketplace_id", "")
      if (marketplace.isNotBlank() && marketplace != "ATVPDKIKX0DER") continue
      val value = obj.optString("value", "").trim()
      if (knownValue(value).isNotBlank()) found.add(value)
    }
  }
  return found.distinct()
}

private fun amazonParent(item: JSONObject): Boolean {
  val groups = item.optJSONArray("relationships") ?: return false
  for (i in 0 until groups.length()) {
    val relationships = groups.optJSONObject(i)?.optJSONArray("relationships") ?: continue
    for (j in 0 until relationships.length()) {
      val children = relationships.optJSONObject(j)?.optJSONArray("childAsins")
      if (children != null && children.length() > 0) return true
    }
  }
  return false
}

suspend fun searchAmazon(
  query: String,
  stop: () -> Boolean = { false },
  onWait: (String) -> Unit = {}
): List<AmazonProduct> {
  val encoded = URLEncoder.encode(query, "UTF-8")
  return searchAmazonPath("amazon-search?q=$encoded", stop, onWait = onWait)
}

// Amazon returns independent website display-group and classification ranks.
// Preserve every valid US rank instead of replacing the broad rank with a subrank.
private fun readAmazonCategoryRanks(
  item: JSONObject, arrayKey: String, idKey: String
): List<AmazonCategoryRank> {
  val groups = item.optJSONArray("salesRanks") ?: return emptyList()
  val ranks = mutableListOf<AmazonCategoryRank>()
  for (i in 0 until groups.length()) {
    val group = groups.optJSONObject(i) ?: continue
    if (group.optString("marketplaceId", "") != "ATVPDKIKX0DER") continue
    val entries = group.optJSONArray(arrayKey) ?: continue
    for (j in 0 until entries.length()) {
      val entry = entries.optJSONObject(j) ?: continue
      val value = entry.optInt("rank", -1)
      if (value <= 0) continue
      val id = entry.optString(idKey, "").trim().takeUnless { it == "null" }.orEmpty()
      val title = entry.optString("title", "").trim().takeUnless { it == "null" }.orEmpty()
      val label = title.ifBlank { id.ifBlank { "Category name unavailable" } }
      ranks.add(AmazonCategoryRank(id, label, value))
    }
  }
  return ranks.distinctBy { it.categoryId.ifBlank { it.category.lowercase(Locale.US) } }
}

private suspend fun searchAmazonPath(
  path: String,
  stop: () -> Boolean,
  beforeRequest: suspend () -> Unit = {},
  onWait: (String) -> Unit
): List<AmazonProduct> {
  val json = pacedAmazonGet(path, false, stop, onWait, beforeRequest)
  val resultsObject = json.optJSONObject("results") ?: json
  val items = resultsObject.optJSONArray("items")
    ?: json.optJSONArray("items") ?: JSONArray()
  val products = mutableListOf<AmazonProduct>()
  for (i in 0 until items.length()) {
    val item = items.optJSONObject(i) ?: continue
    val asin = item.optString("asin", "").trim()
    if (asin.isBlank()) continue
    val summary = item.optJSONArray("summaries")?.optJSONObject(0)
    val title = summary?.optString("itemName", "")?.takeIf { it.isNotBlank() }
      ?: attributeValues(item, "item_name").firstOrNull()
      ?: item.optString("title", "Amazon product")
    if (excludedResearchTitle(title)) continue
    val brand = summary?.optString("brand", "")?.takeIf { knownValue(it).isNotBlank() }
      ?: attributeValues(item, "brand").firstOrNull() ?: item.optString("brand", "")
    val models = (listOf(summary?.optString("modelNumber", "").orEmpty(),
        summary?.optString("partNumber", "").orEmpty()) +
        attributeValues(item, "model_number", "part_number", "manufacturer_part_number",
          "item_model_number"))
      .filter { modelValue(it).isNotBlank() }.distinctBy { modelValue(it) }
    val model = models.firstOrNull().orEmpty()
    val size = attributeValues(item, "size").firstOrNull().orEmpty()
    val numberOfItems = attributeValues(item, "number_of_items")
    val packageQuantity = attributeValues(item, "item_package_quantity")
    val quantityEvidence = resolveAmazonQuantityEvidence(title,
      (numberOfItems + packageQuantity).mapNotNull { positiveInteger(it) }, size)
    val countAttributes = "number_of_items=${numberOfItems.joinToString("/").ifBlank { "?" }}; " +
      "item_package_quantity=${packageQuantity.joinToString("/").ifBlank { "?" }}"
    val quantity = quantityEvidence.count
    val pieces = attributeValues(item, "number_of_pieces", "piece_count")
      .mapNotNull { positiveInteger(it) }.firstOrNull()
      ?: pieceCountFromTitle(title)
    var imageUrl = ""
    val imageGroups = item.optJSONArray("images") ?: JSONArray()
    if (imageGroups.length() > 0) {
      val imageList = imageGroups.optJSONObject(0)?.optJSONArray("images") ?: JSONArray()
      for (j in 0 until imageList.length()) {
        val image = imageList.optJSONObject(j) ?: continue
        val link = image.optString("link", "")
        if (link.isNotBlank()) {
          imageUrl = link
          if (image.optString("variant", "").equals("MAIN", true)) break
        }
      }
    }
    val rankSummary = item.optJSONArray("summaries")?.let { summaries ->
      (0 until summaries.length()).mapNotNull { summaries.optJSONObject(it) }
        .firstOrNull { it.optString("marketplaceId") == "ATVPDKIKX0DER" }
    }
    val primaryGroup = rankSummary?.optString("websiteDisplayGroup", "").orEmpty()
    val mainRanks = readAmazonCategoryRanks(item, "displayGroupRanks", "websiteDisplayGroup")
      .sortedBy { if (primaryGroup.isNotBlank() && it.categoryId == primaryGroup) 0 else 1 }
    val subRanks = readAmazonCategoryRanks(item, "classificationRanks", "classificationId")
    products.add(
      AmazonProduct(title, asin, brand, "https://www.amazon.com/dp/$asin",
        imageUrl, jsonIdentifiers(item), model, mainRanks, subRanks, models,
        quantity, pieces, attributeValues(item, "color").firstOrNull().orEmpty(),
        size, amazonParent(item), quantityEvidence,
        attributeValues(item, "material").joinToString(" "), countAttributes)
    )
  }
  return products.distinctBy { it.asin }
}

// Identity-first matching; confidence remains an estimate, not proof.
private val titleNoise = setOf(
  "new", "brand", "sealed", "factory", "authentic", "genuine", "original",
  "retail", "shipping", "free", "sale", "the", "a", "an", "and", "of",
  "for", "with", "in", "on", "by", "from", "to", "item", "product",
  "fast", "nib", "bnib", "unused", "condition"
)

private val titleWordSeparator = Regex("[^a-z0-9]+")
private fun titleWords(value: String): Set<String> =
  value.lowercase(Locale.US).split(titleWordSeparator)
    .filter { it.isNotBlank() }.toSet()

private fun meaningfulTitle(value: String): Set<String> =
  titleWords(value).filter { it.length >= 2 && it !in titleNoise }.toSet()

private fun knownValue(value: String): String {
  val n = normalized(value)
  return if (n in setOf("", "na", "none", "unknown", "notapplicable",
      "doesnotapply", "notspecified", "notavailable", "null", "unbranded", "generic")) "" else n
}

private fun containsPhrase(title: String, phrase: String): Boolean {
  val words = titleWords(phrase)
  return words.isNotEmpty() && titleWords(title).containsAll(words)
}

private fun modelValue(value: String): String {
  val n = knownValue(value)
  return n.takeIf { it.length >= 3 && it.any { c -> c.isDigit() } &&
    it.any { c -> c != '0' } } ?: ""
}

private val refrigeratorFilterModel = Regex(
  """\b(?:WFCB|WF2CB|WF3CB|ULTRAWF)\b""",
  RegexOption.IGNORE_CASE)
private val refrigeratorFilterContext = Regex(
  """\b(?:refrigerator|fridge|water)\s+(?:and\s+ice\s+|ice\s+)?filters?\b|\b(?:puresource|pureadvantage)\b""",
  RegexOption.IGNORE_CASE)
private fun offeredRefrigeratorModels(title: String): Set<String> {
  if (!refrigeratorFilterContext.containsMatchIn(title)) return emptySet()
  // A code in "fits..." or "replacement for..." names a host/reference,
  // not independently the item being sold.
  val offered = offeredIdentity(title).offered
  return refrigeratorFilterModel.findAll(offered).map { normalized(it.value) }.toSet()
}
private fun refrigeratorModelConflict(a: String, b: String): Boolean {
  val left = offeredRefrigeratorModels(a)
  val right = offeredRefrigeratorModels(b)
  return left.isNotEmpty() && right.isNotEmpty() && left != right
}

private fun primaryModelConflict(ebay: EbayListing, product: AmazonProduct): Boolean {
  val a = ebay.identityFacts.normalizedModel
  val b = product.identityFacts.normalizedModel
  return a.isNotBlank() && b.isNotBlank() && a != b
}

// Catalog-backed unit identity, not a generic rule that different model numbers
// can be ignored. The 2016 Pilot catalog (p.22) identifies the same black G2
// bold pen in 4- and 12-unit packages. These verified references are deliberately
// narrow; extend only with documented maker evidence for the same physical unit.
// https://www.deryadagitim.com/wp-content/uploads/Pilot-katalog.pdf#page=22
// UPCs corroborated by the manufacturer-number listings for these exact packs.
internal data class CatalogPackReference(val unitKey: String, val units: Int,
  val models: Set<String>, val gtin: String)
private val verifiedCatalogPacks = listOf(
  CatalogPackReference("pilot-g2-black-bold-1mm", 4,
    setOf("31254", "g21c4blk", "pil31254"), "00072838312549"),
  CatalogPackReference("pilot-g2-black-bold-1mm", 12,
    setOf("31256", "g21blk", "pil31256"), "00072838312563"),
  // Official PRO-SPIN PS-40 product page, 3ct/12ct variants and GTINs:
  // https://prospinsports.com/products/ps-40-pickleball-balls?variant=49898596466926
  // B0HBZL4T7Y catalog model PBB-003 lacks the manufacturer yellow suffix.
  // Accept that alias only with explicit yellow PS-40 unit identity.
  CatalogPackReference("prospin-ps40-outdoor-yellow", 3,
    setOf("pbb003y", "pbb003"), "00850040710984"),
  CatalogPackReference("prospin-ps40-outdoor-yellow", 12,
    setOf("pbb012y"), "00850040710939")
)
private val pilotBoldPoint = Regex("""(?<![0-9.])1(?:\.0+)?\s*mm\b""", RegexOption.IGNORE_CASE)
private val pilotOtherPoint = Regex("""\b(?:extra[- ]?fine|fine|medium|ultra[- ]?fine|refills?|erasable|mini|limited[- ]edition|fashion|metallic|assorted|multicolou?r)\b""", RegexOption.IGNORE_CASE)
private val catalogNumericCode = Regex("""\b[0-9]{5}\b""")

private fun verifiedPilotPack(title: String, brand: String, models: List<String>,
  identifiers: List<String>): CatalogPackReference? {
  // Require affirmative, independent variant evidence in both titles; a
  // bare SKU, a matching brand, or a generic product name is insufficient.
  val words = titleWords(title)
  if (knownValue(brand) !in setOf("", "pilot") || !titleNamesBrand(title, "Pilot") ||
      !Regex("""\bg[- ]?2\b""", RegexOption.IGNORE_CASE).containsMatchIn(title) ||
      "gel" !in words || words.none { it == "pen" || it == "pens" } ||
      "black" !in words || "bold" !in words || !pilotBoldPoint.containsMatchIn(title) ||
      pilotOtherPoint.containsMatchIn(title)) return null
  if (words.any { it in setOf("blue", "red", "green", "purple", "pink", "orange", "white", "yellow", "brown", "gray", "grey", "silver", "gold") }) return null
  // A second explicit tip size, a foreign model reference or an unexpected
  // barcode is a reason to stop, not a reason to fall back to title guessing.
  if (measurementTokens(title).any { it.endsWith("mm") && it != "1.0mm" }) return null
  val structured = models.map { modelValue(it) }.filter { it.isNotBlank() }.toSet()
  val titleCodes = catalogNumericCode.findAll(title).map { it.value }.toSet()
  val pilotPacks = verifiedCatalogPacks.filter { it.unitKey == "pilot-g2-black-bold-1mm" }
  val titleModels = words.intersect(pilotPacks.flatMap { it.models }.toSet())
  val refs = structured + titleCodes + titleModels + modelCodes(stripQuantity(title))
  val familyOnly = setOf("pilotg2", "pilotg21", "g21", "g2pilot")
  return pilotPacks.singleOrNull { ref ->
    (refs.any { it in ref.models } || ref.gtin in identifiers) &&
      refs.all { it in ref.models || it in familyOnly } &&
      identifiers.all { it == ref.gtin }
  }
}

// Unlike a broad title similarity rule, these manufacturer references identify
// explicitly documented yellow outdoor PS-40 package variants. Do not assume
// a 12-pack listing contains 12 units solely from its part number.
private val proSpinPs40 = Regex("""\bps[- ]?40\b""", RegexOption.IGNORE_CASE)
private val proSpinPackCode = Regex("""\bpbb[- ]?[0-9]{3}(?:[- ]?[a-z](?![a-z]))?\b""", RegexOption.IGNORE_CASE)
private fun verifiedProSpinPack(title: String, brand: String, models: List<String>,
  identifiers: List<String>): CatalogPackReference? {
  val words = titleWords(title)
  if (knownValue(brand) !in setOf("", "prospin") || !titleNamesBrand(title, "PRO-SPIN") ||
      !proSpinPs40.containsMatchIn(title) || "outdoor" !in words ||
      ("pickleballs" !in words && !("pickleball" in words && words.any { it == "ball" || it == "balls" })) ||
      "yellow" !in words) return null
  if (words.any { it in setOf("indoor", "assorted", "mixed", "red", "blue", "green", "orange", "pink", "white", "black", "purple", "replacement", "replica") }) return null
  val familyPacks = verifiedCatalogPacks.filter { it.unitKey == "prospin-ps40-outdoor-yellow" }
  val structured = models.map { modelValue(it) }.filter { it.isNotBlank() }.toSet()
  val titleRefs = proSpinPackCode.findAll(title).map { modelValue(it.value) }.toSet()
  // Remove only the independently recognized pack-code text before inspecting
  // for competing model tokens. Unknown model codes are not silently removed.
  val refs = structured + titleRefs + modelCodes(stripQuantity(proSpinPackCode.replace(title, " ")))
  val familyOnly = setOf("ps40", "prospinps40")
  return familyPacks.singleOrNull { ref ->
    (refs.any { it in ref.models } || ref.gtin in identifiers) &&
      refs.all { it in ref.models || it in familyOnly } && identifiers.all { it == ref.gtin }
  }
}
private fun verifiedCatalogPack(title: String, brand: String, models: List<String>,
  identifiers: List<String>): CatalogPackReference? =
  verifiedPilotPack(title, brand, models, identifiers) ?: verifiedProSpinPack(title, brand, models, identifiers)

// Only for quantity comparisons. A matching unit is not evidence that the
// source lot already contains factory retail packs of the Amazon SKU.
private fun verifiedPackUnitIdentity(listing: EbayListing, product: AmazonProduct): Boolean {
  val units = listing.quantityEvidence.count ?: return false
  val pack = product.quantityEvidence.count ?: return false
  if (units <= pack || pack <= 0 || listing.quantityEvidence.conflict ||
      product.quantityEvidence.conflict || !listing.quantityEvidence.textConfirmed ||
      product.explicitPhysicalPackCount() != pack) return false
  val a = listing.catalogPackReference ?: return false
  val b = product.catalogPackReference ?: return false
  return a.unitKey == b.unitKey && a.units != b.units && units % a.units == 0 && pack == b.units
}

private fun otherModelReferences(primary: String, models: List<String>): List<String> =
  models.filter { modelValue(it).isNotBlank() && modelValue(it) != modelValue(primary) }
    .distinctBy { modelValue(it) }

private val modelYearPattern = Regex("(19|20)[0-9]{2}")
private val modelMeasurePattern = Regex("[0-9]+(gb|tb|mb|hz|khz|mhz|ghz|mm|cm|ml|oz|w|v|mah|in|p|k)")
private fun modelCodes(title: String): Set<String> =
  titleWords(title).filter { token ->
    token.length >= 4 && token.count { it.isDigit() } >= 2 &&
      !token.matches(modelYearPattern) &&
      !token.matches(modelMeasurePattern)
  }.toSet()

// Intra-package pieces are not sellable retail units. Until both levels of
// packaging are supported, keep these families out of quantity conversion.
private val labelProduct = Regex("""\blabels?\b""", RegexOption.IGNORE_CASE)
private val labelMachine = Regex("""\blabel\s+(?:makers?|printers?)\b""", RegexOption.IGNORE_CASE)
private val pieceSet = Regex("""\b(?:[0-9][0-9,]*\s*[- ]?\s*(?:pieces?|pcs|pc)\b|jigsaw\s+puzzles?|puzzles?|(?:measuring\s+(?:cups?|spoons?)|kitchen\s+utensils?)\s+sets?|sets?\s+of\s+(?:[0-9]+\s+)?(?:measuring\s+(?:cups?|spoons?)|kitchen\s+utensils?))\b""", RegexOption.IGNORE_CASE)
private val labelContents = Regex("""(?<![\d.,])([0-9][0-9,]*)\s*[- ]?\s*(?:labels?|counts?|ct|packs?)\b""", RegexOption.IGNORE_CASE)
private val pieceContents = Regex("""(?<![\d.,])([0-9][0-9,]*)\s*[- ]?\s*(?:pieces?|pcs|pc)\b""", RegexOption.IGNORE_CASE)
private val componentLotMarker = Regex("""\b(?:lots?\b|bulk\b|wholesale\b|(?:packs?|boxes|cases|cartons)\s+of\s+(?:[2-9]|[1-9][0-9]+)\b|(?:[2-9]|[1-9][0-9]+)\s+(?:packs?|boxes|cases|cartons|sets)\b)""", RegexOption.IGNORE_CASE)

private val dimensionedSetWord = Regex("""\b(?:sets?|kits?|bundles?|pairs?)\b""", RegexOption.IGNORE_CASE)
private val setDimensionPair = Regex(
  """(?<![\w.])(\d+(?:\.\d+)?)\s*(?:["″“”]|inches?|in|cm|mm)?\s*[x×]\s*(\d+(?:\.\d+)?)(?:\s*(?:["″“”]|inches?|in|cm|mm))?""",
  RegexOption.IGNORE_CASE)
private val setDimensionContext = Regex("""["″“”]|\b(?:inches?|cm|mm|rugs?|bath\s*mats?)\b""", RegexOption.IGNORE_CASE)
private fun dimensionedComponentSet(title: String): Boolean =
  dimensionedSetWord.containsMatchIn(title) && setDimensionContext.containsMatchIn(title) &&
    setDimensionPair.findAll(title).take(2).count() >= 2

private fun dimensionedSetSizes(title: String): List<Pair<Double, Double>> =
  setDimensionPair.findAll(title).mapNotNull { match ->
    val a = match.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null
    val b = match.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
    minOf(a, b) to maxOf(a, b)
  }.sortedWith(compareBy<Pair<Double, Double>> { it.first }.thenBy { it.second }).toList()

// Named printer-ink colours identify distinct components of a retail set,
// not interchangeable cartridges. CMY/CMYK abbreviations describe the same
// compositions. Do not classify ordinary single-colour twin packs as kits.
private val cartridgeKindWord = Regex("""\b(?:ink|toner|cartridges?)\b""", RegexOption.IGNORE_CASE)
private val cartridgeColourWord = Regex("""\b(?:cyan|magenta|yellow|black|cmyk|cymk|kcmy|cmy)\b""", RegexOption.IGNORE_CASE)
private val unknownCartridgeCombo = Regex(
  """\b(?:multi[ -]?colou?r|colou?r|tri[ -]?colou?r)\b.{0,25}\b(?:combo|kit|bundle|set)\b|\b(?:combo|kit|bundle|set)\b.{0,25}\b(?:multi[ -]?colou?r|colou?r|tri[ -]?colou?r)\b""",
  RegexOption.IGNORE_CASE)
private val cartridgeOuterLot = Regex(
  """\b(?:lots?|bulk|wholesale|cartons?|cases?)\b|\b(?:[2-9]|[1-9][0-9]+|two|three|four|five|six|seven|eight|nine|ten)\s*(?:[x×](?=\s|[0-9])\s*|[- ]\s*(?:packs|boxes|sets|kits|bundles)\b)|\b(?:packs|boxes|sets|kits|bundles)\s+of\s+(?:[2-9]|[1-9][0-9]+)\b""",
  RegexOption.IGNORE_CASE)
private fun cartridgeComponentColors(title: String): Set<String> =
  cartridgeColourWord.findAll(title).flatMap { match ->
    when (val colour = match.value.lowercase(Locale.US)) {
      "cmy" -> sequenceOf("cyan", "magenta", "yellow")
      "cmyk", "cymk", "kcmy" -> sequenceOf("cyan", "magenta", "yellow", "black")
      else -> sequenceOf(colour)
    }
  }.toSet()
private fun compositeCartridge(title: String): Boolean =
  cartridgeKindWord.containsMatchIn(title) &&
    (cartridgeComponentColors(title).size >= 2 || unknownCartridgeCombo.containsMatchIn(title))
private fun componentKind(title: String): String? = when {
  compositeCartridge(title) -> "composite cartridge set"
  dimensionedComponentSet(title) -> "dimensioned set"
  labelProduct.containsMatchIn(title) && !labelMachine.containsMatchIn(title) -> "labels"
  countedSetKind(title) != null -> null // separate content and outer-package evidence below
  pieceSet.containsMatchIn(title) ||
    (Regex("""\bsets?\b""", RegexOption.IGNORE_CASE).containsMatchIn(title) &&
      Regex("""\b(?:measuring\s+(?:cups?|spoons?)|kitchen\s+utensils?)\b""", RegexOption.IGNORE_CASE).containsMatchIn(title)) -> "pieces"
  else -> null
}
private fun componentPackageRisk(title: String): Boolean = componentKind(title) != null

// Content counts and sellable retail packages are different levels. Scope
// this to recognizable products ordinarily sold in a counted container.
// Ordinary boxes of individually boxed filters, pens, bottles, etc. keep
// the existing physical-unit conversion path.
private val retailContentsKinds = listOf(
  "adhesive strips" to Regex("""\bcommand\b.*\b(?:replacement|adhesive|mounting|hanging)\s+strips?\b|\b(?:adhesive|mounting|hanging)\s+strips?\b""", RegexOption.IGNORE_CASE),
  "wipes" to Regex("""\b(?:disinfecting|disinfectant|cleaning|baby|facial|makeup\s+remover|flushable|sanitizing)\s+wipes?\b|\b(?:face|facial|makeup|skin|daily\s+facials)\b.{0,90}\b(?:cleansing|makeup\s+remover)\s+(?:cloths?|wipes?)\b|\b(?:cleansing|makeup\s+remover)\s+cloths?\b.{0,90}\b(?:face|facial|makeup|skin|daily\s+facials)\b""", RegexOption.IGNORE_CASE),
  "paper coffee filters" to Regex("""(?=.*\b(?:paper|unbleached|disposable)\b).*\bcoffee\s+(?:paper\s+)?filters?\b""", RegexOption.IGNORE_CASE),
  "coffee pods" to Regex("""\b(?:coffee\s+(?:pods?|capsules?)|k[- ]?cups?)\b""", RegexOption.IGNORE_CASE),
  "tea bags" to Regex("""\btea\s+bags?\b""", RegexOption.IGNORE_CASE),
  "supplement doses" to Regex("""\b(?:vitamins?|supplements?|fish\s+oil|probiotics?|melatonin|magnesium)\b.*\b(?:capsules?|tablets?|caplets?|softgels?|gummies)\b""", RegexOption.IGNORE_CASE)
)
// Only a positively identified disposable-wipe product can interpret
// "60 Each" as contents. Never apply this to ordinary 60-unit lots.
private val wipeEachContents = Regex("""(?<![\w./-])([1-9][0-9]{0,2})\s+each\b""", RegexOption.IGNORE_CASE)
private val wipeTitlePackCount = Regex("""\b([1-9][0-9]{0,2})\s*[-‐‑– ]?\s*packs?\b(?!\s+of\b)""", RegexOption.IGNORE_CASE)
private val wipeReusableCloth = Regex("""\b(?:reusable|microfib(?:er|re)|washable\s+cloths?)\b""", RegexOption.IGNORE_CASE)
private val retailContentCount = Regex(
  """(?<![\w./-])([1-9][0-9]{0,2})\s*[-‐‑– ]?\s*(?:counts?|ct|strips?|wipes?|(?:paper\s+|coffee\s+)?filters?|pods?|capsules?|k[- ]?cups?|tea\s+bags?|tablets?|caplets?|softgels?|gummies)\b""",
  RegexOption.IGNORE_CASE)
private val retailOuterPackage = Regex(
  """\b([1-9][0-9]{0,2})\s+(?:(?:sealed|unopened|retail|identical|new)\s+)*(?:packs|packages|boxes|bottles|tubs|canisters)\b""",
  RegexOption.IGNORE_CASE)
private val retailSingleOuter = Regex(
  """\b(?:1|one|single)\s*[-‐‑– ]?\s*(?:pack|package|box|bottle|tub|canister)\b""",
  RegexOption.IGNORE_CASE)
private val retailOuterNested = Regex(
  """\b[1-9][0-9]{0,2}\s*[-‐‑– ]?\s*(?:counts?|ct|strips?|wipes?|filters?|pods?|capsules?|tablets?|caplets?|softgels?|gummies)\s*\(\s*pack\s+of\s+([1-9][0-9]{0,2})\s*\)""",
  RegexOption.IGNORE_CASE)
private val retailOuterClue = Regex(
  """\b(?:lot|bulk|wholesale|case|carton|multipack|bundle)\b|\b(?:pack|box|case|lot|bundle)\s+of\s+[0-9]+\b|\b[0-9]+\s*[-‐‑– ]?\s*(?:packs?|pks?)\b|\b[0-9]+\s*[x×]\s*[0-9]+\b""",
  RegexOption.IGNORE_CASE)
private data class RetailContentsEvidence(val kind: String, val inside: Int?, val packages: Int?, val conflict: Boolean)

// Only pure title/size parsing is cached. Do not cache price, approval,
// condition, shipping, seller descriptions, or listing availability here.
// A miss (null) is an actual cached result, not a reason to repeat regex work.
private class BoundedTextEvidence<K, V>(private val capacity: Int = 4096) {
  private val values = LinkedHashMap<K, V>(16, 0.75f, true)
  fun get(key: K, compute: () -> V): V {
    synchronized(values) {
      if (values.containsKey(key)) {
        @Suppress("UNCHECKED_CAST")
        return values[key] as V
      }
    }
    val result = compute()
    synchronized(values) {
      values[key] = result
      while (values.size > capacity) values.remove(values.keys.first())
    }
    return result
  }
}
private val supplyKindCache = BoundedTextEvidence<String, String?>()
private val setKindCache = BoundedTextEvidence<String, String?>()
private val supplyContentsCache = BoundedTextEvidence<Pair<String, String>, RetailContentsEvidence?>()
private val countedContentsCache = BoundedTextEvidence<Pair<String, String>, RetailContentsEvidence?>()
private val retailContentsCache = BoundedTextEvidence<Pair<String, String>, RetailContentsEvidence?>()
private val explicitCountsCache = BoundedTextEvidence<Pair<String, Boolean>, Set<Int>>()
// Counted retail sets are sold as a whole, not as interchangeable pieces.
// Scope this to product families where a count normally describes the
// contents of one container or set. Do not change ordinary units such as
// individually boxed cartridges, filters, pens, bottles or balls.
private val countedSetKinds = listOf(
  "educational counters" to Regex("""\b(?:three\s+bear\s+family|counting\s+bears?|bear\s+counters?|math\s+counters?|counting\s+cubes?|math\s+manipulatives?|learning\s+resources\b.*\bcounters?)\b""", RegexOption.IGNORE_CASE),
  "craft beads" to Regex("""\b(?:craft|fuse|pony|perler|melty|ironing|seed)\s+beads?\b""", RegexOption.IGNORE_CASE),
  "sanding sheets or discs" to Regex("""\b(?:sanding\s+(?:sheets?|discs?|disks?)|sandpaper\s+sheets?)\b""", RegexOption.IGNORE_CASE),
  "furniture felt pads" to Regex("""\b(?:furniture\s+felt\s+pads?|self[- ]adhesive\s+felt\s+pads?|felt\s+furniture\s+pads?)\b""", RegexOption.IGNORE_CASE),
  "educational flash cards" to Regex("""\bflash\s*cards?\b""", RegexOption.IGNORE_CASE),
  "fastener assortment" to Regex("""\b(?:screws?|bolts?|nuts?|fasteners?|wall\s+anchors?)\s+(?:assortments?|kits?|sets?)\b|\b(?:assortments?|kits?|sets?)\s+of\s+(?:screws?|bolts?|nuts?|fasteners?|wall\s+anchors?)\b""", RegexOption.IGNORE_CASE)
)
private fun countedSetKind(title: String): String? = setKindCache.get(title) {
  countedSupplyKind(title) ?: countedSetKinds.firstOrNull { it.second.containsMatchIn(title) }?.first
}

private val countedContentCount = Regex(
  """(?<![\w.,/\-])([1-9][0-9]{0,2})\s*[-‐‑– ]?\s*(?:counts?|ct|pieces?|pcs|pc|bears?|counters?|cubes?|beads?|(?:sanding\s+)?(?:sheets?|discs?|disks?)|pads?|cards?|screws?|bolts?|nuts?|fasteners?|anchors?)\b""",
  RegexOption.IGNORE_CASE)
private val countedNestedOuter = Regex(
  """\b[1-9][0-9]{0,2}\s*[-‐‑– ]?\s*(?:counts?|ct|pieces?|pcs|pc|bears?|counters?|cubes?|beads?|sheets?|discs?|disks?|pads?|cards?|screws?|bolts?|nuts?|fasteners?|anchors?)\s*\(\s*(?:pack\s+of\s+([1-9][0-9]{0,2})|([1-9][0-9]{0,2})\s*[- ]?\s*packs?)\s*\)""",
  RegexOption.IGNORE_CASE)
private val countedNamedOuter = Regex(
  """\b([1-9][0-9]{0,2})\s+(?:(?:factory[- ]sealed|sealed|unopened|retail|identical|new|complete)\s+)*(?:boxes|packages|packs|sets|tubs|containers|kits)\b""",
  RegexOption.IGNORE_CASE)
private val countedOuterOfContents = Regex(
  """\b[1-9][0-9]{0,2}\s+(?:(?:factory[- ]sealed|sealed|unopened|retail|identical|new|complete)\s+)*(?:boxes|packages|packs|sets|tubs|containers|kits)\s+of\s+[1-9][0-9]{0,2}\s*[-‐‑– ]?\s*(?:counts?|ct|pieces?|pcs|pc|bears?|counters?|cubes?|beads?|sheets?|discs?|disks?|pads?|cards?|screws?|bolts?|nuts?|fasteners?|anchors?)\b""",
  RegexOption.IGNORE_CASE)
private val countedEachContents = Regex(
  """\b[1-9][0-9]{0,2}\s*[-‐‑– ]?\s*(?:counts?|ct|pieces?|pcs|pc|bears?|counters?|cubes?|beads?|sheets?|discs?|disks?|pads?|cards?|screws?|bolts?|nuts?|fasteners?|anchors?)\s+(?:in\s+)?(?:each|per\s+(?:pack|box|set|tub|container|kit))\b""",
  RegexOption.IGNORE_CASE)
private val countedSingleOuter = Regex(
  """\b(?:1|one|single)\s*[-‐‑– ]?\s*(?:pack|package|box|set|tub|container|kit)\b""",
  RegexOption.IGNORE_CASE)
private val countedKitPhrase = Regex(
  """\b(?:activity|science|craft|educational|game|hardware|tool|jigsaw)\s+(?:kits?|sets?|puzzles?)\b""",
  RegexOption.IGNORE_CASE)
private val countedPieceSize = Regex("""\b[1-9][0-9]{0,2}\s*[- ]?\s*(?:pieces?|pcs|pc)\b""", RegexOption.IGNORE_CASE)
private val countedAmbiguousLot = Regex(
  """\b(?:lots?|bulk|wholesale|case|carton|multipack|bundle)\b|\b(?:packs?|boxes|sets?|kits?|cases?|lots?|bundles?)\s+of\s+[0-9]+\b|\b[0-9]+\s*[-‐‑– ]?\s*(?:packs?|pks?)\b|\b[0-9]+\s*[x×]\s*[0-9]+\b""",
  RegexOption.IGNORE_CASE)
// Office and collectible supplies commonly use "50pk" or "100 pack" to
// describe the CONTENTS of ONE branded retail box. A bare 250-count box
// cannot supply five original 50-count boxes. Keep this parser separate
// from ordinary individually sellable articles (toner, filters, pens).
private val countedSupplyKinds = listOf(
  "laminating pouches" to Regex("""\b(?:laminat(?:ing|ion)\s+(?:pouches?|sheets?|films?)|lamination\s+film)\b""", RegexOption.IGNORE_CASE),
  "card sleeves" to Regex("""\b(?:(?:trading\s+|sports\s+|playing\s+|gaming\s+)?card\s+(?:protective\s+)?sleeves?|penny\s+sleeves?|sleeves?\s+for\s+(?:trading|sports|playing|gaming)\s+cards?)\b""", RegexOption.IGNORE_CASE),
  "comic bags and boards" to Regex("""\bcomic(?:\s+book)?\b.*\bbags?\s*(?:and|&|\+)\s*(?:backing\s+)?boards?\b""", RegexOption.IGNORE_CASE),
  "comic bags" to Regex("""\bcomic(?:\s+book)?\s+(?:protective\s+|resealable\s+)?(?:bags?|sleeves?)\b""", RegexOption.IGNORE_CASE),
  "comic backing boards" to Regex("""\bcomic(?:\s+book)?\s+(?:backing\s+)?boards?\b""", RegexOption.IGNORE_CASE),
  "card top loaders" to Regex("""\b(?:top\s*loaders?|top\s*loading\s+card\s+holders?)\b""", RegexOption.IGNORE_CASE),
  "sheet protectors" to Regex("""\b(?:sheet\s+protectors?|document\s+(?:protectors?|sleeves?))\b""", RegexOption.IGNORE_CASE),
  "staples" to Regex("""\b(?:staples\b(?!\s+(?:guns?|removers?|dispensers?|stores?|brand|office))|(?:stapler|staple\s+gun)\s+refills?)\b""", RegexOption.IGNORE_CASE)
)
private fun countedSupplyKind(title: String): String? =
  supplyKindCache.get(title) { countedSupplyKindUncached(title) }

private fun countedSupplyKindUncached(title: String): String? {
  // Staples is also a retailer/brand; do not label a Staples-branded
  // unrelated product as staple contents.
  val kind = countedSupplyKinds.firstOrNull { it.second.containsMatchIn(title) }?.first
  if (kind == "staples" && Regex("""^\s*staples\b""", RegexOption.IGNORE_CASE).containsMatchIn(title) &&
      Regex("""\bstaples\b""", RegexOption.IGNORE_CASE).findAll(title).count() == 1 &&
      !Regex("""\b(?:chisel\s+point|staple\s+(?:refills?|cartridges?|size|crown)|(?:leg|crown)\s+(?:length|width)|[0-9]+\s*/\s*[0-9]+)\b""", RegexOption.IGNORE_CASE).containsMatchIn(title)) return null
  if (kind == "card top loaders" && !Regex("""\b(?:cards?|comics?|collectibles?|bcw|ultra\s*pro|trading|sports)\b""", RegexOption.IGNORE_CASE).containsMatchIn(title)) return null
  return kind
}
private const val SUPPLY_INNER_NUMBER = """(?:[1-9][0-9]{0,2}(?:,[0-9]{3}){1,2}|[1-9][0-9]{0,4})"""
private const val SUPPLY_CONTENT_WORD = """(?:counts?|ct|pieces?|pcs?|pouches?|sheets?|sleeves?|bags?|boards?|holders?|top\s*loaders?|protectors?|staples?|films?|pk|pack)"""
private val supplyInnerCount = Regex(
  """(?<![\w.,/\-])($SUPPLY_INNER_NUMBER)\s*[-‐‑– ]?\s*$SUPPLY_CONTENT_WORD\b""", RegexOption.IGNORE_CASE)
private val supplyPackOf = Regex("""\b(?:pack|box|package)\s+of\s+($SUPPLY_INNER_NUMBER)\b""", RegexOption.IGNORE_CASE)
private val supplyNestedPack = Regex(
  """(?<![\w.,/\-])($SUPPLY_INNER_NUMBER)\s*[-‐‑– ]?\s*$SUPPLY_CONTENT_WORD\s*\(\s*(?:pack\s+of\s+([1-9][0-9]{0,2})|([1-9][0-9]{0,2})\s*[- ]?\s*packs?)\s*\)""", RegexOption.IGNORE_CASE)
private val supplyOuterOf = Regex(
  """\b([1-9][0-9]{0,2})\s+(?:(?:factory[- ]sealed|sealed|unopened|original|retail|identical|new|complete)\s+)*(?:boxes|packages|packs|cartons|cases)\s+of\s+($SUPPLY_INNER_NUMBER)\b(?:\s*[-‐‑– ]?\s*$SUPPLY_CONTENT_WORD\b)?""", RegexOption.IGNORE_CASE)
private val supplySealedSizePacks = Regex(
  """\b([1-9][0-9]{0,2})\s+(?:(?:individually|factory[- ]sealed|sealed|unopened|original|retail|identical|new|complete)\s+)+($SUPPLY_INNER_NUMBER)\s*[-‐‑– ]?\s*(?:(?:count|ct|piece|pc)\s+(?:packs?|boxes|packages)|pks?|packs?)\b""", RegexOption.IGNORE_CASE)
private val supplyNamedOuter = Regex(
  """\b([1-9][0-9]{0,2})\s+(?:(?:factory[- ]sealed|sealed|unopened|original|retail|identical|new|complete)\s+)*(?:boxes|packages|packs|cartons|cases)\b""", RegexOption.IGNORE_CASE)
private val supplyPerContents = Regex(
  """(?<![\w.,/\-])($SUPPLY_INNER_NUMBER)\s*[-‐‑– ]?\s*$SUPPLY_CONTENT_WORD\s+(?:in\s+)?(?:each|per\s+(?:pack|box|package|carton|case))\b""", RegexOption.IGNORE_CASE)
private val supplySingleBox = Regex("""\b(?:1|one|single)\s+(?:(?:sealed|factory[- ]sealed|original|retail|new)\s+)*(?:box|package)\b""", RegexOption.IGNORE_CASE)
private val supplyLotClue = Regex(
  """\b(?:lots?|bulk|wholesale|cartons?|cases?|multipack|bundle)\b|\b[0-9]+\s*[x×]\s*[0-9]+\b""", RegexOption.IGNORE_CASE)
private val supplyLoosePack = Regex(
  """\b(?:loose|unboxed|unpackaged|unwrapped)\s+(?:(?:laminating|card|comic|thermal)\s+)*(?:pouches?|sleeves?|bags?|boards?|sheets?|staples?|top\s*loaders?|protectors?)\b|\b(?:pouches?|sleeves?|bags?|boards?|sheets?|staples?|top\s*loaders?|protectors?)\s+(?:are\s+|sold\s+)?(?:loose|unboxed|unpackaged|unwrapped)\b""", RegexOption.IGNORE_CASE)
private val supplySealedBoxes = Regex(
  """\b(?:[1-9][0-9]{0,2}\s+(?:(?:individually|original|retail|new)\s+)*(?:factory[- ]sealed|sealed|unopened)\s+(?:(?:original|retail)\s+)*(?:boxes|packages|packs|[0-9][0-9,]*\s*[- ]?(?:counts?|ct|pk|packs?)\b)|(?:each|all\s+(?:[1-9][0-9]{0,2}\s+)?|individually|separately)\s*(?:(?:retail\s+)?(?:pack|box|package)s?\s+)?(?:is\s+|are\s+)?(?:factory[- ]sealed|sealed\s+in\s+(?:its\s+own\s+|their\s+)?original\s+(?:retail\s+)?packaging))\b""", RegexOption.IGNORE_CASE)
private fun supplyContentNumber(value: String): Int? = positiveInteger(value)?.takeIf { it <= 99999 }

private data class SupplyCountText(val inside: Set<Int>, val outer: Set<Int>, val independent: Boolean, val ambiguous: Boolean)
private fun supplyCountText(text: String): SupplyCountText {
  val inside = mutableSetOf<Int>()
  val outer = mutableSetOf<Int>()
  var independent = false
  var remaining = text
  fun capture(pattern: Regex, contentFirst: Boolean) {
    for (m in pattern.findAll(remaining)) {
      val content = if (contentFirst) m.groupValues[1] else m.groupValues[2]
      val packageCount = if (contentFirst) m.groupValues[2].ifBlank { m.groupValues[3] } else m.groupValues[1]
      supplyContentNumber(content)?.let { inside.add(it) }
      countToken(packageCount)?.let { outer.add(it) }
      independent = true
    }
    remaining = pattern.replace(remaining, " ")
  }
  // Consume whole two-level phrases before interpreting isolated "50pk"
  // and "pack of 50" as the contents of a single retail package.
  capture(supplyNestedPack, true)
  capture(supplyOuterOf, false)
  capture(supplySealedSizePacks, false)
  val named = supplyNamedOuter.findAll(remaining).mapNotNull { countToken(it.groupValues[1]) }.toSet()
  outer.addAll(named)
  if (named.isNotEmpty() && supplyPerContents.containsMatchIn(remaining)) independent = true
  remaining = supplyNamedOuter.replace(remaining, " ")
  if (supplySingleBox.containsMatchIn(remaining)) {
    outer.add(1)
    remaining = supplySingleBox.replace(remaining, " ")
  }
  inside.addAll(supplyInnerCount.findAll(remaining).mapNotNull { supplyContentNumber(it.groupValues[1]) })
  inside.addAll(supplyPackOf.findAll(remaining).mapNotNull { supplyContentNumber(it.groupValues[1]) })
  val lotClue = supplyLotClue.containsMatchIn(variantDimensions.replace(normalizedMeasurementText(remaining), " "))
  // A lot described only as 250 individual pouches has no retail-box count.
  val ambiguous = lotClue && outer.none { it > 1 }
  return SupplyCountText(inside, outer, independent, ambiguous)
}
private fun supplyContentsEvidence(title: String, size: String): RetailContentsEvidence? =
  supplyContentsCache.get(title to size) { supplyContentsEvidenceUncached(title, size) }

private fun supplyContentsEvidenceUncached(title: String, size: String): RetailContentsEvidence? {
  val kind = countedSupplyKind(title) ?: return null
  val t = supplyCountText(title)
  val z = supplyCountText(size)
  val sizeIsOuterOne = size.trim().matches(Regex("""1\s*(?:count|ct|pack|pk)""", RegexOption.IGNORE_CASE)) && t.inside.isNotEmpty()
  val insideCounts = t.inside + (if (sizeIsOuterOne) emptySet<Int>() else z.inside)
  val inside = insideCounts.singleOrNull()
  val outer = t.outer + z.outer + (if (sizeIsOuterOne && size.contains(Regex("""(?:pack|pk)""", RegexOption.IGNORE_CASE))) setOf(1) else emptySet<Int>())
  val packages = outer.singleOrNull() ?: 1
  val permitted = listOfNotNull(1, inside, packages).toSet()
  val unexplained = (explicitCounts(title, includeLeading = false) + explicitCounts(size, includeLeading = false))
    .any { it !in permitted }
  val bad = kind == "comic bags and boards" || insideCounts.size > 1 || outer.size > 1 || unexplained || t.ambiguous || z.ambiguous ||
    (packages > 1 && (inside == null || !(t.independent || z.independent) || mixedLot.containsMatchIn(title))) ||
    (inside == null && outer.isNotEmpty())
  return RetailContentsEvidence(kind, inside, packages.takeUnless { bad || inside == null }, bad)
}

// Mil is a thousandth of an inch, not milliliters or millimeters.
// Restrict thickness conversion to known packaging/sheet supply products.
private val supplyThickness = Regex(
  """(?<![\w./-])([0-9]+(?:\.[0-9]+)?)\s*[-‐‑– ]?\s*(mils?|microns?|micrometers?|[µμ]m)\b""", RegexOption.IGNORE_CASE)
private val supplyThicknessMm = Regex(
  """\b(?:thickness\s*[:=]?\s*([0-9]+(?:\.[0-9]+)?)\s*mm\b|([0-9]+(?:\.[0-9]+)?)\s*mm\s*(?:thick|thickness)\b)""", RegexOption.IGNORE_CASE)
private fun supplyThicknessMils(text: String): Set<Double> =
  (supplyThickness.findAll(text).mapNotNull {
    val n = it.groupValues[1].toDoubleOrNull()?.takeIf { v -> v.isFinite() && v > 0.0 }
      ?: return@mapNotNull null
    if (it.groupValues[2].lowercase(Locale.US).startsWith("mil")) n else n / 25.4
  } + supplyThicknessMm.findAll(text).mapNotNull {
    it.groupValues[1].ifBlank { it.groupValues[2] }.toDoubleOrNull()?.takeIf { v -> v.isFinite() && v > 0.0 }
      ?.div(0.0254)
  }).toSet()
private val supplyNamedSize = Regex("""\b(?:letter(?:\s+size)?|legal(?:\s+size)?|a[3456]|japanese\s+size|standard\s+size|mini\s+size)\b""", RegexOption.IGNORE_CASE)
private fun supplyNamedSizes(text: String): Set<String> = supplyNamedSize.findAll(text)
  .map { it.value.lowercase(Locale.US).removeSuffix(" size") }.toSet()
private fun supplyDimensions(text: String): List<List<Double>> =
  variantDimensions.findAll(normalizedMeasurementText(text)).mapNotNull {
    val secondUnit = it.groupValues[4]
    val first = variantMeasure(it.groupValues[1], it.groupValues[2].ifBlank { secondUnit }) ?: return@mapNotNull null
    val second = variantMeasure(it.groupValues[3], secondUnit) ?: return@mapNotNull null
    if (first.kind != "length" || second.kind != "length") null else listOf(first.value, second.value).sorted()
  }.distinct().toList()
private val supplyMaterialWords = Regex("""\b(?:polypropylene|polyethylene|polyester|pvc|vinyl|paperboard|cardboard|steel|stainless\s+steel|copper)\b""", RegexOption.IGNORE_CASE)
private fun supplyMaterials(text: String): Set<String> = supplyMaterialWords.findAll(text)
  .map { it.value.lowercase(Locale.US).replace(Regex("""\s+"""), " ") }.toSet()
private fun supplySpecificationConflict(ebay: EbayListing, product: AmazonProduct): String? {
  val kind = countedSupplyKind(ebay.title) ?: countedSupplyKind(product.title) ?: return null
  if (countedSupplyKind(ebay.title) != countedSupplyKind(product.title)) return "packaged supply type conflict"
  val left = ebay.title + " " + ebay.size
  val right = product.title + " " + product.size
  val thicknessA = supplyThicknessMils(left) + ebay.sellerDetail.supplyThicknessMils
  val thicknessB = supplyThicknessMils(right)
  fun consistent(values: Set<Double>): Boolean = values.all { x -> values.all { y -> equivalentVariantMeasure(x, y) } }
  if (!consistent(thicknessA) || !consistent(thicknessB) ||
      (thicknessA.isNotEmpty() && thicknessB.isNotEmpty() && !matchingCapacitySets(thicknessA, thicknessB)))
    return "supply thickness conflict"
  if (ebay.detailed && (kind == "laminating pouches" || thicknessA.isNotEmpty() || thicknessB.isNotEmpty()) &&
      (thicknessA.isEmpty() || thicknessB.isEmpty())) return "supply thickness unverified"
  val sizesA = supplyNamedSizes(left)
  val sizesB = supplyNamedSizes(right)
  if (sizesA.isNotEmpty() && sizesB.isNotEmpty() && sizesA != sizesB) return "supply size class conflict"
  val dimensionsA = supplyDimensions(left)
  val dimensionsB = supplyDimensions(right)
  if (dimensionsA.isNotEmpty() && dimensionsB.isNotEmpty() &&
      (dimensionsA.any { x -> dimensionsB.none { y -> x.zip(y).all { (a, b) -> equivalentVariantMeasure(a, b) } } } ||
       dimensionsB.any { y -> dimensionsA.none { x -> x.zip(y).all { (a, b) -> equivalentVariantMeasure(a, b) } } }))
    return "supply sheet dimensions conflict"
  val exactIdentity = ebay.identityFacts.idKeys.intersect(product.identityFacts.idKeys).isNotEmpty() ||
    (ebay.identityFacts.brandKey.isNotBlank() && ebay.identityFacts.brandKey == product.identityFacts.brandKey &&
      ebay.identityFacts.modelKeys.intersect(product.identityFacts.modelKeys).isNotEmpty())
  if (ebay.detailed && !exactIdentity && (sizesB.isNotEmpty() || dimensionsB.isNotEmpty()) &&
      !(sizesA.intersect(sizesB).isNotEmpty() || (dimensionsA.isNotEmpty() && dimensionsB.isNotEmpty())))
    return "supply size unverified"
  val materialsA = supplyMaterials(left + " " + ebay.material)
  val materialsB = supplyMaterials(right + " " + product.material)
  if (materialsA.isNotEmpty() && materialsB.isNotEmpty() && materialsA != materialsB) return "supply material conflict"
  if (ebay.detailed && !exactIdentity && materialsB.isNotEmpty() && materialsA.isEmpty())
    return "supply material unverified"
  val a = supplyContentsEvidence(ebay.title, ebay.size)
  val b = supplyContentsEvidence(product.title, product.size)
  if (ebay.detailed && a != null && b != null && (a.packages ?: 0) > (b.packages ?: 0) &&
      (ebay.sellerDetail.supplySealContradiction ||
        !(supplySealedPackagingClaim(ebay.title) || ebay.sellerDetail.supplySealClaim)))
    return "individually sealed retail supply packs unverified"
  return null
}
private fun supplySealedPackagingClaim(text: String): Boolean =
  (supplySealedBoxes.containsMatchIn(text) || sellerBoxClaim.containsMatchIn(text)) &&
    !sellerBoxDisqualifier.containsMatchIn(text) && !supplyLoosePack.containsMatchIn(text) &&
    !explicitMixedDescription.containsMatchIn(text)

// Pencil lead is sold in tubes, not as loose individual pieces. Recover
// explicitly corroborated two-level catalog quantities for this family only.
// This does NOT authorize splitting a factory multipack into other ASINs.
private const val LEAD_REFILL_KIND = "pencil lead refill tubes"
private val pencilLeadTitle = Regex(
  """\b(?:pencil\s+leads?|lead\s+refills?)\b|\bpentel\b.*\b(?:hi[- ]polymer|ain)\b.*\brefills?\b""", RegexOption.IGNORE_CASE)
private val pencilLeadNested = Regex(
  """\b([1-9][0-9]{0,2})\s*(?:count|ct|pieces?)\s*\(\s*pack\s+of\s+([1-9][0-9]{0,2})(?:\s+tubes?)?\s*\)""", RegexOption.IGNORE_CASE)
private val pencilLeadEach = Regex(
  """(?<![\w.,/\-])([1-9][0-9]{0,2})\s*(?:pieces?\s+|leads?\s+)?(?:per\s+tube|each\s+tube)\b""", RegexOption.IGNORE_CASE)
private val pencilLeadOuter = Regex(
  """\bpack\s+of\s+([1-9][0-9]{0,2})(?:\s+tubes?)?\b|\b([1-9][0-9]{0,2})\s*[- ]?\s*(?:packs?|tubes?)\b""", RegexOption.IGNORE_CASE)
private val pencilLeadTotal = Regex(
  """(?<![\w.,/\-])([1-9][0-9]{0,2})\s*(?:pieces?|pcs|pc|leads?|counts?|ct)\b""", RegexOption.IGNORE_CASE)
private val pencilLeadLoose = Regex(
  """\b(?:loose|unboxed|unpackaged|opened|repacked|repackaged|refilled|lots?|bulk|wholesale|assorted|mixed|variety)\b""", RegexOption.IGNORE_CASE)
private fun pencilLeadEvidence(title: String, size: String): RetailContentsEvidence? {
  if (!pencilLeadTitle.containsMatchIn(title)) return null
  val nestedTitle = pencilLeadNested.findAll(title).toList()
  val nestedSize = pencilLeadNested.findAll(size).toList()
  val perTitle = pencilLeadEach.findAll(title).toList()
  if (nestedTitle.isEmpty() && nestedSize.isEmpty() && perTitle.isEmpty()) return null
  fun bad() = RetailContentsEvidence(LEAD_REFILL_KIND, null, null, true)
  if (nestedSize.isNotEmpty() && !pencilLeadNested.matches(size.trim())) return bad()
  if (pencilLeadLoose.containsMatchIn(title) || pencilLeadLoose.containsMatchIn(size) ||
      mixedLot.containsMatchIn(title) || choiceListing(title) || ambiguousQuantityText(title)) return bad()
  val allNested = nestedTitle + nestedSize
  val per = (allNested.mapNotNull { countToken(it.groupValues[1]) } +
    perTitle.mapNotNull { countToken(it.groupValues[1]) }).toSet().singleOrNull() ?: return bad()
  val titleOuter = pencilLeadOuter.findAll(pencilLeadNested.replace(title, " "))
    .mapNotNull { countToken(it.groupValues[1].ifBlank { it.groupValues[2] }) }.toSet()
  val pack = (allNested.mapNotNull { countToken(it.groupValues[2]) }.toSet() + titleOuter)
    .singleOrNull()?.takeIf { it in 1..24 } ?: return bad()
  val total = per * pack
  val residual = pencilLeadEach.replace(pencilLeadOuter.replace(pencilLeadNested.replace(title, " "), " "), " ")
  val totals = pencilLeadTotal.findAll(residual).mapNotNull { countToken(it.groupValues[1]) }.toSet()
  // The title itself must corroborate the pack, total pieces, or the explicit
  // per-tube count; a size string alone cannot turn a listing into a multipack.
  if (nestedTitle.isEmpty() && titleOuter.isEmpty() && totals.isEmpty() && perTitle.isEmpty()) return bad()
  if (totals.any { it != total } || total > 999 ||
      (explicitCounts(title, includeLeading = false) + explicitCounts(size, includeLeading = false))
        .any { it !in setOf(1, per, pack, total) }) return bad()
  // Independently stated count in a remaining size phrase must not disagree.
  if (nestedSize.isEmpty() && size.isNotBlank() &&
      explicitCounts(size, includeLeading = false).any { it != per && it != pack && it != total && it != 1 }) return bad()
  return RetailContentsEvidence(LEAD_REFILL_KIND, per, pack, false)
}

private fun countedSetEvidence(title: String, size: String): RetailContentsEvidence? =
  countedContentsCache.get(title to size) { countedSetEvidenceUncached(title, size) }

private fun countedSetEvidenceUncached(title: String, size: String): RetailContentsEvidence? {
  pencilLeadEvidence(title, size)?.let { return it }
  supplyContentsEvidence(title, size)?.let { return it }
  val kind = countedSetKind(title) ?: if (countedKitPhrase.containsMatchIn(title) &&
    (countedPieceSize.containsMatchIn(title) || countedPieceSize.containsMatchIn(size))) "counted kit" else return null
  val titleCounts = countedContentCount.findAll(title).mapNotNull { countToken(it.groupValues[1]) }.toSet()
  val sizeCounts = countedContentCount.findAll(size).mapNotNull { countToken(it.groupValues[1]) }.toSet()
  // "1 Count" in a size field commonly means a single retail container.
  // The size field can independently disclose actual contents, e.g.
  // "102 Pieces (1 Pack)" where the catalog title omits 102.
  val allContents = titleCounts + (if (size.trim().matches(Regex("""1\s*(?:count|ct)""", RegexOption.IGNORE_CASE)) &&
    titleCounts.isNotEmpty()) emptySet<Int>() else sizeCounts)
  val inside = allContents.singleOrNull()
  val outer = (countedNamedOuter.findAll(title) + countedNamedOuter.findAll(size))
    .mapNotNull { countToken(it.groupValues[1]) }.toSet() +
    (countedNestedOuter.findAll(title) + countedNestedOuter.findAll(size))
      .mapNotNull { countToken(it.groupValues[1].ifBlank { it.groupValues[2] }) }.toSet() +
    (if (countedSingleOuter.containsMatchIn(title) || countedSingleOuter.containsMatchIn(size)) setOf(1) else emptySet())
  val packages = outer.singleOrNull() ?: 1
  val permitted = listOfNotNull(1, inside, packages).toSet()
  val unexplained = (explicitCounts(title, includeLeading = false) +
    explicitCounts(size, includeLeading = false)).any { it !in permitted }
  // A lot/pack count with no independent per-container contents is
  // ambiguous, never proof of multiple sellable products. Likewise do not
  // divide loose counts, conflicting counts, or heterogeneous bulk lots.
  val ambiguousOuter = outer.isEmpty() &&
    (countedAmbiguousLot.containsMatchIn(title) || countedAmbiguousLot.containsMatchIn(size))
  val independentLevels = countedNestedOuter.containsMatchIn(title) || countedNestedOuter.containsMatchIn(size) ||
    countedOuterOfContents.containsMatchIn(title) || countedOuterOfContents.containsMatchIn(size) ||
    countedEachContents.containsMatchIn(title) || countedEachContents.containsMatchIn(size)
  val bad = allContents.size > 1 || outer.size > 1 || unexplained || ambiguousOuter ||
    (packages > 1 && (inside == null || !independentLevels || mixedLot.containsMatchIn(title))) ||
    (inside == null && outer.isNotEmpty()) ||
    (outer.isEmpty() && (ambiguousQuantityText(title) || ambiguousQuantityText(size)))
  return RetailContentsEvidence(kind, inside, packages.takeUnless { bad || inside == null }, bad)
}

private fun retailContentsEvidence(title: String, size: String = ""): RetailContentsEvidence? =
  retailContentsCache.get(title to size) { retailContentsEvidenceUncached(title, size) }

private fun retailContentsEvidenceUncached(title: String, size: String): RetailContentsEvidence? {
  countedSetEvidence(title, size)?.let { return it }
  val kind = retailContentsKinds.firstOrNull { it.second.containsMatchIn(title) }?.first ?: return null
  val wipes = kind == "wipes"
  if (wipes && wipeReusableCloth.containsMatchIn(title)) return RetailContentsEvidence(kind, null, null, true)
  val normalizedWipeTitle = if (wipes) wipeEachContents.replace(title) { it.groupValues[1] + " Count" } else title
  val nestedWipeCount = wipes && (retailOuterNested.containsMatchIn(size) ||
    retailOuterNested.containsMatchIn(normalizedWipeTitle))
  // "60 each" alone could also refer to 60 separate articles. Require
  // explicit nested package evidence from title or size before using it.
  if (wipes && wipeEachContents.containsMatchIn(title) && !nestedWipeCount)
    return RetailContentsEvidence(kind, null, null, true)
  val contentTitle = if (nestedWipeCount) normalizedWipeTitle else title
  val titleCounts = retailContentCount.findAll(contentTitle).mapNotNull { countToken(it.groupValues[1]) }.toSet()
  val sizeCounts = retailContentCount.findAll(size).mapNotNull { countToken(it.groupValues[1]) }.toSet()
  // A "1 Count" size may describe the single outer box. Require the
  // actual contents from the title; don't promote a size-only inference.
  val candidate = titleCounts.singleOrNull()
  val outerNamed = (retailOuterPackage.findAll(title) + retailOuterNested.findAll(contentTitle) +
    retailOuterNested.findAll(size) + (if (nestedWipeCount) wipeTitlePackCount.findAll(title) else emptySequence()))
    .mapNotNull { countToken(it.groupValues[1]) }.toSet() +
    (if (retailSingleOuter.containsMatchIn(title) || retailSingleOuter.containsMatchIn(size)) setOf(1) else emptySet())
  val packages = outerNamed.singleOrNull() ?: 1
  val unexplained = (explicitCounts(title, includeLeading = false) +
    explicitCounts(size, includeLeading = false)).any { it != 1 && it != candidate && it != packages }
  val ambiguousOuter = outerNamed.isEmpty() && (retailOuterClue.containsMatchIn(title) ||
    retailOuterClue.containsMatchIn(size))
  // If the title says "lot/bulk" with no outer-package count, never
  // interpret the inner count as the lot size. An explicit pack of N
  // counts inside a pack is supported only with distinct outer wording.
  val bad = titleCounts.size != 1 || sizeCounts.any { it != 1 && it != candidate } ||
    outerNamed.size > 1 || (packages > 1 && packages == candidate) || unexplained || ambiguousOuter ||
    mixedLot.containsMatchIn(title) || ambiguousQuantityText(title) && outerNamed.isEmpty()
  return RetailContentsEvidence(kind, candidate, packages.takeUnless { bad }, bad)
}
private fun retailContentsQuantity(title: String, fields: List<Int>, size: String,
  description: String = ""): QuantityEvidence? {
  val e = retailContentsEvidence(title, size) ?: return null
  // When the title has no explicit inner count, allow normal single item
  // identity review, but not unverified quantity multiplication.
  if (e.conflict && countedSetEvidence(title, size) != null) return QuantityEvidence(null, true)
  if (e.conflict && e.kind == "wipes" &&
      (wipeReusableCloth.containsMatchIn(title) || wipeEachContents.containsMatchIn(title)))
    return QuantityEvidence(null, true)
  if (e.inside == null && !retailContentCount.containsMatchIn(title) && !retailOuterClue.containsMatchIn(title) &&
      !retailOuterClue.containsMatchIn(size) && fields.none { it > 1 } &&
      explicitCounts(title).none { it > 1 } && explicitCounts(size).none { it > 1 })
    return QuantityEvidence(null)
  val (described, descriptionConflict) = soldDescriptionCounts(description)
  if (e.kind == LEAD_REFILL_KIND) {
    // Structured quantity fields must refer to the outer retail pack,
    // not the pieces of lead. Reject contradictory seller statements.
    val packages = e.packages ?: return QuantityEvidence(null, true)
    val inside = e.inside ?: return QuantityEvidence(null, true)
    if (e.conflict || descriptionConflict || fields.any { it != 1 && it != packages } ||
        described.any { it != packages && it != inside * packages } ||
        pencilLeadLoose.containsMatchIn(description)) return QuantityEvidence(null, true)
    return QuantityEvidence(packages, textConfirmed = true)
  }
  val supplyTotal = if (supplyContentsEvidence(title, size) != null && e.inside != null &&
    e.packages != null && e.packages > 1) e.inside.toLong().times(e.packages)
      .takeIf { it <= Int.MAX_VALUE }?.toInt() else null
  val permitted = listOfNotNull(1, e.inside, e.packages, supplyTotal).toSet()
  if (e.conflict || descriptionConflict || (fields + described).any { it !in permitted } ||
      (e.packages == 1 && described.any { it > 1 && it != e.inside }) ||
      (e.packages == 1 && retailOuterPackage.containsMatchIn(description) &&
        retailOuterPackage.findAll(description).any { (countToken(it.groupValues[1]) ?: 0) > 1 }))
    return QuantityEvidence(null, true)
  return QuantityEvidence(e.packages, textConfirmed = e.packages != null)
}
private fun retailContentsConflict(a: String, b: String, sizeA: String = "", sizeB: String = ""): Boolean {
  val left = retailContentsEvidence(a, sizeA) ?: return false
  val right = retailContentsEvidence(b, sizeB) ?: return false
  if ((countedSetEvidence(a, sizeA) != null || countedSetEvidence(b, sizeB) != null) &&
      left.kind != right.kind) return true
  return left.kind == right.kind && left.inside != null && right.inside != null && left.inside != right.inside
}
private fun retailPlanConflict(a: String, b: String, units: Int, pack: Int,
  sizeA: String = "", sizeB: String = ""): Boolean {
  val left = retailContentsEvidence(a, sizeA)
  val right = retailContentsEvidence(b, sizeB)
  if (left == null && right == null) return false
  return left == null || right == null || left.conflict || right.conflict ||
    left.kind != right.kind || left.inside == null || left.inside != right.inside ||
    left.packages != units || right.packages != pack
}
private val savedQuantityPlanPattern = Regex("""^([0-9]+) units → [0-9]+ × ([0-9]+)-pack""")
private fun retainedRetailPlanConflict(a: String, b: String, label: String): Boolean {
  if (label.isBlank()) return false
  val plan = savedQuantityPlanPattern.find(label)
  if (plan == null) return retailContentsEvidence(a) != null || retailContentsEvidence(b) != null
  val units = plan.groupValues[1].toIntOrNull() ?: return true
  val pack = plan.groupValues[2].toIntOrNull() ?: return true
  return retailPlanConflict(a, b, units, pack)
}

private fun componentRetailLotAmbiguous(title: String): Boolean =
  if (compositeCartridge(title)) {
    val colorCount = cartridgeComponentColors(title).size
    colorCount < 2 || cartridgeOuterLot.containsMatchIn(title) ||
      ambiguousQuantityText(title) || explicitCounts(title, includeLeading = false)
        .any { it != 1 && it != colorCount }
  } else componentPackageRisk(title) && componentLotMarker.containsMatchIn(title)

private fun compositeCartridgeQuantity(title: String, fields: List<Int>,
  size: String = "", description: String = ""): QuantityEvidence {
  val colorCount = cartridgeComponentColors(title).size
  val (described, describedConflict) = soldDescriptionCounts(description)
  val describedOuterLot = soldQuantityPrefix.findAll(description).any { marker ->
    cartridgeOuterLot.containsMatchIn(description.substring(marker.range.last + 1)
      .trimStart().take(100).substringBefore(';').substringBefore('\n'))
  }
  val counts = fields + explicitCounts(size, includeLeading = false) + described
  val conflict = componentRetailLotAmbiguous(title) || ambiguousQuantityText(size) ||
    cartridgeOuterLot.containsMatchIn(size) || describedConflict || describedOuterLot ||
    counts.any { it != 1 && it != colorCount }
  // One retail kit, never N interchangeable cartridges. Explicit outer
  // multi-kit lots stay blocked pending independent package-level evidence.
  return if (conflict) QuantityEvidence(null, true)
    else QuantityEvidence(1, textConfirmed = false)
}
private fun componentContentCounts(title: String): Set<Int> {
  val pattern = when (componentKind(title)) {
    "labels" -> labelContents
    "pieces" -> pieceContents
    else -> return emptySet()
  }
  return pattern.findAll(title).mapNotNull { positiveInteger(it.groupValues[1]) }.toSet()
}

// Parse actual variant measurements before title tokenization can erase
// punctuation (e.g. 1/2", 1 3/4", 2-5/8", 1.3 Cup and 9.6-Cup).
private const val VARIANT_NUMBER = """(?:[0-9]+\s*[- ]\s*[0-9]+\s*/\s*[0-9]+|[0-9]+\s*/\s*[0-9]+|[0-9]+(?:\.[0-9]+)?)"""
private const val LENGTH_UNIT = """(?:inches?|in|mm|cm|millimeters?|centimeters?|feet|foot|ft|")"""
private val variantMeasurement = Regex(
  """(?<![a-z0-9./])($VARIANT_NUMBER)\s*[-‐‑–]?\s*(fl\.?\s*oz|fluid\s+ounces?|cups?(?!\s+holders?\b)|ml|milliliters?|millilitres?|liters?|litres?|l|quarts?|qt|gallons?|gal|$LENGTH_UNIT|ounces?|oz|grams?|kg|mg|g|pounds?|lbs?|gb|tb|mb)(?![a-z0-9])""",
  RegexOption.IGNORE_CASE)
private val variantDimensions = Regex(
  """(?<![a-z0-9./])($VARIANT_NUMBER)\s*[-‐‑–]?\s*($LENGTH_UNIT)?\s*[x×]\s*($VARIANT_NUMBER)\s*[-‐‑–]?\s*($LENGTH_UNIT)(?![a-z0-9])""",
  RegexOption.IGNORE_CASE)

private fun normalizedMeasurementText(value: String): String = value.lowercase(Locale.US)
  .replace('″', '"').replace('“', '"').replace('”', '"')
  .replace("½", " 1/2").replace("¼", " 1/4").replace("¾", " 3/4")
  .replace("⅛", " 1/8").replace("⅜", " 3/8").replace("⅝", " 5/8").replace("⅞", " 7/8")
  .replace("⅓", " 1/3").replace("⅔", " 2/3").replace('⁄', '/')
  .replace('‐', '-').replace('‑', '-').replace('–', '-')

private fun variantNumber(value: String): Double? {
  val text = value.trim()
  val mixed = Regex("""^([0-9]+)\s*[- ]\s*([0-9]+)\s*/\s*([0-9]+)$""").matchEntire(text)
  if (mixed != null) {
    val denominator = mixed.groupValues[3].toDoubleOrNull()?.takeIf { it > 0 } ?: return null
    return (mixed.groupValues[1].toDoubleOrNull() ?: return null) +
      (mixed.groupValues[2].toDoubleOrNull() ?: return null) / denominator
  }
  val fraction = Regex("""^([0-9]+)\s*/\s*([0-9]+)$""").matchEntire(text)
  if (fraction != null) {
    val denominator = fraction.groupValues[2].toDoubleOrNull()?.takeIf { it > 0 } ?: return null
    return (fraction.groupValues[1].toDoubleOrNull() ?: return null) / denominator
  }
  return text.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
}

private data class VariantMeasure(val kind: String, val value: Double)
private fun variantMeasure(number: String, rawUnit: String): VariantMeasure? {
  val n = variantNumber(number) ?: return null
  val unit = rawUnit.lowercase(Locale.US).replace(Regex("""[.\s]"""), "")
  val pair = when (unit) {
    "in", "inch", "inches", "\"" -> "length" to 25.4
    "mm", "millimeter", "millimeters" -> "length" to 1.0
    "cm", "centimeter", "centimeters" -> "length" to 10.0
    "ft", "foot", "feet" -> "length" to 304.8
    "cup", "cups" -> "capacity" to 236.5882365
    "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "capacity" to 1.0
    "l", "liter", "liters", "litre", "litres" -> "capacity" to 1000.0
    "floz", "fluidounce", "fluidounces" -> "capacity" to 29.57352956
    "qt", "quart", "quarts" -> "capacity" to 946.352946
    "gal", "gallon", "gallons" -> "capacity" to 3785.411784
    "oz", "ounce", "ounces" -> "weight" to 28.349523125
    "g", "gram", "grams" -> "weight" to 1.0
    "mg" -> "weight" to 0.001
    "kg" -> "weight" to 1000.0
    "lb", "lbs", "pound", "pounds" -> "weight" to 453.59237
    "mb" -> "storage" to 1.0
    "gb" -> "storage" to 1000.0
    "tb" -> "storage" to 1000000.0
    else -> return null
  }
  return VariantMeasure(pair.first, n * pair.second)
}

private fun explicitVariantMeasures(text: String): Map<String, Set<Double>> {
  val cleaned = normalizedMeasurementText(text)
  val values = mutableListOf<VariantMeasure>()
  variantMeasurement.findAll(cleaned).forEach {
    variantMeasure(it.groupValues[1], it.groupValues[2])?.let { value -> values.add(value) }
  }
  // "1 x 2-5/8 inch" has an implied inch unit on its first dimension.
  variantDimensions.findAll(cleaned).forEach {
    // "6 x 3-inch" can mean six units, not a six-inch dimension. Infer
    // the omitted unit only in clear dimension/label context.
    val firstUnit = it.groupValues[2]
    if (firstUnit.isBlank() && componentKind(text) != "labels" &&
        !Regex("""\b(?:dimensions?|measures?)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text))
      return@forEach
    val secondUnit = it.groupValues[4]
    variantMeasure(it.groupValues[1], firstUnit.ifBlank { secondUnit })?.let { value -> values.add(value) }
    variantMeasure(it.groupValues[3], secondUnit)?.let { value -> values.add(value) }
  }
  return values.groupBy { it.kind }.mapValues { (_, rows) -> rows.map { it.value }.toSet() }
}
private fun equivalentVariantMeasure(a: Double, b: Double): Boolean =
  kotlin.math.abs(a - b) <= maxOf(a, b) * 0.01 + 0.000001

private fun matchingCapacitySets(a: Set<Double>, b: Set<Double>): Boolean =
  a.isNotEmpty() && b.isNotEmpty() &&
    a.all { x -> b.any { y -> equivalentVariantMeasure(x, y) } } &&
    b.all { y -> a.any { x -> equivalentVariantMeasure(x, y) } }

private val statedEachMeasure = Regex("""^\s*(?:each|per\s+(?:unit|bottle|jar|tube|bar|can|item))\b""", RegexOption.IGNORE_CASE)
private val statedTotalMeasure = Regex("""(?:\btotal(?:\s+(?:net|weight|volume|contents?))?\s*[:=]?\s*)$""", RegexOption.IGNORE_CASE)
private val statedTimesMeasure = Regex("""(?<![a-z0-9./])([0-9]{1,3})\s*[x×]\s*$""", RegexOption.IGNORE_CASE)
private fun unitAwareVariantMeasures(text: String, count: Int?, original: Map<String, Set<Double>>): Map<String, Set<Double>> {
  if (count == null || count < 2 || !text.contains("total", ignoreCase = true)) return original
  val clean = normalizedMeasurementText(text)
  val matches = variantMeasurement.findAll(clean).toList()
  val each = matches.mapNotNull { m ->
    val prefix = clean.substring(0, m.range.first)
    val suffix = clean.substring(m.range.last + 1)
    val times = statedTimesMeasure.find(prefix)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (statedEachMeasure.containsMatchIn(suffix) || times == count)
      variantMeasure(m.groupValues[1], m.groupValues[2]) else null
  }
  val removed = matches.filter { m ->
    val prefix = clean.substring(0, m.range.first)
    if (!statedTotalMeasure.containsMatchIn(prefix)) return@filter false
    val total = variantMeasure(m.groupValues[1], m.groupValues[2]) ?: return@filter false
    val perUnit = each.filter { it.kind == total.kind }.map { it.value }.distinct()
    total.kind in setOf("weight", "capacity") && perUnit.size == 1 &&
      equivalentVariantMeasure(total.value, perUnit.single() * count)
  }
  if (removed.isEmpty()) return original
  var remaining = clean
  for (m in removed.sortedByDescending { it.range.first })
    remaining = remaining.replaceRange(m.range, " ")
  return explicitVariantMeasures(remaining)
}

private fun equivalentPureCapacitySize(first: String, second: String): Boolean {
  fun pure(text: String): Map<String, Set<Double>> {
    val clean = normalizedMeasurementText(text)
    val remainder = variantMeasurement.replace(clean, "").replace(Regex("""[\s,./()\-]+"""), "")
    if (remainder.isNotEmpty()) return emptyMap()
    val measures = explicitVariantMeasures(text)
    return if (measures.size == 1 && measures.keys.single() in setOf("capacity", "weight")) measures else emptyMap()
  }
  val a = pure(first)
  val b = pure(second)
  return a.size == 1 && a.keys == b.keys && matchingCapacitySets(a.values.single(), b.values.single())
}

private fun measurementConflictReason(first: Map<String, Set<Double>>, second: Map<String, Set<Double>>): String? {
  for (kind in first.keys.intersect(second.keys)) {
    val left = first.getValue(kind)
    val right = second.getValue(kind)
    val anyEqual = left.any { l -> right.any { r -> equivalentVariantMeasure(l, r) } }
    // When each side provides the same number of measurements, every
    // dimension/size must agree. Partial descriptions with more measurements
    // on one side are not themselves proof of a contradiction.
    if (!anyEqual || (left.size == right.size &&
        (!left.all { l -> right.any { r -> equivalentVariantMeasure(l, r) } } ||
         !right.all { r -> left.any { l -> equivalentVariantMeasure(l, r) } })))
      return "$kind measurement conflict"
  }
  return null
}

// Compare explicit product roles, not just shared brand/series vocabulary.
// Keep this narrow: general nouns such as "kitchen" are not identity evidence.
private val distinctProductRoles = listOf(
  "corn holder" to """\b(?:corn\s+(?:cob\s+)?holders?|corn\s+skewers?)\b""",
  "utensil set" to """\b(?:kitchen\s+)?utensils?\s+sets?\b""",
  "measuring spoon" to """\bmeasuring\s+spoons?\b""",
  "measuring cup" to """\bmeasuring\s+cups?\b""",
  "spatula" to """\bspatulas?\b""",
  "tongs" to """\btongs\b""",
  "whisk" to """\bwhisks?\b""",
  "can opener" to """\bcan\s+openers?\b""",
  "peeler" to """\bpeelers?\b""",
  "grater" to """\bgraters?\b"""
).map { (kind, pattern) -> kind to Regex(pattern, RegexOption.IGNORE_CASE) }
private fun productRoles(title: String): Set<String> =
  distinctProductRoles.filter { (_, pattern) -> pattern.containsMatchIn(title) }.map { it.first }.toSet()

private val containerMaterialPattern = Regex(
  """\b(glass|plastic|stainless\s+steel|silicone|ceramic)\s+(?:(?:clear|airtight|leakproof|food|storage|meal|prep)\s+){0,5}containers?\b""",
  RegexOption.IGNORE_CASE)
private val foodContainer = Regex("""\b(?:food\s+storage|meal\s+prep|storage)\s+containers?\b""", RegexOption.IGNORE_CASE)
private val explicitMaterial = Regex("""\b(?:glass|plastic|stainless\s+steel|silicone|ceramic|aluminum|aluminium|wood|nylon|cotton|polyester)\b""", RegexOption.IGNORE_CASE)
private fun normalizedMaterials(value: String): Set<String> =
  explicitMaterial.findAll(value).map { normalized(it.value).replace("aluminium", "aluminum") }.toSet()

private fun materialConflict(a: String, b: String, materialA: String, materialB: String): Boolean {
  val structuredA = normalizedMaterials(materialA)
  val structuredB = normalizedMaterials(materialB)
  if (structuredA.size == 1 && structuredB.size == 1 && structuredA != structuredB) return true
  if (!foodContainer.containsMatchIn(a) || !foodContainer.containsMatchIn(b)) return false
  // Title material applies only to an identified food-container family.
  // A second material (e.g. plastic lid on glass) is ambiguous, not a conflict.
  fun forContainer(title: String, structured: Set<String>): Set<String> {
    val adjacent = containerMaterialPattern.findAll(title).map { normalized(it.groupValues[1]) }.toSet()
    return adjacent.ifEmpty { structured.ifEmpty { normalizedMaterials(title) } }
  }
  val first = forContainer(a, structuredA)
  val second = forContainer(b, structuredB)
  return first.size == 1 && second.size == 1 && first != second
}

// Scope clothing checks to actual apparel titles. Ordinary pack counts, model
// numbers, thread counts and dimensions are never interpreted as clothing size.
private val apparelPattern = Regex("""\b(?:socks?|hosiery|shirts?|t-shirts?|pants|shorts|underwear|briefs|boxers|leggings|hoodies|sweaters|jackets)\b""", RegexOption.IGNORE_CASE)
private val sockPattern = Regex("""\b(?:socks?|hosiery)\b""", RegexOption.IGNORE_CASE)
private val sockLines = listOf(
  "bigman" to """\b(?:big\s*man|big\s*men|big\s*(?:&|and)\s*tall)\b""",
  "workgear" to """\bwork\s*gear\b""",
  "dual defense" to """\bdual\s+defen[cs]e\b"""
).map { (key, pattern) -> key to Regex(pattern, RegexOption.IGNORE_CASE) }
private val sockLengths = listOf(
  "crew" to """\bcrew\b""", "ankle" to """\bankle\b""",
  "no show" to """\bno[ -]?show\b""", "over calf" to """\bover[ -]the[ -]calf\b"""
).map { (key, pattern) -> key to Regex(pattern, RegexOption.IGNORE_CASE) }
private val extendedApparelSize = Regex("""\b(?:[2-9]XBT?|[2-9]XLT|XLT|[2-9]XL|XXXL|XXL)\b""", RegexOption.IGNORE_CASE)
private val standardApparelSize = Regex("""\bsize\s*[:=]?\s*(XS|S|M|L|XL|XXL|XXXL|[2-9]XL)\b""", RegexOption.IGNORE_CASE)
private val standaloneApparelSize = Regex("""^\s*(XS|S|M|L|XL|XXL|XXXL|[2-9]XL)\s*$""", RegexOption.IGNORE_CASE)
internal data class ApparelEvidence(val apparel: Boolean, val socks: Boolean,
  val lines: Set<String>, val lengths: Set<String>, val sizes: Set<String>, val extended: Set<String>)
private fun apparelEvidence(title: String, size: String): ApparelEvidence {
  val explicitApparel = apparelPattern.containsMatchIn(title)
  val namedLines = sockLines.filter { it.second.containsMatchIn(title) }.map { it.first }.toSet()
  val namedLengths = sockLengths.filter { it.second.containsMatchIn(title) }.map { it.first }.toSet()
  // Some catalog sock titles omit "socks": e.g. Fruit of the Loom
  // BigMan White Crew. Scope this inference to this named family and
  // style, and never infer socks from an explicitly different garment.
  val socks = sockPattern.containsMatchIn(title) ||
    (!explicitApparel && titleWords(title).containsAll(setOf("fruit", "loom")) &&
      namedLines.isNotEmpty() && namedLengths.isNotEmpty())
  val apparel = explicitApparel || socks
  if (!apparel) return ApparelEvidence(false, false, emptySet(), emptySet(), emptySet(), emptySet())
  fun canonicalSize(value: String) = when (val upper = value.uppercase(Locale.US)) {
    "XXL" -> "2XL"
    "XXXL" -> "3XL"
    else -> upper
  }
  val combined = "$title $size"
  val extended = extendedApparelSize.findAll(combined).map { canonicalSize(it.value) }.toSet()
  val sizes = standardApparelSize.findAll(combined).map { canonicalSize(it.groupValues[1]) }.toSet() +
    listOfNotNull(standaloneApparelSize.matchEntire(size)?.let { canonicalSize(it.groupValues[1]) }) + extended
  return ApparelEvidence(true, socks,
    if (socks) namedLines else emptySet(),
    if (socks) namedLengths else emptySet(),
    sizes, extended)
}
private fun apparelVariantReason(a: ApparelEvidence, b: ApparelEvidence): String? {
  if (!a.apparel || !b.apparel) return null
  if (a.socks && b.socks) {
    if (a.lines.isNotEmpty() && b.lines.isNotEmpty() && a.lines.intersect(b.lines).isEmpty())
      return "apparel product-line conflict"
    if (a.lengths.isNotEmpty() && b.lengths.isNotEmpty() && a.lengths.intersect(b.lengths).isEmpty())
      return "sock style conflict"
  }
  if (a.sizes.isNotEmpty() && b.sizes.isNotEmpty() && a.sizes.intersect(b.sizes).isEmpty())
    return "apparel size conflict"
  // Explicit extended sizing requires corroboration; do not equate a
  // generic crew sock with a 3XB specialty product.
  if ((a.extended.isNotEmpty() || b.extended.isNotEmpty()) &&
      a.extended.intersect(b.extended).isEmpty()) return "extended apparel size unverified"
  return null
}

// Explicit absence is not ordinary title similarity. A chipless filter is
// not interchangeable with an OEM RFID-equipped filter. Optional components
// (e.g. batteries in a toy) conflict only when the target explicitly includes them.
private val omittedRfid = Regex(
  """\b(?:(?:no|without|missing|lacks?)\s+(?:(?:an?|the)\s+)?rfid(?:\s+(?:chip|sensor|tag))?|rfid(?:\s+(?:chip|sensor|tag))?\s+(?:is\s+)?(?:missing|removed|not\s+included|absent)|rfid[- ]free)\b(?!\s+(?:required|needed|necessary))""",
  RegexOption.IGNORE_CASE)
private val omittedChip = Regex(
  """\b(?:(?:no|without|missing|lacks?)\s+(?:(?:an?|the)\s+)?(?:electronic\s+)?chip|chip\s+(?:is\s+)?(?:missing|removed|not\s+included|absent)|chipless|chip[- ]free)\b(?!\s+(?:required|needed|necessary))""",
  RegexOption.IGNORE_CASE)
private val chipHardware = Regex("""\b(?:xwfe|filters?|cartridges?|toner|printers?|inkjets?|rfid\s+(?:chip|sensor|tag))\b""", RegexOption.IGNORE_CASE)
private val explicitlyIncomplete = Regex(
  """\b(?:incomplete\s+(?:set|kit|bundle|product|package)|(?:set|kit|bundle)\s+(?:is\s+)?incomplete|missing\s+(?:(?:some|the|a|one|original)\s+)?(?:parts?|components?|pieces?|accessor(?:y|ies)|batter(?:y|ies)|chargers?|remotes?|adapters?)|(?:parts?|components?|pieces?|accessor(?:y|ies)|batter(?:y|ies)|chargers?|remotes?|adapters?)\s+(?:are\s+|is\s+)?missing)\b""",
  RegexOption.IGNORE_CASE)
private val optionalComponentTerms = listOf(
  "battery" to """batter(?:y|ies)""",
  "charger" to """chargers?""",
  "remote" to """remote(?:\s+controls?)?""",
  "adapter" to """(?:power\s+)?adapters?""",
  "accessories" to """accessor(?:y|ies)"""
)
private data class OptionalComponentRule(val name: String, val absent: Regex, val present: Regex)
private val optionalComponentRules = optionalComponentTerms.map { (name, term) ->
  OptionalComponentRule(name,
    Regex("""\b(?:(?:no|without)\s+(?:(?:an?|the|any)\s+)?(?:$term)|(?:$term)\s+(?:are\s+|is\s+)?not\s+included)\b(?!\s+(?:required|needed|necessary))""", RegexOption.IGNORE_CASE),
    Regex("""\b(?:(?:with|includes?|including|comes\s+with|contains?)\s+(?:(?:an?|the|[0-9]+|rechargeable|original|power|two|one)\s+){0,3}(?:$term)(?!\s+(?:powered|not\s+included|required|needed))|(?:$term)\s+(?:is\s+|are\s+)?included)\b""", RegexOption.IGNORE_CASE))
}

private val absenceNegation = Regex("""\b(?:no|not|without|zero)\s*$""", RegexOption.IGNORE_CASE)
private fun explicitAbsence(pattern: Regex, text: String): Boolean =
  pattern.findAll(text).any { hit ->
    !absenceNegation.containsMatchIn(text.substring(maxOf(0, hit.range.first - 28), hit.range.first))
  }
private fun componentAbsenceEvidence(title: String, detail: String = ""): Set<String> {
  val clean = if (detail.isBlank()) "" else detail.take(1500).replace(Regex("<[^>]{1,200}>"), " ")
  val text = "$title $clean"
  val found = linkedSetOf<String>()
  if (chipHardware.containsMatchIn(text) && (explicitAbsence(omittedRfid, text) || explicitAbsence(omittedChip, text)))
    found.add("functional chip")
  if (explicitAbsence(explicitlyIncomplete, text)) found.add("incomplete product")
  for (rule in optionalComponentRules) if (explicitAbsence(rule.absent, text)) found.add(rule.name)
  return found
}

private fun hardComponentReason(evidence: Set<String>): String? = when {
  "functional chip" in evidence -> "missing functional chip / RFID"
  "incomplete product" in evidence -> "explicitly incomplete product"
  else -> null
}

private fun functionalComponentConflict(ebayTitle: String, amazonTitle: String): String? =
  functionalComponentConflict(componentAbsenceEvidence(ebayTitle), amazonTitle)
private fun functionalComponentConflict(absent: Set<String>, amazonTitle: String): String? {
  if (absent.isEmpty()) return null
  hardComponentReason(absent)?.let { return it }
  val amazonAbsent = componentAbsenceEvidence(amazonTitle)
  for (rule in optionalComponentRules)
    if (rule.name in absent && rule.name !in amazonAbsent && rule.present.containsMatchIn(amazonTitle))
      return "missing included ${rule.name}"
  return null
}

// Only definitive incomplete-item evidence is remembered. No prices, shipping,
// arbitrary identity disagreements or negative profitability are cached here.
// Keep per-variation identity, hash the exact summary title, and expire quickly
// so corrected or relisted products can return to discovery.
private class RejectedListingMemory(context: Context) {
  private val prefs = context.getSharedPreferences("FlipFinderRejectedListingsV1", Context.MODE_PRIVATE)
  private data class Rejection(val titleHash: String, val reason: String, val expires: Long)
  private val entries = linkedMapOf<String, Rejection>()
  private val currentRejected = mutableSetOf<String>()
  private val memoryHits = mutableSetOf<String>()
  private val currentReasons = linkedMapOf<String, String>()
  private val ttl = 24L * 60 * 60 * 1000
  init {
    val saved = runCatching { JSONObject(prefs.getString("entries", "{}") ?: "{}") }.getOrDefault(JSONObject())
    val keys = saved.keys()
    val now = System.currentTimeMillis()
    while (keys.hasNext() && entries.size < 6000) {
      val id = keys.next()
      val row = saved.optJSONObject(id) ?: continue
      val expires = row.optLong("expires")
      val reason = row.optString("reason")
      val hash = row.optString("hash")
      if (discoveryListingIdentity(id) == id && expires in (now + 1)..(now + ttl) &&
          hash.matches(Regex("[0-9a-f]{64}")) && reason in listOf("missing functional chip / RFID", "explicitly incomplete product"))
        entries[id] = Rejection(hash, reason, expires)
    }
  }
  private fun hash(title: String): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(title.trim().toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(Locale.US, it.toInt() and 255) }
  private fun id(listing: EbayListing): String? = discoveryListingIdentity(listingKey(listing), listing.url)
  @Synchronized fun reason(listing: EbayListing): String? {
    val actual = hardComponentReason(listing.componentEvidence)
    if (actual == null && entries.isEmpty()) return null
    val identity = id(listing)
    val key = identity ?: listingKey(listing)
    if (actual != null) {
      currentRejected.add(key); currentReasons[key] = actual
      if (identity != null) {
        val prior = entries[identity]
        // Do not prolong a cached detail rejection merely from repeated summaries.
        if (prior == null || prior.expires <= System.currentTimeMillis() || prior.titleHash != hash(listing.title))
          entries[identity] = Rejection(hash(listing.title), actual, System.currentTimeMillis() + ttl)
      }
      return actual
    }
    val previous = identity?.let { entries[it] } ?: return null
    if (previous.expires <= System.currentTimeMillis() || previous.titleHash != hash(listing.title)) {
      if (identity != null) entries.remove(identity); return null
    }
    currentRejected.add(key); memoryHits.add(key); currentReasons[key] = previous.reason
    return previous.reason
  }
  @Synchronized fun rememberDetail(summary: EbayListing, detail: EbayListing) {
    val reason = hardComponentReason(detail.componentEvidence) ?: return
    val key = id(summary) ?: return
    if (key != id(detail)) return
    entries[key] = Rejection(hash(summary.title), reason, System.currentTimeMillis() + ttl)
    currentRejected.add(key); currentReasons[key] = reason
  }
  @Synchronized fun summary(): String {
    val chip = currentReasons.values.count { it == "missing functional chip / RFID" }
    val incomplete = currentReasons.values.count { it == "explicitly incomplete product" }
    return "${currentRejected.size} incomplete-item listings rejected ($chip chip/RFID, $incomplete incomplete; ${memoryHits.size} cached detail rejections)"
  }
  @Synchronized fun save() {
    val now = System.currentTimeMillis()
    val data = JSONObject()
    entries.entries.filter { it.value.expires > now }.sortedByDescending { it.value.expires }.take(6000).forEach { (key, row) ->
      data.put(key, JSONObject().put("hash", row.titleHash).put("reason", row.reason).put("expires", row.expires))
    }
    prefs.edit().putString("entries", data.toString()).apply()
  }
}

private data class DueCloudProduct(val asin: String, val originalSource: String, val previouslyChecked: Boolean)
private data class ValueFirstSeedBatch(
  val rows: List<DueCloudProduct>, val profileCounts: Map<String, Int>,
  val failedProfiles: Int, val refill: String
)


// Product form is a physical identity requirement, not a confidence signal.
// Do not infer a form from net weight, volume, quantity, price or brand.
// Scope ambiguous words (e.g. capsules, pods, powder) to their product domain.
private val formNutrition = Regex("""\b(?:protein|meal[\s-]+replacement)\b""", RegexOption.IGNORE_CASE)
private val formNutritionPowder = Regex("""\b(?:powder(?:ed|s)?|(?:protein|shake|drink|meal[\s-]+replacement)\s+mix(?:es)?)\b""", RegexOption.IGNORE_CASE)
private val formNutritionRtd = Regex("""\b(?:ready[\s-]+to[\s-]+drink|RTD)\b""", RegexOption.IGNORE_CASE)
private val formNutritionShake = Regex("""\b(?:(?:liquid\s+protein|protein\s+liquid)|protein\s+(?:shakes?|drinks?|beverages?)|meal[\s-]+replacement\s+(?:shakes?|drinks?)|shakes?)\b""", RegexOption.IGNORE_CASE)
private val formNutritionBar = Regex("""\b(?:protein|meal[\s-]+replacement)\s+bars?\b""", RegexOption.IGNORE_CASE)
private val formDetergent = Regex("""\bdetergents?\b""", RegexOption.IGNORE_CASE)
private val formLaundry = Regex("""\b(?:laundry|clothes\s+detergent|washing\s+detergent)\b""", RegexOption.IGNORE_CASE)
private val formDish = Regex("""\b(?:dishwasher|dishwashing|dish\s+detergent)\b""", RegexOption.IGNORE_CASE)
private val formPods = Regex("""\b(?:pods?|pacs?|packs?\s+of\s+pods?|capsules?)\b""", RegexOption.IGNORE_CASE)
private val formTablets = Regex("""\b(?:tablets?|tabs?|caplets?)\b""", RegexOption.IGNORE_CASE)
private val formSheets = Regex("""\b(?:detergent\s+sheets?|laundry\s+sheets?|dishwasher\s+sheets?)\b""", RegexOption.IGNORE_CASE)
private val formLiquid = Regex("""\b(?:liquid|gel)\b""", RegexOption.IGNORE_CASE)
private val formPowder = Regex("""\b(?:powder(?:ed|s)?|granules?)\b""", RegexOption.IGNORE_CASE)
private val formSupplement = Regex("""\b(?:dietary\s+supplements?|supplements?|vitamins?|multivitamins?|fish\s+oil|omega[\s-]*3|melatonin|magnesium|probiotics?|biotin|zinc|calcium|collagen|ashwagandha|electrolytes?)\b""", RegexOption.IGNORE_CASE)
private val formCapsules = Regex("""\b(?:capsules?|soft[\s-]*gels?)\b""", RegexOption.IGNORE_CASE)
private val formGummies = Regex("""\b(?:gumm(?:y|ies))\b""", RegexOption.IGNORE_CASE)
private val formCleaning = Regex("""\b(?:cleaning|cleaners?|disinfect(?:ant|ing|ion)?s?|saniti[sz](?:er|ing|ation)s?)\b""", RegexOption.IGNORE_CASE)
private val formWipes = Regex("""\b(?:wipes?|towelettes?)\b""", RegexOption.IGNORE_CASE)
private val formSpray = Regex("""\b(?:sprays?|aerosols?)\b""", RegexOption.IGNORE_CASE)
private val formAccessory = Regex("""\b(?:empty\s+(?:(?:cleaning|spray|shaker)\s+){0,2}(?:bottles?|containers?)|(?:protein\s+)?shaker\s+bottles?|spray\s+bottles?\s+(?:empty|only)|replacement\s+(?:sprayer|nozzle)s?)\b""", RegexOption.IGNORE_CASE)
private val formNegation = Regex("""\b(?:not|no|without|instead\s+of)\s+(?:a\s+|an\s+|the\s+)?(?:powder(?:ed)?|liquid|pods?|capsules?|gumm(?:y|ies)|tablets?|wipes?|sprays?|shakes?)\b|\b(?:powder|liquid|gel|capsule|gummy|wax)[\s-]+free\b""", RegexOption.IGNORE_CASE)

private fun explicitProductForms(title: String, size: String = ""): Map<String, String> {
  val text = "$title $size"
  // Negated/choice or accessory wording is not reliable positive form evidence.
  if (formNegation.containsMatchIn(text) || formAccessory.containsMatchIn(text)) return emptyMap()
  val forms = linkedMapOf<String, String>()
  fun record(domain: String, vararg candidates: Pair<String, Boolean>) {
    val kind = candidates.filter { it.second }.map { it.first }.distinct().singleOrNull()
    if (kind != null) forms[domain] = kind
  }
  if (formNutrition.containsMatchIn(text)) {
    val powder = formNutritionPowder.containsMatchIn(text)
    val explicitDrink = formNutritionRtd.containsMatchIn(text)
    // "Protein shake mix" is powder; a bare shake or protein drink is
    // liquid unless mix/powder is explicit. Contradictory RTD + powder
    // evidence is ambiguous and never promoted as a form match.
    record("protein/nutrition",
      "powder" to powder,
      "ready-to-drink" to (explicitDrink || (!powder && formNutritionShake.containsMatchIn(text))),
      "bar" to formNutritionBar.containsMatchIn(text))
  }
  val laundry = formLaundry.containsMatchIn(text)
  val dish = formDish.containsMatchIn(text)
  val detergent = laundry || dish || formDetergent.containsMatchIn(text)
  if (detergent && !(laundry && dish)) {
    val pod = formPods.containsMatchIn(text)
    val tablet = formTablets.containsMatchIn(text)
    val sheet = formSheets.containsMatchIn(text)
    val solidDose = pod || tablet || sheet
    // Detergent pods and tablets may explicitly contain liquid or powder.
    // A pod containing liquid is not bottled liquid detergent.
    record("detergent",
      "pod" to pod, "tablet" to tablet, "sheet" to sheet,
      "liquid" to (!solidDose && formLiquid.containsMatchIn(text)),
      "powder" to (!solidDose && formPowder.containsMatchIn(text)))
  }
  if (formSupplement.containsMatchIn(text) && !detergent) {
    val capsule = formCapsules.containsMatchIn(text)
    val gummy = formGummies.containsMatchIn(text)
    val tablet = formTablets.containsMatchIn(text)
    // Softgels and capsules both belong to the capsule family. Don't infer
    // bottled liquid from an explicit capsule or softgel that contains oil.
    record("supplement", "capsule/softgel" to capsule, "gummy" to gummy,
      "tablet" to tablet,
      "liquid" to (!capsule && !gummy && !tablet && formLiquid.containsMatchIn(text)),
      "powder" to (!capsule && !gummy && !tablet && formPowder.containsMatchIn(text)))
  }
  if (formCleaning.containsMatchIn(text) && !detergent) {
    record("cleaning", "wipe" to formWipes.containsMatchIn(text),
      "spray" to formSpray.containsMatchIn(text))
  }
  return forms
}

private fun productFormConflict(a: Map<String, String>, b: Map<String, String>): String? {
  for ((domain, left) in a) {
    val right = b[domain] ?: continue
    if (left != right) return "product form conflict ($domain: $left vs $right)"
  }
  return null
}

private fun productFormConflict(a: IdentityFacts, b: IdentityFacts): String? =
  productFormConflict(a.productForms, b.productForms)

private fun productFormConflict(a: String, b: String): String? =
  productFormConflict(explicitProductForms(a), explicitProductForms(b))

private fun explicitProductVariantReason(ebay: EbayListing, product: AmazonProduct): String? =
  ebay.cachedVariantReason(product) { explicitProductVariantReasonUncached(ebay, product) }

private fun explicitProductVariantReasonUncached(ebay: EbayListing, product: AmazonProduct): String? {
  functionalComponentConflict(ebay.componentEvidence, product.title)?.let { return it }
  val a = ebay.identityFacts
  val b = product.identityFacts
  productFormConflict(a, b)?.let { return it }
  if (refrigeratorModelConflict(ebay.title, product.title)) return "explicit refrigerator filter model conflict"
  if (retailContentsConflict(ebay.title, product.title, ebay.size, product.size)) return "retail package contents conflict"
  supplySpecificationConflict(ebay, product)?.let { return it }
  val countedA = countedSetEvidence(ebay.title, ebay.size)
  val countedB = countedSetEvidence(product.title, product.size)
  if (countedA != null || countedB != null) {
    val innerA = countedA?.inside
    val innerB = countedB?.inside
    val leadPack = countedA?.kind == LEAD_REFILL_KIND || countedB?.kind == LEAD_REFILL_KIND
    if (leadPack) {
      // Only the identical complete retail pack is supported. Never divide
      // a lead refill multipack or use piece counts as sale quantities.
      if (countedA == null || countedB == null ||
          countedA.kind != LEAD_REFILL_KIND || countedB.kind != LEAD_REFILL_KIND ||
          countedA.conflict || countedB.conflict || innerA == null || innerB == null ||
          innerA != innerB || countedA.packages == null || countedA.packages != countedB.packages)
        return "lead refill retail pack identity unconfirmed"
      val total = innerA * countedA.packages
      if ((ebay.pieceCount != null && ebay.pieceCount != total) ||
          (product.pieceCount != null && product.pieceCount != total))
        return "lead refill total pieces conflict"
    } else if (countedA?.conflict == true || countedB?.conflict == true ||
        (innerA != null && product.pieceCount != null && innerA != product.pieceCount) ||
        (innerB != null && ebay.pieceCount != null && innerB != ebay.pieceCount))
      return "counted retail set contents conflict"
    // Summary evidence may be supplemented by full details, but no final
    // comparison (including low-confidence review) can monetize unverified
    // product contents or incompatible sellable package levels.
    if (ebay.detailed && (countedA == null || countedB == null || innerA == null ||
        innerB == null || innerA != innerB || countedA.kind != countedB.kind ||
        countedA.packages != ebay.quantityEvidence.count ||
        countedB.packages != product.quantityEvidence.count))
      return "counted retail set contents or outer package unverified"
  }
  apparelVariantReason(a.apparel, b.apparel)?.let { return it }
  val countA = ebay.quantityEvidence.count.takeIf { ebay.quantityEvidence.textConfirmed && !ebay.quantityEvidence.conflict }
  val countB = product.quantityEvidence.count.takeIf { product.quantityEvidence.textConfirmed && !product.quantityEvidence.conflict }
  val unitTitleA = unitAwareVariantMeasures(ebay.title, countA, a.titleMeasures)
  val unitTitleB = unitAwareVariantMeasures(product.title, countB, b.titleMeasures)
  // Overlap in only one size is unsafe for a heterogeneous lot. In
  // particular, two 9.6-cup containers plus two 4.7-cup containers cannot
  // be divided into two Amazon packs of identical 9.6-cup containers.
  if (countA != null && countA > 1) {
    fun multipleDistinct(values: Set<Double>): Boolean =
      values.any { x -> values.any { y -> !equivalentVariantMeasure(x, y) } }
    for (kind in listOf("capacity", "weight")) {
      val left = unitTitleA[kind].orEmpty()
      val right = unitTitleB[kind] ?: b.sizeMeasures[kind].orEmpty()
      val conversion = countB != null && countA > countB
      val mixedLeft = multipleDistinct(left)
      val mixedRight = multipleDistinct(right)
      if ((conversion && (mixedLeft || mixedRight)) ||
          ((mixedLeft || mixedRight) && left.isNotEmpty() && right.isNotEmpty() &&
            !matchingCapacitySets(left, right)))
        return "mixed unit measurement lot conflict"
    }
  }
  measurementConflictReason(unitTitleA, unitTitleB)?.let { return it }
  measurementConflictReason(unitAwareVariantMeasures(ebay.size, countA, a.sizeMeasures),
    unitAwareVariantMeasures(product.comparisonSize, countB, b.sizeMeasures))?.let { return it }
  val ebayMeasures = unitAwareVariantMeasures(ebay.title + " " + ebay.size, countA, a.combinedMeasures)
  measurementConflictReason(ebayMeasures,
    unitAwareVariantMeasures(product.title + " " + product.comparisonSize, countB, b.combinedMeasures))?.let { return it }
  if (product.measuredPackUnitSize != null) {
    val required = b.sizeMeasures.filterKeys { it == "weight" || it == "capacity" }
    val supplied = ebayMeasures.filterKeys { it == "weight" || it == "capacity" }
    // Allow a summary with no measure to reach details. A final result must
    // corroborate the exact per-unit dimension and amount, not the outer
    // pack total, or a similarly numbered measurement in another dimension.
    if ((ebay.detailed || supplied.isNotEmpty()) &&
        (required.keys != supplied.keys || required.any { (kind, values) ->
          !matchingCapacitySets(values, supplied[kind].orEmpty())
        })) return "measured pack per-unit size unverified or different"
  }
  val spfA = explicitSpf(ebay.title + " " + ebay.size) + ebay.sellerDetail.spf
  val spfB = explicitSpf(product.title + " " + product.size)
  if (spfA.isNotEmpty() && spfB.isNotEmpty() && spfA != spfB) return "SPF specification conflict"
  if (materialConflict(ebay.title, product.title, ebay.material, product.material)) return "material conflict"
  if (a.roles.isNotEmpty() && b.roles.isNotEmpty() && a.roles.intersect(b.roles).isEmpty())
    return "product type conflict"
  // A set of two differently sized rugs is one retail set, not two
  // interchangeable units. Require both titles to corroborate the set sizes.
  if (a.kind == "dimensioned set" || b.kind == "dimensioned set") {
    if (a.kind != b.kind || dimensionedSetSizes(ebay.title) != dimensionedSetSizes(product.title))
      return "dimensioned retail set conflict"
  }
  if (a.kind == "composite cartridge set" || b.kind == "composite cartridge set") {
    val colorsA = cartridgeComponentColors(ebay.title)
    val colorsB = cartridgeComponentColors(product.title)
    if (a.kind != b.kind || colorsA.size < 2 || colorsA != colorsB ||
        componentRetailLotAmbiguous(ebay.title) || componentRetailLotAmbiguous(product.title))
      return "cartridge set composition or outer quantity conflict"
  }
  if (a.kind != null && a.kind == b.kind) {
    val countA = a.contents
    val countB = b.contents
    if (countA.isNotEmpty() && countB.isNotEmpty() && countA != countB)
      return "retail package contents conflict"
  }
  return null
}

private fun packCount(title: String): Int? =
  resolveQuantityEvidence(title, emptyList()).count

// Only explicit count signals; never use stock available or arbitrary model numerals.
private val countWords = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4,
  "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
  "eleven" to 11, "twelve" to 12, "single" to 1, "twin" to 2, "double" to 2,
  "duo" to 2, "triple" to 3, "quadruple" to 4)
private const val QUANTITY_TOKEN = """[0-9]{1,3}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"""
private const val PACK_ALIAS = """single|twin|double|duo|triple|quadruple"""
private const val PHYSICAL_UNIT_NOUN = """units?|tubs?|tins?|jars?|bottles?|containers?|cans?|rolls?|bars?|(?:replacement\s+)?(?:water\s+)?filters?|(?:(?:ink|toner)\s+)?cartridges?|pens?|pencils?|markers?|toothbrush(?:es)?|brush\s+heads?|batter(?:y|ies)(?![\s‐‑–-]+powered\b)|golf\s+balls?|tennis\s+balls?|ea(?:ch)?"""
private val countPatterns = listOf(
  Regex("""\b($PACK_ALIAS)\s*[-‐‑– ]?\s*(?:packs?|pks?)\b""", RegexOption.IGNORE_CASE),
  Regex("""\b($QUANTITY_TOKEN)\s*[-‐‑– ]?\s*(?:packs?|counts?|ct|pks?)\b""", RegexOption.IGNORE_CASE),
  Regex("""\b(?:pack|lot|set|bundle|case|box)\s+of\s+($QUANTITY_TOKEN)\b""", RegexOption.IGNORE_CASE),
  Regex("""(?<![A-Za-z0-9./-])($QUANTITY_TOKEN)\s*(?:x\s+|×\s*)(?=[a-z])""", RegexOption.IGNORE_CASE),
  Regex("""(?<![A-Za-z0-9./-])($QUANTITY_TOKEN|single)\s+(?:$PHYSICAL_UNIT_NOUN)\b""", RegexOption.IGNORE_CASE)
)
// Explicit nested packs can have two separate quantity levels. Do not mistake
// "2 x twin pack" or "2 packs of 2" for just two individual items.
private val nestedCountPatterns = listOf(
  Regex("""\b($QUANTITY_TOKEN)\s*[x×]\s*($QUANTITY_TOKEN|$PACK_ALIAS)\s*[-‐‑– ]?\s*(?:packs?|pks?|counts?)\b""", RegexOption.IGNORE_CASE),
  Regex("""\b($QUANTITY_TOKEN)\s+($PACK_ALIAS)\s*[-‐‑– ]?\s*packs?\b""", RegexOption.IGNORE_CASE),
  Regex("""\b($QUANTITY_TOKEN)\s+(?:packs?|boxes|sets|cases)\s+of\s+($QUANTITY_TOKEN)\b""", RegexOption.IGNORE_CASE)
)
private fun ambiguousNestedCount(text: String): Boolean =
  nestedCountPatterns.any { regex -> regex.findAll(text).any { match ->
    (countToken(match.groupValues[1]) ?: 0) > 1 &&
      (countToken(match.groupValues[2]) ?: 0) > 1
  } }

private val mixedLot = Regex("""\b(?:assorted|assortment|variety|mixed|random|different|choose|selection|various|not identical)\b""",
  RegexOption.IGNORE_CASE)
private val joinedComponent = Regex(
  """\b([a-z][a-z0-9-]*)\s*(?:&|\+|/|\band\b)\s*([a-z][a-z0-9-]*)\b""",
  RegexOption.IGNORE_CASE)

// A lot count does not establish that all units share the listed barcode/model.
// An unverified joined product name can be a second model in the same listing.
private fun knownMixedOrUncertainLot(ebay: EbayListing): Boolean {
  val count = ebay.quantityEvidence.count ?: ebay.packQuantity ?: 1
  return ebay.quantityEvidence.conflict ||
    (count > 1 && (ebay.ambiguousLot || mixedLot.containsMatchIn(ebay.title)))
}

private fun unresolvedLotComponents(ebay: EbayListing, product: AmazonProduct): Boolean {
  val count = ebay.quantityEvidence.count ?: ebay.packQuantity ?: 1
  if (count < 2) return false
  if (knownMixedOrUncertainLot(ebay)) return true
  val productWords = product.identityFacts.neutralWords
  val nonIdentity = titleNoise + setOf("box", "boxed", "packaging", "ship", "shipped", "packs", "pack", "w", "wo", "without")
  return joinedComponent.findAll(ebay.identityFacts.neutral).any { joined ->
    val left = joined.groupValues[1].lowercase(Locale.US)
    val right = joined.groupValues[2].lowercase(Locale.US)
    // Ignore coordination of marketing terms, but require evidence for both named
    // components when a real product name or feature is joined with & / + / and.
    left !in nonIdentity && right !in nonIdentity &&
      (titleWords(left).any { it !in productWords } || titleWords(right).any { it !in productWords })
  }
}
private val batteryPoweredPrefix = Regex("""^batter(?:y|ies)[\s‐‑–-]+powered\b""",
  RegexOption.IGNORE_CASE)
private val leadingCount = Regex("""^\s*($QUANTITY_TOKEN)\s+(?=([a-z]+)\b)""", RegexOption.IGNORE_CASE)
private val notQuantity = setOf("in", "inch", "inches", "foot", "feet", "oz", "ounce",
  "ounces", "lb", "lbs", "gb", "tb", "mb", "mm", "cm", "ml", "liter", "litre",
  "w", "v", "volt", "volts", "amp", "amps", "year", "years", "day", "days",
  "speed", "channel", "channels", "way", "ways", "door", "doors", "piece",
  "pieces", "pcs", "gen", "generation", "series", "model", "size", "ply",
  "color", "colors", "hour", "hours", "gram", "grams", "g", "kg", "mg", "percent")
private fun countToken(s: String): Int? =
  (s.toIntOrNull() ?: countWords[s.lowercase(Locale.US)])?.takeIf { it in 1..999 }
private fun leadingQuantity(title: String): MatchResult? {
  val m = leadingCount.find(title) ?: return null
  return m.takeIf {
    val next = it.groupValues[2].lowercase(Locale.US)
    val count = countToken(it.groupValues[1]) ?: 0
    val cartridgeCode = next in setOf("cartridge", "cartridges") &&
      (count > 24 || (count > 1 && next == "cartridge"))
    // A power-source adjective (e.g. "100 Battery Powered Toothbrush")
    // cannot independently establish quantity. Explicit lot/pack wording can.
    val powerSource = batteryPoweredPrefix.containsMatchIn(title.substring(it.range.last + 1))
    !cartridgeCode && !powerSource &&
      !nonQuantityCompound.containsMatchIn(title.substring(it.range.last + 1)) &&
      next !in notQuantity && next in setOf("unit", "units", "tub", "tubs", "tin", "tins",
      "jar", "jars", "bottle", "bottles", "container", "containers", "can", "cans",
      "roll", "rolls", "bar", "bars", "filter", "filters", "cartridge", "cartridges",
      "pen", "pens", "pencil", "pencils", "marker", "markers", "toothbrush", "toothbrushes",
      "battery", "batteries", "each", "ea")
  }
}
// "1 dozen" is one retail package containing 12 physical units, not one unit.
// Parse the whole phrase before other count signals or leading numbers.
private val dozenPattern = Regex(
  """\b(?:(half(?:\s+a)?|1\s*/\s*2|a|$QUANTITY_TOKEN)[\s‐‑–-]+)?dozen(s)?\b""",
  RegexOption.IGNORE_CASE)
private val nestedDozenPattern = Regex(
  """\b(?:$QUANTITY_TOKEN)\s*(?:[x×]\s*|(?:packs?|boxes|sets|cases)\s+of\s+)(?:(?:$QUANTITY_TOKEN|half(?:\s+a)?|a|1\s*/\s*2)[\s‐‑–-]+)?dozens?\b""",
  RegexOption.IGNORE_CASE)
private val ambiguousDozenPrefix = Regex(
  """(?:\d[.,/]\d+|\b(?:several|many|few|some|multiple|couple(?:\s+of)?|\d{4,}))\s+dozens?\b""",
  RegexOption.IGNORE_CASE)

private fun physicalDozenCount(match: MatchResult): Int? {
  val prefix = match.groupValues[1].lowercase(Locale.US).replace(Regex("""\s+"""), "")
  return when {
    prefix.startsWith("half") || prefix == "1/2" -> 6
    prefix == "a" -> 12
    prefix.isEmpty() -> if (match.groupValues[2].isEmpty()) 12 else null
    else -> countToken(prefix)?.times(12)?.takeIf { it in 1..999 }
  }
}
private val explicitHalfDozen = Regex("""\b1\s*/\s*2[\s‐‑–-]+dozen\b""", RegexOption.IGNORE_CASE)
// A tennis listing may mix counts of cans and individual balls.
private val tennisBallPhrase = Regex("""\btennis\s+balls?\b""", RegexOption.IGNORE_CASE)
private val tennisContainerCount = Regex(
  """\b(?:$QUANTITY_TOKEN)\s+(?:(?:factory[- ]sealed|sealed|unopened|new)\s+)*(?:cans?|tubes?)\b|\b(?:cans?|tubes?)\s+of\s+(?:$QUANTITY_TOKEN)\b""",
  RegexOption.IGNORE_CASE)
private fun ambiguousQuantityText(text: String): Boolean =
  (tennisBallPhrase.containsMatchIn(text) && tennisContainerCount.containsMatchIn(text)) ||
    ambiguousNestedCount(text) || nestedDozenPattern.containsMatchIn(text) ||
    ambiguousDozenPrefix.containsMatchIn(explicitHalfDozen.replace(text, " ")) ||
    dozenPattern.findAll(text).any { physicalDozenCount(it) == null }

private val nonQuantityNumberPrefix = Regex(
  """\b(?:size|waist|length|width|height|diameter|capacity|model|series|sku|mpn|part(?:\s+number)?|fits|up\s+to|measures?)\s*[:#=-]?\s*$""",
  RegexOption.IGNORE_CASE)
private val nonQuantityCompound = Regex(
  """^\s*(?:(?:bottle|can)\s+openers?|(?:pen|pencil|marker|toothbrush|battery|cartridge|filter|container|bottle|can|roll)\s+(?:holders?|chargers?|cases?|lids?|caps?|wrenches?|racks?|organizers?|dispensers?|trays?)|(?:golf|tennis)\s+balls?\s+(?:markers?|machines?|holders?))\b""",
  RegexOption.IGNORE_CASE)
private val quantityMeasurementSuffix = Regex(
  """^\s*(?:["″“”'′]|\.\d|/\s*\d|[-‐‑–]\s*\d|[x×]\s*\d|[-‐‑–]?\s*(?:inches?|in|mm|cm|ft|feet|foot|oz|ml|kg|lbs?|grams?|gallons?|quarts?|cups?|gb|tb|mb)\b)""",
  RegexOption.IGNORE_CASE)
private fun countFromPattern(pattern: Regex, match: MatchResult, text: String): Int? {
  val count = countToken(match.groupValues[1]) ?: return null
  // Check immediately after the captured number, even in a "set of" phrase.
  val numberEnd = match.groups[1]?.range?.last ?: return null
  if (quantityMeasurementSuffix.containsMatchIn(text.substring(numberEnd + 1))) return null
  val preceding = text.substring(0, match.range.first).takeLast(60)
  // A labeled dimension/model number is never a sale count. "Pack of 42"
  // starts its own count phrase; the preceding cue is not part of that phrase.
  if (nonQuantityNumberPrefix.containsMatchIn(preceding)) return null
  // "400 ct sateen duvet cover" denotes thread count, not 400 sale units.
  // Keep actual pack/lot language and count wording for non-bedding goods.
  if (pattern == countPatterns[1] && count >= 100 &&
      Regex("""\b(?:ct|counts?)\b""", RegexOption.IGNORE_CASE).containsMatchIn(match.value) &&
      Regex("""\b(?:duvets?|bed\s*sheets?|pillowcases?|bedding|sateen|percale|thread[- ]count)\b""",
        RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
  if (pattern == countPatterns.last()) {
    val noun = match.value.substring(match.groupValues[1].length).trim().lowercase(Locale.US)
    val compound = noun + text.substring(match.range.last + 1).take(40)
    if (nonQuantityCompound.containsMatchIn(compound)) return null
    // E.g. Canon 275 ink cartridge, HP 67 cartridges. Use explicit "pack",
    // "count" or "lot of" for larger cartridge lots rather than bare codes.
    if (noun.endsWith("cartridge") || noun.endsWith("cartridges")) {
      if (count > 24 || (count > 1 && !noun.endsWith("cartridges"))) return null
    }
  }
  return count
}
private fun explicitCounts(title: String, includeLeading: Boolean = true): Set<Int> =
  explicitCountsCache.get(title to includeLeading) { explicitCountsUncached(title, includeLeading) }

private fun explicitCountsUncached(title: String, includeLeading: Boolean): Set<Int> {
  val values = dozenPattern.findAll(title).mapNotNull { physicalDozenCount(it) }.toMutableSet()
  val withoutDozens = dozenPattern.replace(title, " ")
  values.addAll(countPatterns.flatMap { pattern ->
    pattern.findAll(withoutDozens).mapNotNull { countFromPattern(pattern, it, withoutDozens) }.toList()
  })
  // After removing complete dozen phrases, an independent leading quantity
  // may still corroborate or contradict the physical count.
  if (includeLeading) {
    leadingQuantity(withoutDozens)?.let { countToken(it.groupValues[1])?.let { count -> values.add(count) } }
  }
  return values
}
private fun resolveQuantityEvidence(title: String, structured: List<Int>,
  size: String = ""): QuantityEvidence {
  retailContentsQuantity(title, structured, size)?.let { return it }
  if (compositeCartridge(title)) return compositeCartridgeQuantity(title, structured, size)
  if (componentPackageRisk(title))
    return QuantityEvidence(null, componentRetailLotAmbiguous(title))
  if (ambiguousQuantityText(title) || ambiguousQuantityText(size))
    return QuantityEvidence(null, true)
  val named = explicitCounts(title) + explicitCounts(size, includeLeading = false)
  val fields = structured.filter { it in 1..999 }.toSet()
  val multi = (named + fields).filter { it > 1 }.toSet()
  // The title/size may explicitly say one unit. Never override that with a
  // larger structured value. A structured 1 alone may mean one outer pack.
  if (named.size > 1 || multi.size > 1 ||
      (1 in named && fields.any { it > 1 }) || structured.any { it > 999 })
    return QuantityEvidence(null, true)
  val count = multi.singleOrNull() ?: (named + fields).singleOrNull()
  return QuantityEvidence(count, textConfirmed = count != null && count in named)
}

// Amazon size variants commonly distinguish the pieces inside a retail
// package from the number of packages, e.g. "4 Count (Pack of 1)".
// Resolve only this explicit nested syntax where one factor is one. Never
// apply it to eBay, or to unrelated contradictory single/multi-unit claims.
private val amazonRetailCount = Regex(
  """\b($QUANTITY_TOKEN)\s*[-‐‑– ]?\s*(?:counts?|ct|packs?|pks?)\s*\(\s*pack\s+of\s+($QUANTITY_TOKEN)\s*\)""",
  RegexOption.IGNORE_CASE)
// Keep the primary syntax and recognize the reversed, explicit retail-count
// form too. Never multiply two non-single levels or drop a component noun.
private val amazonRetailCountReversed = Regex(
  """\bpack\s+of\s+($QUANTITY_TOKEN)\s*\(\s*($QUANTITY_TOKEN)\s*[-‐‑– ]?\s*(?:counts?|ct)\s*\)""",
  RegexOption.IGNORE_CASE)
private val amazonRetailCountOuter = Regex(
  """\b($QUANTITY_TOKEN)\s*[-‐‑– ]?\s*(?:packs?|pks?)\s*\(\s*($QUANTITY_TOKEN)\s*[-‐‑– ]?\s*(?:counts?|ct)\s*\)""",
  RegexOption.IGNORE_CASE)
private val amazonCountFormats = listOf(amazonRetailCount, amazonRetailCountReversed, amazonRetailCountOuter)
private fun amazonRetailCountAmbiguous(text: String): Boolean =
  amazonCountFormats.any { pattern -> pattern.findAll(text).any {
    val inside = countToken(it.groupValues[1])
    val packages = countToken(it.groupValues[2])
    inside == null || packages == null || (inside > 1 && packages > 1)
  } }
private fun normalizedAmazonCountText(text: String): String =
  amazonCountFormats.fold(text) { current, pattern ->
    pattern.replace(current) {
      val inside = countToken(it.groupValues[1])
      val packages = countToken(it.groupValues[2])
      if (inside != null && packages != null && (inside == 1 || packages == 1))
        "${maxOf(inside, packages)} count" else it.value
    }
  }
// Some measured products describe the entire retail pack's net contents in
// size while the title says how much EACH jar/bottle contains. One outer
// package is not one physical unit. Recover only explicit, corroborated
// measured multipacks; never multiply nested unknown counts or doses.
private data class MeasuredOuterPack(val count: Int, val unitSize: String)
private val measuredSingleOuter = Regex(
  """^\s*\(\s*pack\s+of\s+(?:1|one)\s*\)\s*$""", RegexOption.IGNORE_CASE)
private val measuredTitlePack = Regex(
  """\b($QUANTITY_TOKEN|$PACK_ALIAS)\s*[-‐‑– ]?\s*(?:packs?|pks?)\b|\bpack\s+of\s+($QUANTITY_TOKEN)\b""",
  RegexOption.IGNORE_CASE)
private val measuredUnsafePack = Regex(
  """\b(?:bundles?|kits?|samplers?|samples?|assorted|variety|mixed|different|refills?\s+and|bonus|free\s+(?:gift|item)|servings?|doses?|capsules?|tablets?|gummies|sachets?|wipes?|strips?)\b""",
  RegexOption.IGNORE_CASE)
private val measuredHairStyling = Regex(
  """\bhair\s+styling\s+(?:putty|pomade|clay|paste|wax)\b""", RegexOption.IGNORE_CASE)
private val measuredWeightOz = Regex("""^(?:oz|ounces?)$""", RegexOption.IGNORE_CASE)
private val measuredFluidOz = Regex("""^(?:fl\.?\s*oz|fluid\s+ounces?)$""", RegexOption.IGNORE_CASE)
private fun measuredAmazonOuterPack(title: String, size: String): MeasuredOuterPack? {
  if (!size.contains("pack", ignoreCase = true)) return null
  val cleanSize = normalizedMeasurementText(size).trim()
  val aggregate = variantMeasurement.find(cleanSize) ?: return null
  if (aggregate.range.first != 0 ||
      !measuredSingleOuter.matches(cleanSize.substring(aggregate.range.last + 1))) return null
  if (retailContentsEvidence(title, size) != null || componentPackageRisk(title) ||
      compositeCartridge(title) || choiceListing(title) || mixedLot.containsMatchIn(title) ||
      measuredUnsafePack.containsMatchIn(title) || ambiguousQuantityText(title) ||
      amazonRetailCountAmbiguous(title) || amazonRetailCountAmbiguous(size)) return null
  val count = explicitCounts(title).singleOrNull()?.takeIf { it in 2..24 } ?: return null
  val named = measuredTitlePack.findAll(title).mapNotNull {
    countToken(it.groupValues[1].ifBlank { it.groupValues[2] })
  }.toSet()
  if (named != setOf(count)) return null
  val cleanTitle = normalizedMeasurementText(title)
  val each = variantMeasurement.findAll(cleanTitle).singleOrNull() ?: return null
  if (!statedEachMeasure.containsMatchIn(cleanTitle.substring(each.range.last + 1))) return null
  val per = variantMeasure(each.groupValues[1], each.groupValues[2]) ?: return null
  if (per.kind !in setOf("weight", "capacity")) return null
  val total = variantMeasure(aggregate.groupValues[1], aggregate.groupValues[2]) ?: return null
  // Exact aggregate arithmetic, not a loose size similarity heuristic.
  val sameDimensionTotal = per.kind == total.kind &&
    kotlin.math.abs(total.value - per.value * count) <= total.value * 0.0001 + 0.000001
  // A narrow catalog-label correction for explicitly measured hair styling
  // solids/pastes: the literal ounce numbers corroborate the number of jars.
  // This is NOT a mass/volume conversion. Use only the title's actual unit
  // and amount for eBay matching; never equate fluid ounces with ounces.
  val hairOunceLabel = measuredHairStyling.containsMatchIn(title) &&
    measuredWeightOz.matches(each.groupValues[2]) && measuredFluidOz.matches(aggregate.groupValues[2]) &&
    kotlin.math.abs((variantNumber(aggregate.groupValues[1]) ?: return null) -
      (variantNumber(each.groupValues[1]) ?: return null) * count) <= 0.000001
  if (!sameDimensionTotal && !hairOunceLabel) return null
  return MeasuredOuterPack(count, each.value)
}
private fun resolveAmazonQuantityEvidence(title: String, structured: List<Int>,
  size: String = ""): QuantityEvidence {
  retailContentsQuantity(title, structured, size)?.let { return it }
  if (compositeCartridge(title)) return compositeCartridgeQuantity(title, structured, size)
  if (amazonRetailCountAmbiguous(title) || amazonRetailCountAmbiguous(size))
    return QuantityEvidence(null, true)
  measuredAmazonOuterPack(title, size)?.let { evidence ->
    if (structured.any { it != 1 && it != evidence.count }) return QuantityEvidence(null, true)
    return QuantityEvidence(evidence.count, textConfirmed = true)
  }
  return resolveQuantityEvidence(normalizedAmazonCountText(title), structured,
    normalizedAmazonCountText(size))
}

private val soldQuantityPrefix = Regex(
  """\b(?:you\s+(?:will\s+)?receive|(?:this|the)\s+(?:listing|lot|sale)\s+(?:is\s+for|includes?|contains?)|(?:package|lot)\s+(?:includes?|contains?)|quantity\s+included)\s*[:=-]?\s*""",
  RegexOption.IGNORE_CASE)

// A description can mention another pack size or a printer model. Only an
// explicit statement of what the buyer receives supplies quantity evidence.
private val descriptionLotStatement = Regex(
  """(?:^|[\n.!?]\s*|\bdescription\s*:\s*)\s*(?:this\s+is\s+a\s+)?((?:lot|pack|bundle|set|case|box)\s+of\s+(?:$QUANTITY_TOKEN)\b[^\n.!?;]{0,100})""",
  RegexOption.IGNORE_CASE)
private val descriptionCountChoice = Regex(
  """\b(?:lot|pack|bundle|set)\s+of\s+(?:$QUANTITY_TOKEN)\s*(?:[-–—]|to\s+|or\s+|/|and\s+)(?:$QUANTITY_TOKEN)\b""",
  RegexOption.IGNORE_CASE)
private val explicitMixedDescription = Regex(
  """\b(?:mixed\s+lots?|assorted\s+(?:shades?|colors?|colours?|scents?|sizes?|flavou?rs?|models?)|different\s+(?:shades?|colors?|colours?|scents?|sizes?|flavou?rs?|models?)|not\s+identical)\b""",
  RegexOption.IGNORE_CASE)
private val sellerBoxClaim = Regex(
  """\b(?:each\s+(?:item|unit|bottle|jar|tube)?\s*(?:is\s+)?(?:factory[- ]?)?sealed\s+(?:in\s+)?(?:its\s+own\s+)?original\s+(?:retail\s+)?(?:box|packaging)|(?:individually|separately)\s+(?:factory[- ]?)?sealed\s+in\s+(?:their\s+)?(?:original|retail)\s+(?:boxes|packaging)|sealed[, ]+in\s+(?:their\s+)?original\s+(?:retail\s+)?boxes|all\s+(?:$QUANTITY_TOKEN\s+)?(?:are\s+)?(?:factory[- ]?)?sealed\s+in\s+(?:their\s+)?original\s+boxes)\b""",
  RegexOption.IGNORE_CASE)
private val sellerBoxDisqualifier = Regex(
  """\b(?:unsealed|opened|open[- ]box|used|tester|sample\s+size|travel\s+size|refill\s+only|repackaged|not\s+(?:factory[- ]?)?sealed|no\s+(?:original\s+)?boxes?|without\s+(?:original\s+)?(?:box|packaging)|expired|only\s+(?:one|1|two|2)\s+(?:item|unit|bottle|box)s?)\b""",
  RegexOption.IGNORE_CASE)
private val perUnitStatement = Regex(
  """\b(?:each|per\s+(?:unit|bottle|jar|tube|item))\b""", RegexOption.IGNORE_CASE)
private val spfForward = Regex("""\bspf\s*([1-9][0-9]{0,2})(\+)?(?![0-9])""", RegexOption.IGNORE_CASE)
private val spfReverse = Regex("""\b([1-9][0-9]{0,2})(\+)?\s+spf\b""", RegexOption.IGNORE_CASE)
private fun explicitSpf(text: String): Set<String> =
  (spfForward.findAll(text) + spfReverse.findAll(text)).map { it.groupValues[1] + it.groupValues[2] }.toSet()

private fun soldDescriptionCounts(description: String): Pair<Set<Int>, Boolean> {
  val found = mutableSetOf<Int>()
  var ambiguous = descriptionCountChoice.containsMatchIn(description)
  for (m in descriptionLotStatement.findAll(description)) {
    val clause = m.groupValues[1]
    if (ambiguousQuantityText(clause)) ambiguous = true
    val explicit = explicitCountsUncached(clause, includeLeading = false)
    found.addAll(explicit)
  }
  for (marker in soldQuantityPrefix.findAll(description)) {
    val tail = description.substring(marker.range.last + 1).trimStart().take(100)
      .substringBefore(';').substringBefore('\n')
    if (ambiguousQuantityText(tail)) ambiguous = true
    for (pattern in countPatterns) {
      val match = pattern.find(tail)?.takeIf { it.range.first == 0 } ?: continue
      countFromPattern(pattern, match, tail)?.let { found.add(it) }
    }
    dozenPattern.find(tail)?.takeIf { it.range.first == 0 }?.let {
      physicalDozenCount(it)?.let { count -> found.add(count) }
    }
  }
  return found to ambiguous
}

private fun parseListingDetailEvidence(fullDescription: String): ListingDetailEvidence {
  if (fullDescription.isBlank()) return ListingDetailEvidence()
  val (counts, ambiguous) = soldDescriptionCounts(fullDescription)
  val lot = counts.singleOrNull()?.takeUnless { ambiguous }
  val capacities = explicitVariantMeasures(fullDescription)["capacity"].orEmpty()
  // Seller wording is corroboration, not authentication. Require an actual
  // sale count, per-unit measurement, and explicit individual retail packaging.
  val boxed = lot != null && lot > 1 && perUnitStatement.containsMatchIn(fullDescription) &&
    capacities.isNotEmpty() && sellerBoxClaim.containsMatchIn(fullDescription) &&
    !sellerBoxDisqualifier.containsMatchIn(fullDescription) && !mixedLot.containsMatchIn(fullDescription) &&
    !explicitMixedDescription.containsMatchIn(fullDescription)
  return ListingDetailEvidence(true, lot, boxed, capacities, explicitSpf(fullDescription))
}

private fun resolveEbayQuantityEvidence(title: String, structured: List<Int>,
  size: String = "", description: String = ""): QuantityEvidence {
  retailContentsQuantity(title, structured, size, description)?.let { return it }
  if (compositeCartridge(title)) return compositeCartridgeQuantity(title, structured, size, description)
  if (componentPackageRisk(title))
    return QuantityEvidence(null, componentRetailLotAmbiguous(title))
  if (ambiguousQuantityText(title) || ambiguousQuantityText(size))
    return QuantityEvidence(null, true)
  val (describedCounts, describedConflict) = soldDescriptionCounts(description)
  if (describedConflict) return QuantityEvidence(null, true)
  val named = explicitCounts(title, includeLeading = false) + describedCounts
  val fields = (structured + explicitCounts(size, includeLeading = false)).filter { it in 1..999 }.toSet()
  val multipleFields = fields.filter { it > 1 }.toSet()
  if (named.size > 1 || multipleFields.size > 1 || structured.any { it > 999 })
    return QuantityEvidence(null, true)
  val count = named.singleOrNull()
  // Even explicit one-item wording wins over a larger untrustworthy field:
  // flag the disagreement, rather than assuming five units at one-unit price.
  if (count != null && multipleFields.any { it != count })
    return QuantityEvidence(null, true)
  if (count != null) return QuantityEvidence(count, textConfirmed = true)
  // A structured-only multi-count can be a stock/variation/measurement value.
  // It is not adequate evidence of a sale lot; reserve review for real wording.
  return QuantityEvidence(if (multipleFields.isEmpty() && 1 in fields) 1 else null)
}

private fun mergeQuantityEvidence(a: QuantityEvidence, b: QuantityEvidence): QuantityEvidence {
  if (a.conflict || b.conflict) return QuantityEvidence(null, true)
  if (a.count != null && b.count != null && a.count != b.count) {
    // One structured package can contain an explicitly stated multi-unit lot.
    if (a.count == 1 && !a.textConfirmed && b.textConfirmed) return b
    if (b.count == 1 && !b.textConfirmed && a.textConfirmed) return a
    return QuantityEvidence(null, true)
  }
  val count = b.count ?: a.count
  return QuantityEvidence(count, textConfirmed =
    (a.count == count && a.textConfirmed) || (b.count == count && b.textConfirmed))
}
private fun stripQuantity(title: String, removeLeading: Boolean = true): String {
  var cleaned = dozenPattern.replace(title, " ")
  // Preserve product nouns (e.g. "golf balls" in "12 golf balls") as
  // identity evidence even when removing their explicit numerical quantity.
  for (pattern in countPatterns.dropLast(1)) {
    val input = cleaned
    cleaned = pattern.replace(input) { match ->
      if (countFromPattern(pattern, match, input) == null) match.value else " "
    }
  }
  val bareInput = cleaned
  cleaned = countPatterns.last().replace(bareInput) { match ->
    if (countFromPattern(countPatterns.last(), match, bareInput) == null) match.value
    else match.value.substring(match.groupValues[1].length).trim()
      .takeUnless { it.lowercase(Locale.US) in setOf("ea", "each", "unit", "units") }.orEmpty()
  }
  if (removeLeading) leadingQuantity(cleaned)?.let { cleaned = cleaned.removeRange(it.range) }
  return cleaned.replace(Regex("""\(\s*\)"""), " ")
    .replace(Regex("""\s+"""), " ").trim(' ', '-', ',', ':', '(', ')')
}
private fun AmazonProduct.quantityPlanTitleCount(): Int? =
  if (retailContentsEvidence(title) != null) resolveAmazonQuantityEvidence(title, emptyList()).let {
    it.count.takeIf { _ -> !it.conflict && it.textConfirmed }
  }
  else if (componentPackageRisk(title)) null
  else if (amazonRetailCountAmbiguous(title) || ambiguousQuantityText(title)) null
  else explicitCounts(normalizedAmazonCountText(title)).singleOrNull()

// A catalog "1" often means one retail box. Repacking lots needs a physical
// count in the Amazon title or size, not just item_package_quantity=1.
// Use the same Amazon-only nesting rule as the initial catalog parser.
private fun AmazonProduct.explicitPhysicalPackCount(): Int? = physicalPackCount

private val quantityNoise = setOf("pack", "packs", "lot", "lots", "count", "ct", "pk", "set", "sets", "bulk", "bundle")
private fun quantityWords(title: String): Set<String> =
  meaningfulTitle(stripQuantity(title)).filterNot { it in quantityNoise }.toSet()
private fun measurementTokens(title: String): Set<String> =
  Regex("""\b([0-9]+(?:\.[0-9]+)?)\s*(oz|ounces?|ml|g|grams?|kg|mg|lb|lbs|mm|cm|inches?|gb|tb)\b""",
    RegexOption.IGNORE_CASE).findAll(title).map {
      val unit = when (val u = it.groupValues[2].lowercase(Locale.US)) {
        "ounce", "ounces" -> "oz"
        "gram", "grams" -> "g"
        "lbs" -> "lb"
        "inches" -> "inch"
        else -> u
      }
      (it.groupValues[1].toDoubleOrNull()?.toString() ?: it.groupValues[1]) + unit
    }.toSet()

// A product mentioned after "for", "fits" or "compatible with" may be the
// host, not the item being sold. A seller can also copy the host's UPC/MPN.
// Keep genuine accessory-to-accessory matches possible; reject known role
// differences before identifier or profit-based matching.
private val compatibilityClause = Regex(
  """\b(?:compatible\s+with|designed\s+for|made\s+for|fits|works\s+with|for\s+use\s+with|replacement\s+for|for)\b""",
  RegexOption.IGNORE_CASE)
private val ordinaryForClause = Regex(
  """^\s*(?:men|women|kids|children|boys|girls|adults|bab(?:y|ies)|toddlers|dogs|cats|school|office|home|travel|everyday|outdoor|indoor)\b""",
  RegexOption.IGNORE_CASE)
private val genericCaseRole = Regex("""\b(?:case|cover)\s*\z""", RegexOption.IGNORE_CASE)
private val genericMountRole = Regex("""\b(?:stand|mount|holder)\s*\z""", RegexOption.IGNORE_CASE)
private val supplementaryClause = Regex(
  """\b(?:with|including|includes?|comes\s+with)\b|\bw\s*/|\s+\+\s+""",
  RegexOption.IGNORE_CASE)
private val offeredAccessoryPatterns = listOf(
  "dock" to """\b(?:docks?|docking\s+stations?|charging\s+(?:stations?|bases?|cradles?)|charging\s+docks?|cradles?)\b""",
  "charger" to """\b(?:chargers?|charging\s+adapters?|power\s+adapters?)\b""",
  "receiver" to """\b(?:receivers?|dongles?|usb\s+receivers?)\b""",
  "cable" to """\b(?:cables?|power\s+cords?|charging\s+cords?)\b(?![-\s]+knit)""",
  "adapter" to """\b(?:adapters?|adaptors?|converters?)\b""",
  "mouse-pad" to """\b(?:mouse\s*pads?|mouse\s*mats?)\b""",
  "mouse-feet" to """\b(?:mouse\s+(?:feet|skates|glides)|replacement\s+(?:feet|skates|glides))\b""",
  "keycap" to """\bkey\s*caps?\b""",
  "battery" to """\b(?:batter(?:y|ies)\s+packs?|replacement\s+batter(?:y|ies)|batter(?:y|ies))\b(?![-\s]+(?:powered|operated|life|indicator))""",
  "screen-protector" to """\b(?:screen\s+protectors?|tempered\s+glass\s+protectors?)\b""",
  "protective-case" to """\b(?:(?:protective|carrying|travel|storage|phone|tablet|silicone|hard|soft|keyboard)\s+cases?|(?:protective|dust|replacement|phone)\s+covers?|sleeves?|pouches?)\b""",
  "mount" to """\b(?:(?:desk|wall|monitor|tablet|phone|camera|adjustable)\s+(?:stands?|mounts?|holders?)|mounting\s+brackets?)\b""",
  "replacement-part" to """\b(?:replacement\s+parts?|repair\s+kits?|spare\s+parts?)\b""",
  "replacement-filter" to """\b(?:replacement\s+filters?|filter\s+cartridges?)\b""",
  "printer-cartridge" to """\b(?:(?:ink|toner)\s+cartridges?|toner\s+refills?)\b""",
  "refill" to """\b(?:refills?|replacement\s+refills?)\b""",
  "cleaning-pad" to """\b(?:(?:sweeping|mopping|cleaning|refill|wet|dry)\s+(?:pads?|cloths?))\b""",
  "brush-head" to """\b(?:replacement\s+brush\s+heads?|brush\s+heads?)\b"""
).map { (role, pattern) -> role to Regex(pattern, RegexOption.IGNORE_CASE) }

internal data class OfferedIdentity(val roles: Set<String>, val offered: String, val reference: String) {
  val offeredBrands by lazy { titleBrandPhrases(offered) }
  val referenceBrands by lazy { titleBrandPhrases(reference) }
  val offeredCodes by lazy { modelCodes(offered) }
  val referenceCodes by lazy { modelCodes(reference) }
}
private fun offeredIdentity(title: String): OfferedIdentity {
  val text = stripQuantity(cleanCatalogTitle(title))
  val compatibility = compatibilityClause.findAll(text).firstOrNull { marker ->
    !marker.value.equals("for", true) ||
      !ordinaryForClause.containsMatchIn(text.substring(marker.range.last + 1))
  }
  val extras = supplementaryClause.find(text)
  val compatibilityFirst = compatibility != null &&
    (extras == null || compatibility.range.first <= extras.range.first)
  val offered = when {
    compatibilityFirst -> text.substring(0, compatibility!!.range.first).trim()
    extras != null -> text.substring(0, extras.range.first).trim()
    else -> text
  }
  val reference = if (compatibilityFirst)
    text.substring(compatibility!!.range.last + 1).trim() else ""
  // "For Logitech ... Dock" puts the host before the item name. When the
  // compatibility phrase is leading, examine the full title for accessory
  // nouns; still do not take the host brand/model as the offered identity.
  val roleText = if (offered.isBlank() && compatibilityFirst) text else offered
  val roles = offeredAccessoryPatterns.filter { (_, pattern) -> pattern.containsMatchIn(roleText) }
    .map { it.first }.toMutableSet()
  val roleWords = titleWords(roleText)
  if ("swiffer" in roleWords && roleWords.any { it in setOf("pad", "pads", "cloth", "cloths") })
    roles.add("cleaning-pad")
  if (roles.contains("charger")) roles.remove("adapter") // power adapter ≈ charger, not a bare adapter
  // A generic "case of 12" is packaging; "case for Logitech" is an accessory.
  // Plain "stand mixer" and "cover girl" are not accessory indicators.
  if (compatibilityFirst) {
    if (genericCaseRole.containsMatchIn(roleText)) roles.add("protective-case")
    if (genericMountRole.containsMatchIn(roleText)) roles.add("mount")
  }
  return OfferedIdentity(roles, offered, reference)
}

private fun hostOnlyReference(source: OfferedIdentity, host: IdentityFacts): Boolean {
  if (source.reference.isBlank()) return false
  val hostCodes = host.neutralCodes
  val refMentionsBrand = host.brandKey.isNotBlank() && host.brandKey in source.referenceBrands
  val offeredMentionsBrand = host.brandKey.isNotBlank() && host.brandKey in source.offeredBrands
  val refMentionsModel = source.referenceCodes.intersect(hostCodes).isNotEmpty()
  val offeredMentionsModel = source.offeredCodes.intersect(hostCodes).isNotEmpty()
  // Ordinary audience/usage phrases ("for men", "for school") do not name
  // the opposing product's brand or model, and must not be blanket-rejected.
  return (refMentionsBrand || refMentionsModel) && !offeredMentionsBrand && !offeredMentionsModel
}

private fun accessoryHostConflict(ebay: EbayListing, product: AmazonProduct): Boolean {
  val a = ebay.identityFacts.offered
  val b = product.identityFacts.offered
  if (a.roles.isNotEmpty() || b.roles.isNotEmpty())
    return a.roles.intersect(b.roles).isEmpty()
  return hostOnlyReference(a, product.identityFacts) ||
    hostOnlyReference(b, ebay.identityFacts)
}

private fun manufacturerIdentityConflict(ebay: EbayListing, product: AmazonProduct): Boolean {
  if (explicitAftermarketWording.containsMatchIn(ebay.title) ||
      explicitAftermarketWording.containsMatchIn(product.title)) return true
  if (product.identityFacts.brandKey.isBlank()) return false
  val offered = ebay.identityFacts.offered
  val refsBrand = offered.reference.isNotBlank() && product.identityFacts.brandKey in offered.referenceBrands
  val offeredBrand = product.identityFacts.brandKey in offered.offeredBrands
  // A model number appearing before "for Brother" is not evidence of brand.
  // This is particularly important for cartridges, filters and other refills.
  if (refsBrand && !offeredBrand) return true
  if (genuineManufacturerWording.containsMatchIn(product.title) && !offeredBrand) {
    // Require independent evidence for OEM catalog items. A single exact GTIN
    // plus the declared manufacturer can corroborate a brief seller title,
    // but an explicitly referenced host brand above is always a rejection.
    val sameBrand = ebay.identityFacts.brandKey == product.identityFacts.brandKey
    val sharedBarcode = ebay.identifiers.intersect(product.identityFacts.idKeys).isNotEmpty()
    if (!sameBrand || !sharedBarcode) return true
  }
  return false
}

private fun explicitSaleCountConflict(listing: EbayListing, expected: Int? = listing.quantityEvidence.count): Boolean =
  if (expected == listing.quantityEvidence.count) listing.saleCountConflict
  else explicitSaleCountConflictUncached(listing, expected)
private fun explicitSaleCountConflictUncached(listing: EbayListing, expected: Int?): Boolean {
  if (listing.quantityEvidence.conflict) return true
  retailContentsQuantity(listing.title, emptyList(), listing.size)?.let {
    return it.conflict || (expected != null && it.count != expected)
  }
  if (ambiguousQuantityText(listing.title)) return true
  if ((listing.identityFacts.kind != null)) return componentRetailLotAmbiguous(listing.title)
  val counts = explicitCounts(listing.title, includeLeading = false)
  return counts.size > 1 || (expected != null && counts.any { it != expected })
}

private fun accessoryOrBundle(title: String): Set<String> {
  val words = titleWords(title)
  return words.intersect(setOf("replacement", "compatible", "accessory", "adapter",
    "cover", "case", "bundle", "lot", "refill", "parts", "shell"))
}

private fun pieceCountFromTitle(title: String): Int? =
  Regex("\\b([0-9][0-9,]{0,6})\\s*[- ]?\\s*(?:pieces?|pcs)\\b", RegexOption.IGNORE_CASE)
    .find(title)?.groupValues?.getOrNull(1)?.let { positiveInteger(it) }

// Check the independent listing title, not just copied seller item specifics.
// Accept brand spelling split across adjacent words (e.g. Taylor Made).
private fun brandSpelling(value: String): String =
  java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "")
private fun canonicalBrandKey(value: String): String = when (val key = knownValue(brandSpelling(value))) {
  "nestlecoffeemate" -> "coffeemate"
  "philipssonicare" -> "sonicare"
  else -> key
}
private val brandTokenPattern = Regex("[a-z0-9]+")
private fun titleBrandPhrases(title: String): Set<String> {
  val tokens = brandTokenPattern.findAll(brandSpelling(title).lowercase(Locale.US)).map { it.value }.toList()
  val phrases = mutableSetOf<String>()
  for (start in tokens.indices) {
    val phrase = StringBuilder()
    for (end in start until minOf(start + 5, tokens.size)) {
      phrase.append(tokens[end])
      phrases.add(phrase.toString())
      when (phrase.toString()) {
        "nestlecoffeemate" -> phrases.add("coffeemate")
        "philipssonicare" -> phrases.add("sonicare")
      }
    }
  }
  return phrases
}
private fun titleNamesBrand(title: String, brand: String): Boolean =
  canonicalBrandKey(brand).let { it.isNotBlank() && it in titleBrandPhrases(title) }

// Immutable evidence; lazies are synchronized because supply/price lanes can
// share catalog objects. No price, shipping, or live availability is cached.
// Full eBay details create a new listing object and therefore fresh evidence.
internal class IdentityFacts(val title: String, val brand: String, val model: String,
  models: List<String>, identifiers: List<String>, val size: String) {
  val brandKey by lazy { canonicalBrandKey(brand) }
  val brandWords by lazy { titleWords(brand) }
  val normalizedModel by lazy { modelValue(model) }
  val modelKeys by lazy { (models + model).map { modelValue(it) }.filter { it.isNotBlank() }.toSet() }
  val idKeys by lazy { identifiers.toSet() }
  val words by lazy { titleWords(title) }
  val meaningful by lazy { meaningfulTitle(title) }
  val neutral by lazy { stripQuantity(title) }
  val neutralWords by lazy { titleWords(neutral) }
  val quantityWords by lazy { meaningfulTitle(neutral).filterNot { it in quantityNoise }.toSet() }
  val codes by lazy { modelCodes(title) }
  val neutralCodes by lazy { modelCodes(neutral) }
  val normalizedCodes by lazy { codes.map { modelValue(it) }.toSet() }
  val brandPhrases by lazy { titleBrandPhrases(title) }
  val offered by lazy { offeredIdentity(title) }
  val measurements by lazy { measurementTokens(title) }
  val titleMeasures by lazy { explicitVariantMeasures(title) }
  val sizeMeasures by lazy { explicitVariantMeasures(size) }
  val combinedMeasures by lazy { explicitVariantMeasures(title + " " + size) }
  val apparel by lazy { apparelEvidence(title, size) }
  val roles by lazy { productRoles(title) }
  val productForms by lazy { explicitProductForms(title, size) }
  val kind by lazy { componentKind(title) }
  val contents by lazy { componentContentCounts(title) }
}

private fun titleCorroboratesIdentity(ebay: EbayListing, product: AmazonProduct): Boolean {
  val a = ebay.identityFacts.quantityWords
  val b = product.identityFacts.quantityWords
  val shared = a.intersect(b).size
  val coverage = shared.toDouble() / minOf(a.size, b.size).coerceAtLeast(1)
  val similarity = 2.0 * shared / (a.size + b.size).coerceAtLeast(1)
  val brandInBoth = (product.identityFacts.brandKey.isNotBlank() && product.identityFacts.brandKey in ebay.identityFacts.brandPhrases) &&
    (product.identityFacts.brandKey.isNotBlank() && product.identityFacts.brandKey in product.identityFacts.brandPhrases)
  val commonTitleModel = ebay.identityFacts.neutralCodes
    .intersect(product.identityFacts.neutralCodes).isNotEmpty()
  return (brandInBoth || commonTitleModel) &&
    shared >= 2 && coverage >= 0.55 && similarity >= 0.45
}

private fun barcodeTitlePlausible(ebay: EbayListing, product: AmazonProduct): Boolean {
  val a = ebay.identityFacts.quantityWords
  val b = product.identityFacts.quantityWords
  if (a.size < 3 || b.size < 3) return true
  val shared = a.intersect(b).size
  return shared >= 2 && shared.toDouble() / minOf(a.size, b.size) >= 0.30
}

// Explicit extras in either title must also be identified in the opposite
// title. Missing evidence is not proof of a complete retail bundle.
private val extraMarker = Regex(
  """\s+\+\s*|\b(?:includes?|including|comes\s+with|complete\s+with|with\s+bonus)\b""",
  RegexOption.IGNORE_CASE)
private val accessoryMarker = Regex(
  """\b(?:with|w\s*/)(?:\s+)(?:a\s+|an\s+|the\s+)?(?:bonus|accessories|accessory|charger|cable|adapter|remote|dock|docking\s+station|charging\s+dock|receiver|dongle|case|pouch|bag|stand|mount|pad|light|battery|batteries|tool|brush)\b""",
  RegexOption.IGNORE_CASE)
private val customVariant = Regex(
  """\b(?:with\s+(?:a\s+)?logos?|logoed|logo\s+(?:balls?|print(?:ed)?|design)|personalized|personalised|custom[-\s]+(?:printed|print|logo|design)|customized|customised|monogrammed|imprinted)\b""",
  RegexOption.IGNORE_CASE)
private val negativeComponent = Regex(
  """\b(?:without|no)\s+(?:a\s+|an\s+|the\s+)?(?:logo|charger|cable|adapter|remote|dock|docking\s+station|charging\s+dock|receiver|dongle|case|pouch|bag|stand|mount|pad|light|battery|batteries|accessor(?:y|ies))\b""",
  RegexOption.IGNORE_CASE)
private val editionYear = Regex("""\b(?:19|20)[0-9]{2}\b""")

private fun componentWords(text: String): Set<String> =
  meaningfulTitle(text).filterNot { it in setOf("includes", "include", "including",
    "comes", "complete", "bonus", "plus", "extra") }.map {
    when {
      it == "batteries" -> "battery"
      it.length > 3 && it.endsWith("s") && !it.endsWith("ss") -> it.dropLast(1)
      else -> it
    }
  }.toSet()

private fun namedExtras(title: String): Set<String> {
  val explicit = extraMarker.find(title)?.let { componentWords(title.substring(it.range.last + 1)) }.orEmpty()
  val accessory = accessoryMarker.find(title)?.let { componentWords(title.substring(it.range.first)) }.orEmpty()
  return explicit + accessory
}

private fun bundleOrCustomConflict(a: String, b: String): Boolean {
  if (customVariant.containsMatchIn(a) != customVariant.containsMatchIn(b)) return true
  val negA = negativeComponent.findAll(a).map { normalized(it.value) }.toSet()
  val negB = negativeComponent.findAll(b).map { normalized(it.value) }.toSet()
  if (negA != negB && (negA.isNotEmpty() || negB.isNotEmpty())) return true
  val extrasA = namedExtras(a)
  val extrasB = namedExtras(b)
  if (!componentWords(b).containsAll(extrasA) || !componentWords(a).containsAll(extrasB)) return true
  val yearsA = editionYear.findAll(a).map { it.value }.toSet()
  val yearsB = editionYear.findAll(b).map { it.value }.toSet()
  return yearsA.isNotEmpty() && yearsB.isNotEmpty() && yearsA.intersect(yearsB).isEmpty()
}

private fun variantConflict(ebay: EbayListing, product: AmazonProduct,
  allowQuantityDifference: Boolean = false): Boolean {
  if ((allowQuantityDifference && ((ebay.identityFacts.kind != null) || (product.identityFacts.kind != null))) ||
      ebay.choiceListing || product.isParent || choiceListing(product.title) ||
      ebay.quantityEvidence.conflict || product.quantityEvidence.conflict ||
      bundleOrCustomConflict(ebay.title, product.title) ||
      unresolvedLotComponents(ebay, product)) return true
  val countA = ebay.quantityEvidence.count ?: ebay.packQuantity ?: packCount(ebay.title)
  val countB = product.quantityEvidence.count ?: product.packQuantity ?: packCount(product.title)
  if (!allowQuantityDifference) {
    if (ebay.quantityEvidence.conflict || product.quantityEvidence.conflict) return true
    if (countA != null && countB != null && countA != countB) return true
    if (((countA ?: 1) > 1 && countB == null) ||
        ((countB ?: 1) > 1 && countA == null)) return true
  }

  val piecesA = ebay.pieceCount ?: pieceCountFromTitle(ebay.title)
  val piecesB = product.pieceCount ?: pieceCountFromTitle(product.title)
  if (piecesA != null && piecesB != null && piecesA != piecesB) return true

  fun conflict(a: String, b: String): Boolean =
    knownValue(a).isNotBlank() && knownValue(b).isNotBlank() &&
      knownValue(a) != knownValue(b)
  val normalizePackSize = allowQuantityDifference || product.measuredPackUnitSize != null
  val sizeA = if (normalizePackSize) stripQuantity(ebay.size, removeLeading = false) else ebay.size
  val sizeB = if (normalizePackSize) stripQuantity(product.comparisonSize, removeLeading = false) else product.comparisonSize
  if (conflict(ebay.color, product.color) ||
      (conflict(sizeA, sizeB) && !equivalentPureCapacitySize(sizeA, sizeB))) return true
  val a = if (allowQuantityDifference) ebay.identityFacts.neutral else ebay.title
  val b = if (allowQuantityDifference) product.identityFacts.neutral else product.title
  val ignoredPackaging = if (allowQuantityDifference) setOf("lot") else emptySet()
  if (accessoryOrBundle(a) - ignoredPackaging != accessoryOrBundle(b) - ignoredPackaging) return true

  val colorWords = setOf("black", "white", "red", "blue", "green", "pink",
    "purple", "yellow", "orange", "gray", "grey", "brown", "silver", "gold")
  val colorsA = ebay.identityFacts.words.intersect(colorWords)
  val colorsB = product.identityFacts.words.intersect(colorWords)
  return colorsA.isNotEmpty() && colorsB.isNotEmpty() &&
    colorsA.intersect(colorsB).isEmpty()
}

// A numeric suffix may encode pack size, but it may also be a different
// product variant. This hypothesis can NEVER establish medium/high identity.
// Require independently stated counts, exact brand, same model stem,
// explicit matching measurements and strong title evidence for Low review.
private val packSizeSuffix = Regex("""^([a-z0-9]+(?:[-_][a-z0-9]+)*)[-_]([0-9]{1,3})$""", RegexOption.IGNORE_CASE)
private val sonicareLotSku = Regex("""^HX606-([0-9]{1,3})/65$""", RegexOption.IGNORE_CASE)
private val sonicareRetailSku = Regex("""^HX606([0-9]{1,3})/65$""", RegexOption.IGNORE_CASE)
private fun possibleSonicarePackSku(listing: EbayListing, product: AmazonProduct): Boolean {
  val units = listing.quantityEvidence.count ?: return false
  val pack = product.quantityEvidence.count ?: return false
  if (units <= pack || pack < 1 || !listing.quantityEvidence.textConfirmed ||
      listing.quantityEvidence.conflict || product.quantityEvidence.conflict ||
      product.explicitPhysicalPackCount() != pack || explicitSaleCountConflict(listing) ||
      listing.identifiers.size > 1 || listing.identityFacts.kind != null ||
      product.identityFacts.kind != null || knownMixedOrUncertainLot(listing)) return false
  val a = sonicareLotSku.matchEntire(listing.model.trim()) ?: return false
  val b = sonicareRetailSku.matchEntire(product.model.trim()) ?: return false
  if (a.groupValues[1].toIntOrNull() != units || b.groupValues[1].toIntOrNull() != pack) return false
  if (listing.identityFacts.modelKeys.size != 1 || product.identityFacts.modelKeys.size != 1) return false
  // This is only a naming hypothesis, not a verified manufacturer model
  // mapping. Require both titles to identify the exact line and color.
  fun describes(title: String): Boolean {
    val w = titleWords(title)
    return w.containsAll(setOf("sonicare", "diamondclean", "white", "brush")) &&
      ("heads" in w || "head" in w)
  }
  if (!describes(listing.title) || !describes(product.title) ||
      product.identityFacts.brandKey !in setOf("philips", "sonicare") ||
      (listing.identityFacts.brandKey.isNotBlank() && product.identityFacts.brandKey != listing.identityFacts.brandKey) ||
      !titleCorroboratesIdentity(listing, product) ||
      manufacturerIdentityConflict(listing, product) || accessoryHostConflict(listing, product) ||
      explicitProductVariantReason(listing, product) != null ||
      variantConflict(listing, product, allowQuantityDifference = true) ||
      alternativeListing(listing.title, listing.brand) || alternativeListing(product.title, product.brand)) return false
  return true
}
private fun possiblePackSizeSku(listing: EbayListing, product: AmazonProduct): Boolean {
  if (possibleSonicarePackSku(listing, product)) return true
  val units = listing.quantityEvidence.count ?: return false
  val pack = product.quantityEvidence.count ?: return false
  val a = packSizeSuffix.matchEntire(listing.model.trim()) ?: return false
  val b = packSizeSuffix.matchEntire(product.model.trim()) ?: return false
  if (units <= pack || pack < 1 || units % pack != 0 ||
      !listing.quantityEvidence.textConfirmed || listing.quantityEvidence.conflict ||
      product.quantityEvidence.conflict || product.explicitPhysicalPackCount() != pack ||
      explicitSaleCountConflict(listing) || (listing.identityFacts.kind != null) ||
      (product.identityFacts.kind != null) || knownMixedOrUncertainLot(listing)) return false
  val stem = a.groupValues[1].lowercase(Locale.US)
  if (stem != b.groupValues[1].lowercase(Locale.US) || stem.none { it.isLetter() } ||
      stem.none { it.isDigit() } || a.groupValues[2].toIntOrNull() != units ||
      b.groupValues[2].toIntOrNull() != pack) return false
  if ((listing.models + listing.model).map { modelValue(it) }.filter { it.isNotBlank() }.distinct().size != 1 ||
      (product.models + product.model).map { modelValue(it) }.filter { it.isNotBlank() }.distinct().size != 1)
    return false
  val brand = product.identityFacts.brandKey
  if (brand.isBlank() || listing.identityFacts.brandKey != brand ||
      !(product.identityFacts.brandKey.isNotBlank() && product.identityFacts.brandKey in listing.identityFacts.brandPhrases) || !(product.identityFacts.brandKey.isNotBlank() && product.identityFacts.brandKey in product.identityFacts.brandPhrases)) return false
  if (manufacturerIdentityConflict(listing, product) || accessoryHostConflict(listing, product) ||
      explicitProductVariantReason(listing, product) != null ||
      variantConflict(listing, product, allowQuantityDifference = true)) return false
  val measurements = listing.identityFacts.titleMeasures
  if (measurements.isEmpty() || measurements != product.identityFacts.titleMeasures) return false
  val wordsA = listing.identityFacts.quantityWords
  val wordsB = product.identityFacts.quantityWords
  val shared = wordsA.intersect(wordsB).size
  return shared >= 4 && shared.toDouble() / minOf(wordsA.size, wordsB.size).coerceAtLeast(1) >= 0.80 &&
    2.0 * shared / (wordsA.size + wordsB.size).coerceAtLeast(1) >= 0.70
}

private class CatalogMatchIndex(products: List<AmazonProduct>) {
  private val rows = products.distinctBy { it.asin }
  private val byAsin = rows.mapIndexed { i, p -> p.asin to i }.toMap()
  private val byWord = rows.flatMapIndexed { i, p -> p.identityFacts.quantityWords.map { it to i } }
    .groupBy({ it.first }, { it.second })
  private val byBarcode = rows.flatMapIndexed { i, p -> p.identityFacts.idKeys.map { it to i } }
    .groupBy({ it.first }, { it.second })
  val size: Int get() = rows.size

  // Preserve catalog first-occurrence order, ties, and all ambiguous peers.
  // An assigned target is always retained so its rejection reason survives.
  fun candidates(listing: EbayListing, assignedAsin: String? = null): List<AmazonProduct> {
    val counts = mutableMapOf<Int, Int>()
    val selected = mutableSetOf<Int>()
    for (word in listing.identityFacts.quantityWords) {
      for (i in byWord[word].orEmpty()) {
        val count = (counts[i] ?: 0) + 1
        counts[i] = count
        if (count == 2) selected.add(i)
      }
    }
    for (id in listing.identityFacts.idKeys) selected.addAll(byBarcode[id].orEmpty())
    assignedAsin?.let { byAsin[it]?.let { index -> selected.add(index) } }
    return selected.sorted().map { rows[it] }
  }
}

private fun findConfidentMatch(ebay: EbayListing, products: List<AmazonProduct>,
  onReject: ((AmazonProduct, String) -> Unit)? = null): Match? {
  fun reject(product: AmazonProduct, reason: String): Match? {
    onReject?.invoke(product, reason)
    return null
  }
  if (ebay.retailDisqualification != null || ebay.restricted || ebay.choiceListing || ebay.alternativeListing ||
    alternativeListing(ebay.title, ebay.brand)) return null
  val ebayIds = ebay.identityFacts.idKeys
  // Multiple genuinely different barcodes can indicate a mixed/choice listing.
  if (ebayIds.size > 1) return null
  val ebayBrand = ebay.identityFacts.brandKey
  val ebayModels = ebay.identityFacts.modelKeys
  val ebayWords = ebay.identityFacts.meaningful
  if (ebayWords.isEmpty() && ebayIds.isEmpty()) return null

  val scored = products.distinctBy { it.asin }.mapNotNull { product ->
    if (CloudIntelligence.rejects(product.asin, ebay)) return@mapNotNull reject(product, "manual pair rejection")
    if (alternativeListing(product.title, product.brand)) return@mapNotNull reject(product, "alternative product")
    if (manufacturerIdentityConflict(ebay, product)) return@mapNotNull reject(product, "manufacturer/aftermarket conflict")
    if (accessoryHostConflict(ebay, product)) return@mapNotNull reject(product, "accessory/host identity conflict")
    if (explicitSaleCountConflict(ebay)) return@mapNotNull reject(product, "conflicting sale quantity")
    val brand = product.identityFacts.brandKey
    val models = product.identityFacts.modelKeys
    val productIds = product.identityFacts.idKeys
    val sameGtin = ebayIds.intersect(productIds).isNotEmpty()
    val exactBrand = ebayBrand.isNotBlank() && brand.isNotBlank() && ebayBrand == brand
    val explicitModel = ebayModels.intersect(models).isNotEmpty()
    val primaryConflict = primaryModelConflict(ebay, product)

    if (ebayIds.isNotEmpty() && productIds.isNotEmpty() && !sameGtin)
      return@mapNotNull reject(product, "barcode conflict")
    if (ebayBrand.isNotBlank() && brand.isNotBlank() && !exactBrand)
      return@mapNotNull reject(product, "brand conflict")
    if (primaryConflict) return@mapNotNull reject(product, "primary model conflict")
    if (ebayModels.isNotEmpty() && models.isNotEmpty() && !explicitModel)
      return@mapNotNull reject(product, "model conflict")
    if (countedSupplyKind(ebay.title) != null && !ebay.detailed)
      return@mapNotNull reject(product, "packaged supply details unverified")
    explicitProductVariantReason(ebay, product)?.let { return@mapNotNull reject(product, it) }
    if (variantConflict(ebay, product)) return@mapNotNull reject(product,
      "variant, packaging or quantity conflict")
    // Structured brand/model alone can match a generic substitute. A barcode
    // still needs a plausible product title; otherwise require independent
    // title evidence for brand/model and meaningful product-word overlap.
    if (sameGtin) {
      if (!barcodeTitlePlausible(ebay, product)) return@mapNotNull reject(product, "barcode title conflict")
    } else if (!titleCorroboratesIdentity(ebay, product)) return@mapNotNull reject(product, "insufficient title identity")

    val productWords = product.identityFacts.meaningful
    val shared = ebayWords.intersect(productWords).size
    val totalWords = ebayWords.size + productWords.size
    val similarity = if (totalWords > 0) 2.0 * shared / totalWords else 0.0
    val shorter = minOf(ebayWords.size, productWords.size)
    val coverage = if (shorter > 0) shared.toDouble() / shorter else 0.0
    val titleModel = ebayModels.any { model ->
      model in product.identityFacts.normalizedCodes
    } || models.any { model ->
      model in ebay.identityFacts.normalizedCodes
    }
    val titleCodes = ebay.identityFacts.codes.intersect(product.identityFacts.codes)
    val score = similarity * 0.7 + coverage * 0.3 +
      (if (exactBrand) 0.25 else 0.0) +
      (if (explicitModel) 0.60 else if (titleModel) 0.30 else 0.0) +
      (if (sameGtin) 3.0 else 0.0)

    val match = when {
      sameGtin -> Match(product, "Exact UPC/EAN/GTIN; no known conflicts",
        MatchConfidence.HIGH, score)
      exactBrand && explicitModel && shared >= 2 && coverage >= 0.30 ->
        Match(product, "Brand, model and independent title evidence; barcode not verified",
          MatchConfidence.MEDIUM, score)
      exactBrand && titleModel && shared >= 3 && coverage >= 0.55 ->
        Match(product, "Brand and model in title; verify model and variant",
          MatchConfidence.LOW, score)
      exactBrand && ebay.detailed && ebayWords == productWords && shared >= 4 &&
          ebay.quantityEvidence.count != null && ebay.quantityEvidence.count == product.quantityEvidence.count &&
          ebay.identityFacts.measurements == product.identityFacts.measurements ->
        Match(product, "Brand and matching product title; verify model and retail package",
          MatchConfidence.MEDIUM, score)
      exactBrand && normalized(ebay.title) == normalized(product.title) && shared >= 3 ->
        Match(product, "Same brand and title; verify identifier and package",
          MatchConfidence.LOW, score)
      (exactBrand || titleCodes.isNotEmpty()) && shared >= 3 &&
        similarity >= 0.45 && coverage >= 0.55 ->
        Match(product, "Possible title match; manually verify exact product",
          MatchConfidence.LOW, score)
      else -> reject(product, "insufficient identity evidence")
    }
    if (!ebay.detailed && match != null && match.confidence != MatchConfidence.LOW) {
      match.copy(confidence = MatchConfidence.LOW,
        reason = "${match.reason}; eBay detail lookup unavailable")
    } else match
  }.sortedWith(compareByDescending<Match> { it.confidence.priority }
    .thenByDescending { it.score })

  val best = scored.firstOrNull() ?: return null
  val second = scored.getOrNull(1)
  if (second != null && best.confidence == second.confidence &&
    (best.confidence != MatchConfidence.LOW || best.score - second.score < 0.10)) {
    return best.copy(confidence = MatchConfidence.LOW,
      reason = "${best.reason}; multiple similar Amazon products, verify exact ASIN")
  }
  return best
}

// A narrow corroboration path: never weaken normal barcode/variant matching.
private fun corroboratedBoxedCosmeticLot(ebay: EbayListing, product: AmazonProduct, units: Int): Boolean {
  val detail = ebay.sellerDetail
  if (!detail.individuallyBoxedClaim || detail.statedLotCount != units ||
      explicitCounts(ebay.title, includeLeading = false) != setOf(units) ||
      product.explicitPhysicalPackCount() != 1 || !isFactoryNew(ebay)) return false
  val brandA = ebay.identityFacts.brandKey
  if (brandA.isBlank() || brandA != product.identityFacts.brandKey ||
      !titleNamesBrand(ebay.title, ebay.brand) || !titleNamesBrand(product.title, product.brand)) return false
  val kind = Regex("""\b(?:foundation|moisturi[sz]er|sunscreen|face\s+cream|skin\s+cream)\b""", RegexOption.IGNORE_CASE)
  if (!kind.containsMatchIn(ebay.title) || !kind.containsMatchIn(product.title)) return false
  val a = ebay.identityFacts.titleMeasures["capacity"].orEmpty()
  val b = product.identityFacts.titleMeasures["capacity"].orEmpty()
  if (!matchingCapacitySets(a, b) || !matchingCapacitySets(detail.capacitiesMl, b)) return false
  val spfA = explicitSpf(ebay.title)
  val spfB = explicitSpf(product.title)
  if (spfA.size != 1 || spfA != spfB || detail.spf != spfB) return false
  // Seller description must not override contradictory single-unit barcodes.
  if (ebay.identifiers.isNotEmpty() && product.identifiers.isNotEmpty() &&
      ebay.identifiers.intersect(product.identifiers.toSet()).isEmpty()) return false
  return true
}

private fun findQuantityMatches(ebay: EbayListing, products: List<AmazonProduct>,
  onReject: ((AmazonProduct, String) -> Unit)? = null): List<Match> {
  fun reject(product: AmazonProduct, reason: String): Match? {
    onReject?.invoke(product, reason)
    return null
  }
  if (ebay.retailDisqualification != null || (ebay.identityFacts.kind != null)) return emptyList()
  val units = ebay.quantityEvidence.count ?: return emptyList()
  if (units < 2 || !ebay.quantityEvidence.textConfirmed || explicitSaleCountConflict(ebay) || !ebay.detailed ||
      ebay.restricted || ebay.choiceListing || ebay.alternativeListing ||
      alternativeListing(ebay.title, ebay.brand) ||
      ebay.identifiers.size > 1 || ebay.ambiguousLot || mixedLot.containsMatchIn(ebay.title)) return emptyList()
  val brandA = ebay.identityFacts.brandKey
  val wordsA = ebay.identityFacts.quantityWords
  val modelsA = ebay.identityFacts.modelKeys
  val sizesA = ebay.identityFacts.measurements
  val candidates = products.distinctBy { it.asin }.mapNotNull { p ->
    if (CloudIntelligence.rejects(p.asin, ebay)) return@mapNotNull reject(p, "manual pair rejection")
    if (manufacturerIdentityConflict(ebay, p)) return@mapNotNull reject(p, "manufacturer/aftermarket conflict")
    if (accessoryHostConflict(ebay, p)) return@mapNotNull reject(p, "accessory/host identity conflict")
    if ((p.identityFacts.kind != null)) return@mapNotNull reject(p, "retail contents are not sellable pack units")
    val pack = p.quantityEvidence.count ?: return@mapNotNull reject(p, "Amazon count unknown")
    val brandB = p.identityFacts.brandKey
    val exactBrand = brandA.isNotBlank() && brandA == brandB
    val titleBrand = brandA.isBlank() && brandB.isNotBlank() && brandB in ebay.identityFacts.brandPhrases
    if (p.quantityEvidence.conflict || pack < 1 || p.explicitPhysicalPackCount() != pack)
      return@mapNotNull reject(p, "Amazon physical pack not confirmed")
    if (pack >= units) return@mapNotNull reject(p, "eBay lot not larger than Amazon pack")
    if (retailPlanConflict(ebay.title, p.title, units, pack, ebay.size, p.size))
      return@mapNotNull reject(p, "retail contents/outer package count unverified")
    if (!titleCorroboratesIdentity(ebay, p)) return@mapNotNull reject(p, "insufficient title identity")
    if (!exactBrand && !titleBrand) return@mapNotNull reject(p, "brand not verified")
    explicitProductVariantReason(ebay, p)?.let { return@mapNotNull reject(p, it) }
    if (alternativeListing(p.title, p.brand) || mixedLot.containsMatchIn(p.title) ||
        variantConflict(ebay, p, allowQuantityDifference = true))
      return@mapNotNull reject(p, "variant, packaging or mixed lot conflict")
    val sizesB = p.identityFacts.measurements
    val modelsB = p.identityFacts.modelKeys
    val sameModel = modelsA.intersect(modelsB).isNotEmpty()
    val catalogUnit = verifiedPackUnitIdentity(ebay, p)
    val suffixReview = !catalogUnit && possiblePackSizeSku(ebay, p)
    if (modelsA.isNotEmpty() && modelsB.isNotEmpty() && !sameModel && !catalogUnit && !suffixReview) return@mapNotNull reject(p, "model conflict")
    val sameBarcode = ebay.identifiers.intersect(p.identityFacts.idKeys).isNotEmpty()
    if (!catalogUnit && !suffixReview && ebay.identifiers.isNotEmpty() &&
        p.identifiers.isNotEmpty() && !sameBarcode)
      return@mapNotNull reject(p, "barcode conflict; pack identity not documented")
    val wordsB = p.identityFacts.quantityWords
    val shared = wordsA.intersect(wordsB).size
    val shorter = minOf(wordsA.size, wordsB.size)
    val coverage = if (shorter > 0) shared.toDouble() / shorter else 0.0
    val similarity = if (wordsA.size + wordsB.size > 0) 2.0 * shared / (wordsA.size + wordsB.size) else 0.0
    val codesA = ebay.identityFacts.neutralCodes
    val codesB = p.identityFacts.neutralCodes
    if (!sameModel && !sameBarcode && !catalogUnit && !suffixReview && codesA.isNotEmpty() && codesB.isNotEmpty() &&
        codesA.intersect(codesB).isEmpty()) return@mapNotNull reject(p, "title model conflict")
    val strongIdentity = exactBrand && (sameModel || sameBarcode) && shared >= 2 && coverage >= 0.50
    val titleIdentity = shared >= 3 && coverage >= 0.70 && similarity >= 0.55
    if (!strongIdentity && !titleIdentity && !catalogUnit && !suffixReview) return@mapNotNull reject(p, "insufficient unit identity")
    if (primaryModelConflict(ebay, p) && !catalogUnit && !suffixReview) return@mapNotNull reject(p, "primary model conflict")
    // Identical quantity-neutral identity words can support medium confidence
    // only with a confirmed brand, clear counts and no conflicting barcode.
    // Similar (but unequal) titles remain low; packaging still needs review.
    val strongTitle = exactBrand && wordsA == wordsB && shared >= 4 &&
      sizesA == sizesB && (ebay.identifiers.isEmpty() || p.identifiers.isEmpty() || sameBarcode)
    val corroboratedBoxedLot = !suffixReview && titleIdentity && exactBrand &&
      corroboratedBoxedCosmeticLot(ebay, p, units)
    val explanation = when {
      corroboratedBoxedLot -> "Brand, unit volume, SPF and seller-stated individually boxed lot agree; verify original packaging and authenticity"
      catalogUnit -> "Catalog-backed pack identifiers match individual unit; Amazon retail packaging not verified"
      suffixReview -> "Possible pack-size SKU suffix; unverified model difference (review only)"
      strongIdentity -> "Brand and model/barcode evidence match"
      strongTitle -> "Brand and quantity-neutral product title match"
      else -> "Similar quantity-neutral title and brand"
    }
    Match(p, "$explanation; verify identical units and retail packaging",
      if (suffixReview) MatchConfidence.LOW else if (catalogUnit || strongIdentity || strongTitle || corroboratedBoxedLot) MatchConfidence.MEDIUM else MatchConfidence.LOW,
      similarity + coverage + (if (catalogUnit || strongIdentity) 3.0 else 0.0), QuantityPlan(units, pack))
  }.sortedWith(compareByDescending<Match> { it.confidence.priority }.thenByDescending { it.score })
  // Price distinct ASINs even if they share a pack size. Prefer diversity first,
  // then the next-best identity candidates, bounded to five alternatives per eBay lot.
  val groups = candidates.groupBy { it.quantityPlan!!.amazonUnits }.values
  val prioritized = groups.map { it.first() } + groups.flatMap { it.drop(1) }
    .sortedWith(compareByDescending<Match> { it.confidence.priority }.thenByDescending { it.score })
  return prioritized.take(5).map { candidate ->
    val peers = candidates.filter { it.product.asin != candidate.product.asin &&
      it.quantityPlan?.amazonUnits == candidate.quantityPlan?.amazonUnits &&
      it.confidence == candidate.confidence &&
      kotlin.math.abs(it.score - candidate.score) < 0.10 }
    if (peers.isNotEmpty()) candidate.copy(confidence = MatchConfidence.LOW,
      reason = "${candidate.reason}; several similar ASINs for this pack size")
    else candidate
  }
}

// Canonical GTINs compare across UPC/EAN/GTIN formats. Prefer the shorter
// conventional query encoding for zero-padded UPC/EAN and a GTIN otherwise.
private fun identifierPath(gtin: String): String {
  val (identifier, type) = when {
    gtin.startsWith("000000") -> gtin.takeLast(8) to "EAN"
    gtin.startsWith("00") -> gtin.takeLast(12) to "UPC"
    gtin.startsWith("0") -> gtin.takeLast(13) to "EAN"
    else -> gtin to "GTIN"
  }
  return "amazon-search?identifier=$identifier&identifierType=$type&details=1&limit=20"
}

// Strip listing-marketing phrases only for catalog queries. Keep the original title
// for identity, variant and quantity validation. Never remove "new formula".
private fun cleanCatalogTitle(title: String): String {
  return title.replace(Regex("""\b(?:brand[- ]new(?!\s+formula\b)|new in (?:the )?box|factory sealed|free shipping|fast (?:shipping|ship)|ships fast|(?:us|usa) seller|nib|bnib)\b""",
      RegexOption.IGNORE_CASE), " ")
    .replace(Regex("""\s+"""), " ").trim(' ', '-', ',', ':', '!', '|')
    .ifBlank { title }
}

private suspend fun findScannerMatches(
  listing: EbayListing,
  includeQuantity: Boolean,
  cache: MutableMap<String, List<AmazonProduct>>,
  recovery: ScanConnectionRecovery,
  stop: () -> Boolean,
  onStage: (String) -> Unit,
  onError: (String) -> Unit
): List<Match> {
  if (listing.retailDisqualification != null || listing.choiceListing || listing.restricted || listing.alternativeListing ||
    alternativeListing(listing.title, listing.brand) ||
    listing.identifiers.size > 1 || knownMixedOrUncertainLot(listing)) return emptyList()
  val lookForQuantities = includeQuantity && listing.detailed &&
    !listing.quantityEvidence.conflict && (listing.quantityEvidence.count ?: 0) > 1 &&
    !listing.ambiguousLot && !mixedLot.containsMatchIn(listing.title)
  val all = linkedMapOf<String, AmazonProduct>()
  val attempted = mutableSetOf<String>()
  suspend fun lookup(path: String, label: String) {
    if (stop()) throw ScanStoppedException()
    if (!attempted.add(path)) return
    onStage(label)
    try {
      // Wrap pacedAmazonGet from the outside so every network retry still
      // respects the shared Amazon request allowance and throttle policy.
      val products = cache[path] ?: recovery.request(label) {
        searchAmazonPath(path, stop) { onStage("$label — $it") }
      }.also { cache[path] = it }
      for (product in products) all[product.asin] = product
    } catch (e: ScanStoppedException) {
      throw e
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      onError(e.message.orEmpty().take(200))
      // Do not send more catalog calls after a retry-exhausted throttle.
      if (e is WorkerRequestException && e.throttled) throw e
    }
    if (stop()) throw ScanStoppedException()
  }
  val gtin = listing.identifiers.singleOrNull()
  if (gtin != null) {
    lookup(identifierPath(gtin), "Checking exact barcode")
    val barcodeMatch = findConfidentMatch(listing, all.values.toList())
    if (!lookForQuantities && barcodeMatch?.confidence == MatchConfidence.HIGH) return listOf(barcodeMatch)
  }
  val brand = listing.brand.takeIf { knownValue(it).isNotBlank() }
  val model = (listing.models + listing.model).firstOrNull { modelValue(it).isNotBlank() }
  if (brand != null && model != null) {
    val q = URLEncoder.encode("$brand $model", "UTF-8")
    val b = URLEncoder.encode(brand, "UTF-8")
    lookup("amazon-search?q=$q&brand=$b&details=1&limit=20", "Checking brand and model")
    val modelMatch = findConfidentMatch(listing, all.values.toList())
    if (!lookForQuantities && modelMatch != null && modelMatch.confidence != MatchConfidence.LOW)
      return listOf(modelMatch)
  }
  suspend fun lookupTitle(title: String, label: String) {
    if (title.isBlank()) return
    val q = URLEncoder.encode(title, "UTF-8")
    lookup("amazon-search?q=$q&details=1&limit=20", label)
  }
  val cleanedTitle = cleanCatalogTitle(listing.title)
  // Catalog search uses the cleaned title, but matches are always verified against
  // original listing evidence. Quantity-neutral search can find other pack sizes.
  lookupTitle(cleanedTitle, "Checking catalog title candidates")
  if (lookForQuantities) {
    val quantityNeutralTitle = stripQuantity(cleanedTitle)
      .replace(Regex("""\b(?:lots?|bulk|wholesale|multipack)\b""", RegexOption.IGNORE_CASE), " ")
      .replace(Regex("""\s+"""), " ").trim()
    lookupTitle(quantityNeutralTitle, "Checking other package sizes")
  }
  val candidates = all.values.toList()
  var regular = listOfNotNull(findConfidentMatch(listing, candidates))
  var quantity = if (lookForQuantities) findQuantityMatches(listing, candidates) else emptyList()
  if (regular.isEmpty() && quantity.isEmpty() && cleanedTitle != listing.title) {
    lookupTitle(listing.title, "Checking original title as fallback")
    val products = all.values.toList()
    regular = listOfNotNull(findConfidentMatch(listing, products))
    quantity = if (lookForQuantities) findQuantityMatches(listing, products) else emptyList()
  }
  return (regular + quantity).distinctBy { it.product.asin }
}

// Round-robin selection: one result from each query before moving on.
// Duplicate item IDs/URLs do not consume a scan slot.
private fun balancedCandidates(
  groups: List<List<ScanCandidate>>, max: Int
): List<ScanCandidate> {
  val results = mutableListOf<ScanCandidate>()
  val seen = mutableSetOf<String>()
  val longest = groups.maxOfOrNull { it.size } ?: 0
  for (index in 0 until longest) {
    for (group in groups) {
      val candidate = group.getOrNull(index) ?: continue
      if (seen.add(listingKey(candidate.listing))) results.add(candidate)
      if (results.size >= max) return results
    }
  }
  return results
}

// Rank locally available summaries by evidence quality, then keep the
// existing round-robin category diversity. No extra network requests.
private fun listingEvidence(listing: EbayListing, preferQuantity: Boolean): Int {
  if (listing.retailDisqualification != null || ScanRuntime.rejectionReason(listing) != null) return -100
  if (listing.restricted || listing.choiceListing || listing.alternativeListing ||
      listing.deliveryUnavailable || listing.ambiguousLot || explicitSaleCountConflict(listing) ||
      !isFactoryNew(listing) || listing.currency != "USD") return -100
  var score = 0
  if (listing.identifiers.size == 1) score += 7
  if (listing.identityFacts.brandKey.isNotBlank()) score += 2
  if (listing.identityFacts.normalizedModel.isNotBlank()) score += 3
  if (listing.shipping != null) score += 3
  if (preferQuantity && !listing.quantityEvidence.conflict && (listing.quantityEvidence.count ?: 0) > 1) score += 4
  return score
}

// Learn from actual *current* prices, not merely from priced matches. A
// Quantity candidates still need packaging verification. Review-only, low-confidence
// rows and historical/no-offer rows earn no discovery-success credit.
private fun profitReward(deal: ScannerDeal): Double {
  if (!deal.sellerEligibility.discoverable || deal.basis != EstimateBasis.CURRENT || deal.profitPerSale <= 0.0 || deal.cashSurplus <= 0.0) return 0.0
  val confidence = when (deal.matchConfidence) {
    MatchConfidence.HIGH -> 1.0
    MatchConfidence.MEDIUM -> 0.8
    MatchConfidence.LOW -> 0.0
  }
  val economics = 0.25 + 0.5 * (deal.profitPerSale / 10.0).coerceIn(0.0, 1.0) +
    0.25 * (deal.margin / 25.0).coerceIn(0.0, 1.0)
  return confidence * economics
}

private fun updateProfitYield(context: Context, checked: List<ScanCandidate>, results: List<ScannerDeal>) {
  val prefs = discoveryPrefs(context)
  val editor = prefs.edit()
  // One reward per unique eBay listing, even with several Amazon package sizes.
  val best = results.groupBy { listingKey(it.ebay) }
    .mapValues { (_, deals) -> deals.maxOfOrNull { profitReward(it) } ?: 0.0 }
  for ((source, rows) in checked.filter { it.sourceKey.isNotBlank() }.groupBy { it.sourceKey }) {
    val unique = rows.distinctBy { listingKey(it.listing) }
      .filterNot { ScanRuntime.previouslySeen(listingKey(it.listing)) }
    if (unique.isEmpty()) continue
    val reward = unique.sumOf { best[listingKey(it.listing)] ?: 0.0 }
    val prior = profitYield(context, source)
    val key = profitLearningKey(source)
    editor.putFloat("profitN:$key", (prior.samples * 0.90 + unique.size).toFloat())
    editor.putFloat("profitReward:$key", (prior.reward * 0.90 + reward).toFloat())
  }
  editor.apply()
}

// Landed unit cost is only a ranking clue, never a profit estimate. Compare it
// within a search term, and use explicit package counts only when unconflicted.
private fun discoveryUnitCost(listing: EbayListing, preferQuantity: Boolean): Double? {
  val shipping = listing.shipping ?: return null
  if (listing.currency != "USD") return null
  val units = if (preferQuantity && !listing.quantityEvidence.conflict)
    (listing.quantityEvidence.count ?: 1).coerceAtLeast(1) else 1
  return (listing.price + shipping + (listing.importCost ?: return null)) / units
}

private fun researchCandidates(context: Context, groups: List<List<ScanCandidate>>, limit: Int,
  preferQuantity: Boolean, adaptive: Boolean, criteria: ResultCriteria?): List<ScanCandidate> {
  if (!adaptive) return balancedCandidates(groups.map { rows ->
    rows.sortedByDescending { listingEvidence(it.listing, preferQuantity) }
  }, limit)
  val ordered = groups.map { rows ->
    val costs = rows.mapNotNull { discoveryUnitCost(it.listing, preferQuantity) }.sorted()
    val median = costs.getOrNull(costs.size / 2)
    rows.sortedByDescending { row ->
      val listing = row.listing
      val evidence = listingEvidence(listing, preferQuantity)
      if (evidence < 0) -1000.0 else {
        val units = if (!listing.quantityEvidence.conflict) listing.quantityEvidence.count ?: 1 else 1
        val quantityBoost = if (preferQuantity && units > 1)
          (if (criteria?.quantityOnly == true) 8.0 else 4.0) + minOf(4.0, (units - 1) * 0.5) else 0.0
        val rangeBoost = if (criteria != null && criteria.useBuyingPriceRange &&
          listing.price >= criteria.ebayPriceRange.start && listing.price <= criteria.ebayPriceRange.endInclusive) 4.0 else 0.0
        val cost = discoveryUnitCost(listing, preferQuantity)
        val costBoost = if (median != null && median > 0.0 && cost != null)
          (1.0 - cost / median).coerceIn(-1.0, 1.0) * 4.0 else 0.0
        evidence + quantityBoost + rangeBoost + costBoost
      }
    }
  }
  val nonempty = ordered.filter { it.isNotEmpty() }
  val proven = nonempty.filter { profitYield(context, it.first().sourceKey).proven }
    .sortedByDescending { profitYield(context, it.first().sourceKey).score }
  if (proven.isEmpty()) return balancedCandidates(nonempty, limit)
  // Keep at least a third of slots for broad discovery; devote the rest to
  // streams with observed profit. Deduplicate across overlapping search terms.
  val explorationTarget = maxOf(1, (limit + 2) / 3)
  val explore = balancedCandidates(nonempty, explorationTarget)
  val seen = explore.map { listingKey(it.listing) }.toMutableSet()
  val exploit = if (explore.size >= limit) emptyList() else balancedCandidates(
    proven.map { rows -> rows.filter { listingKey(it.listing) !in seen } },
    limit - explore.size).filter { seen.add(listingKey(it.listing)) }
  val remaining = (limit - explore.size - exploit.size).coerceAtLeast(0)
  val rest = if (remaining == 0) emptyList() else balancedCandidates(nonempty.map { rows ->
    rows.filter { listingKey(it.listing) !in seen }
  }, remaining)
  return (explore + exploit + rest).take(limit)
}

suspend fun fetchAmazonPrice(
  asin: String,
  onWait: (String) -> Unit = {}
): AmazonPriceResult {
  val encodedAsin = URLEncoder.encode(asin, "UTF-8")
  val root = pacedAmazonGet("amazon-price?asin=$encodedAsin", true, onWait = onWait)
  val responses = root.optJSONArray("responses")
    ?: throw IllegalStateException("Amazon returned no pricing response.")
  val first = responses.optJSONObject(0)
    ?: throw IllegalStateException("Amazon returned an empty pricing response.")
  val returned = first.optJSONObject("body")?.optString("asin", "").orEmpty()
  if (returned.isNotBlank() && !returned.equals(asin, true))
    throw IllegalStateException("Amazon returned a different ASIN.")
  return parseAmazonPriceResponse(first)
}

private suspend fun fetchAmazonPriceBatch(
  asins: List<String>,
  stop: () -> Boolean,
  beforeRequest: suspend () -> Unit = {},
  onWait: (String) -> Unit
): BatchPriceResult {
  val unique = asins.map { it.trim().uppercase(Locale.US) }.distinct()
  require(unique.size in 1..20 && unique.all { it.matches(Regex("[A-Z0-9]{10}")) })
  val encoded = URLEncoder.encode(unique.joinToString(","), "UTF-8")
  val root = pacedAmazonGet("amazon-price-batch?asins=$encoded", true, stop, onWait, beforeRequest)
  val responses = root.optJSONArray("responses")
    ?: throw IllegalStateException("Amazon returned no batch pricing response.")

  val prices = mutableMapOf<String, AmazonPriceResult>()
  val errors = mutableMapOf<String, String>()
  var unassignedError = ""
  var throttled = false
  val seen = mutableSetOf<String>()
  for (i in 0 until responses.length()) {
    val response = responses.optJSONObject(i) ?: continue
    val responseStatus = response.optJSONObject("status")?.optInt("statusCode", 0) ?: 0
    val detailCode = response.optJSONObject("body")?.optJSONArray("errors")
      ?.optJSONObject(0)?.optString("code", "").orEmpty()
    if (responseStatus == 429 || detailCode.equals("QuotaExceeded", true) ||
      detailCode.equals("TooManyRequests", true)) throttled = true
    val asin = response.optJSONObject("body")?.optString("asin", "")
      ?.trim()?.uppercase(Locale.US).orEmpty()
    // Never assume the array order corresponds to the input ASINs.
    if (asin !in unique) {
      val status = response.optJSONObject("status")?.optInt("statusCode", 0) ?: 0
      val detail = response.optJSONObject("body")?.optJSONArray("errors")
        ?.optJSONObject(0)?.optString("code", "").orEmpty()
      unassignedError = "Unidentified batch response (status $status $detail)".trim()
      continue
    }
    if (!seen.add(asin)) {
      prices.remove(asin)
      errors[asin] = "Duplicate Amazon batch response for $asin"
      continue
    }
    try {
      prices[asin] = parseAmazonPriceResponse(response)
    } catch (e: Exception) {
      errors[asin] = e.message.orEmpty().take(180)
    }
  }
  return BatchPriceResult(prices, errors, unassignedError, throttled)
}

private val feeLock = Mutex()
private var lastFeeRequest: Long? = null

private suspend fun getFbaFeeBatch(items: List<Pair<String, Double>>,
  stop: () -> Boolean = { false }, onWait: (String) -> Unit = {},
  beforeRequest: suspend () -> Unit = {}): List<FbaFeeQuote> {
  val unique = items.filter { it.second.isFinite() && it.second > 0.0 && it.second <= 1000000.0 }
    .distinctBy { it.first.uppercase(Locale.US) to feeCents(it.second) }
  if (unique.isEmpty()) return emptyList()
  require(unique.size <= 20)
  val expected = unique.map { it.first.uppercase(Locale.US) to feeCents(it.second) }.toSet()
  val encoded = URLEncoder.encode(unique.joinToString(",") { "${it.first}:${"%.2f".format(Locale.US, it.second)}" }, "UTF-8")
  val root = feeLock.withLock {
    var retryDeadline = 0L
    for (attempt in 0..1) {
      waitForAmazonSlot(maxOf((lastFeeRequest ?: -2100L) + 2100L, retryDeadline), stop, onWait, "Amazon FBA fees")
      beforeRequest()
      if (stop()) throw ScanStoppedException()
      lastFeeRequest = SystemClock.elapsedRealtime()
      try { return@withLock workerGet("amazon-fees-batch?items=$encoded") }
      catch (e: WorkerRequestException) {
        if (!e.throttled || attempt == 1 || (e.retryAfterSeconds ?: 0L) > 120L) throw e
        retryDeadline = SystemClock.elapsedRealtime() + maxOf(2100L, (e.retryAfterSeconds ?: 3L) * 1000L)
      }
    }
    throw IllegalStateException("Amazon fee request did not complete.")
  }
  if (root.optInt("feeEstimationVersion", 0) < 1) throw IllegalStateException("Deploy the FBA fees Worker.")
  val estimates = root.optJSONArray("estimates") ?: throw IllegalStateException("Amazon fee estimates missing.")
  val result = mutableListOf<FbaFeeQuote>()
  for (i in 0 until estimates.length()) {
    val row = estimates.optJSONObject(i) ?: continue
    val asin = row.optString("asin", "").uppercase(Locale.US)
    val price = row.optDouble("salePrice", Double.NaN)
    if (!price.isFinite() || (asin to feeCents(price)) !in expected ||
        row.optString("status") != "Success" || row.optString("currency") != "USD" ||
        row.optString("fulfillment") != "FBA") continue
    val total = row.optDouble("totalFeesEstimate", Double.NaN)
    if (!total.isFinite() || total < 0.0) continue
    val details = row.optJSONArray("feeDetails") ?: JSONArray()
    fun amount(type: String): Double? {
      for (j in 0 until details.length()) {
        val d = details.optJSONObject(j) ?: continue
        if (d.optString("FeeType") != type) continue
        val value = d.optJSONObject("FinalFee") ?: continue
        if (value.optString("CurrencyCode") != "USD") continue
        return value.optDouble("Amount", Double.NaN).takeIf { it.isFinite() && it >= 0.0 }
      }
      return null
    }
    result.add(FbaFeeQuote(asin, price, total, amount("ReferralFee"), amount("FBAFees"), row.optString("estimatedAt")))
  }
  return result.groupBy { it.asin to feeCents(it.price) }.values.mapNotNull { it.singleOrNull() }
}

// Primary offers first; optional competing offer prices are independently quoted.
private suspend fun attachFbaFees(prices: Map<String, AmazonPriceResult>, stop: () -> Boolean,
  recovery: ScanConnectionRecovery, label: String, onWait: (String) -> Unit,
  onError: (String) -> Unit, historical: List<Pair<String, Double>> = emptyList(),
  primaryOnly: Boolean = false, beforeRequest: suspend () -> Unit = {},
  onFeeRequest: (Long) -> Unit = {}): Map<String, AmazonPriceResult> {
  val primary = prices.mapNotNull { (asin, p) -> p.lowestOffer?.takeIf { it.currency == "USD" && it.totalPrice > 0.0 }?.let { asin to it.totalPrice } }
  val secondary = prices.flatMap { (asin, p) -> listOfNotNull(p.lowestFba, p.lowestFbm)
    .filter { it.currency == "USD" && it.totalPrice > 0.0 }.map { asin to it.totalPrice } }
  val downside = (primary + historical).map { (asin, value) -> asin to (feeCents(value * 0.9) / 100.0) }
  // Screening needs only the CURRENT price-specific fee quote. Optional
  // competing and downside scenarios are added for actual displayed results.
  val requests = (if (primaryOnly) primary else primary + secondary + historical + downside)
    .filter { it.second.isFinite() && it.second > 0.0 && it.second <= 1000000.0 }
    .distinctBy { it.first to feeCents(it.second) }
    .filter { (asin, price) -> prices[asin]?.fbaFeeAt(price) == null }
  val quotes = mutableListOf<FbaFeeQuote>()
  for (group in requests.chunked(20)) {
    if (stop()) throw ScanStoppedException()
    onWait("$label — estimating Amazon FBA fees")
    try {
      quotes.addAll(recovery.request(label) {
        val started = SystemClock.elapsedRealtime()
        try { getFbaFeeBatch(group, stop, onWait, beforeRequest) }
        finally { onFeeRequest(SystemClock.elapsedRealtime() - started) }
      })
    } catch (e: ScanStoppedException) { throw e }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { onError(e.message.orEmpty().take(180)) }
  }
  val byAsin = quotes.groupBy { it.asin }
  return prices.mapValues { (asin, p) ->
    p.copy(fbaFeeQuotes = (p.fbaFeeQuotes + byAsin[asin].orEmpty()).distinctBy { feeCents(it.price) })
  }
}

private fun parseAmazonPriceResponse(first: JSONObject): AmazonPriceResult {
  val statusCode = first.optJSONObject("status")?.optInt("statusCode", 0) ?: 0
  if (statusCode !in 200..299) {
    throw IllegalStateException("Amazon pricing request failed. Status: $statusCode")
  }
  val body = first.optJSONObject("body")
    ?: throw IllegalStateException("Amazon pricing response had no body.")
  val offers = mutableListOf<AmazonOffer>()
  val groups = body.optJSONArray("lowestPricedOffers")
    ?: throw IllegalStateException("Pricing response missing lowest offer data.")
  var rawOfferCount = 0
  for (i in 0 until groups.length()) {
    val offerList = groups.optJSONObject(i)?.optJSONArray("offers")
      ?: throw IllegalStateException("Pricing response missing offers array.")
    rawOfferCount += offerList.length()
    for (j in 0 until offerList.length()) {
      val offer = offerList.optJSONObject(j) ?: continue
      val raw = offer.optString("fulfillmentType", offer.optString("fulfillmentChannel", ""))
      val fulfillment = when {
        raw.contains("AFN", true) || raw.contains("AMAZON", true) ||
          raw.contains("FBA", true) -> "FBA"
        raw.contains("MFN", true) || raw.contains("MERCHANT", true) ||
          raw.contains("FBM", true) -> "FBM"
        else -> "Unknown"
      }
      val listingObject = offer.optJSONObject("listingPrice") ?: continue
      val listing = nonnegative(listingObject.optString("amount"))?.takeIf { it > 0 } ?: continue
      val currency = listingObject.optString("currencyCode", "")
      if (currency != "USD") continue
      val shippingOptions = offer.optJSONArray("shippingOptions")
      var shipping = 0.0
      if (shippingOptions != null && shippingOptions.length() > 0) {
        val shippingPrice = shippingOptions.optJSONObject(0)?.optJSONObject("price")
        if (shippingPrice == null) continue
        if (shippingPrice.optString("currencyCode", currency) != currency) continue
        shipping = nonnegative(shippingPrice.optString("amount")) ?: continue
      }
      val total = listing + shipping
      if (!total.isFinite()) continue
      // Fulfilled by Amazon is not the same as sold by Amazon.
      val retail = offer.opt("isAmazonRetail") == true
      val sellerName = offer.optString("sellerName", "").takeUnless { it == "null" }.orEmpty()
      val sellerId = offer.optString("sellerId", "").takeUnless { it == "null" }.orEmpty()
      val feedback = offer.optJSONObject("sellerFeedbackRating")
      val feedbackPercent = feedback?.optDouble("sellerPositiveFeedbackRating")?.takeIf { it.isFinite() && it in 0.0..100.0 }
      val feedbackCount = feedback?.optInt("feedbackCount", -1)?.takeIf { it >= 0 }
      offers.add(AmazonOffer(fulfillment, listing, shipping, total, currency,
        sellerName, sellerId, if (retail) "Amazon" else fulfillment, feedbackPercent, feedbackCount))
    }
  }
  val sorted = offers.sortedBy { it.totalPrice }
  val lowest = sorted.firstOrNull()
  val nextFba = if (lowest?.fulfillment == "FBM")
    sorted.firstOrNull { it.fulfillment == "FBA" } else null
  var featuredPrice: Double? = null
  val featured = body.optJSONArray("featuredBuyingOptions") ?: JSONArray()
  if (body.has("featuredBuyingOptions") && !body.isNull("featuredBuyingOptions") &&
      body.optJSONArray("featuredBuyingOptions") == null)
    throw IllegalStateException("Malformed featured offer response.")
  for (i in 0 until featured.length()) {
    val segments = featured.optJSONObject(i)?.optJSONArray("segmentedFeaturedOffers") ?: continue
    for (j in 0 until segments.length()) {
      val segment = segments.optJSONObject(j) ?: continue
      val directPrice = segment.optJSONObject("listingPrice")
      if (directPrice != null && directPrice.optString("currencyCode", "USD") == "USD") {
        val amount = nonnegative(directPrice.optString("amount"))
        if (amount != null) {
          featuredPrice = amount
          break
        }
      }
      val priceSegments = segment.optJSONArray("featuredOfferSegments") ?: continue
      for (k in 0 until priceSegments.length()) {
        val priceObject = priceSegments.optJSONObject(k)?.optJSONObject("listingPrice") ?: continue
        if (priceObject.optString("currencyCode", "USD") != "USD") continue
        val amount = nonnegative(priceObject.optString("amount"))
        if (amount != null) {
          featuredPrice = amount
          break
        }
      }
      if (featuredPrice != null) break
    }
    if (featuredPrice != null) break
  }
  if (lowest == null && (rawOfferCount > 0 || featured.length() > 0))
    throw IllegalStateException("Pricing returned offers but no valid USD New total.")
  return AmazonPriceResult(lowest, nextFba, featuredPrice, offers.size,
    lowestFbm = sorted.firstOrNull { it.fulfillment == "FBM" }, noCurrentOffer = lowest == null,
    lowestFba = sorted.firstOrNull { it.fulfillment == "FBA" }, offers = sorted)
}

private fun Deal.toSavedJson(): JSONObject = JSONObject()
  .put("name", name).put("ebayPrice", ebayPrice).put("amazonPrice", amazonPrice)
  .put("shipping", shipping).put("feePercent", feePercent).put("otherCosts", otherCosts)
  .put("category", category).put("ebayUrl", ebayUrl).put("amazonUrl", amazonUrl)
  .put("notes", notes).put("status", status).put("sourceKey", sourceKey)
  .put("estimateAvailable", estimateAvailable)
  .put("imageUrl", imageUrl).put("rankAtScan", rankAtScan ?: JSONObject.NULL)
  .put("confidenceAtScan", confidenceAtScan).put("basisAtScan", basisAtScan)
  .put("quantityLabel", quantityLabel).put("lotCostAtScan", lotCostAtScan ?: JSONObject.NULL)
  .put("lotCashAtScan", lotCashAtScan ?: JSONObject.NULL).put("scarcityAtScan", scarcityAtScan)

private fun savedDealFromJson(item: JSONObject): Deal = Deal(
  item.optString("name", ""), item.optDouble("ebayPrice", 0.0), item.optDouble("amazonPrice", 0.0),
  item.optDouble("shipping", 0.0), item.optDouble("feePercent", 15.0), item.optDouble("otherCosts", 0.0),
  item.optString("category", "Other"), item.optString("ebayUrl", ""), item.optString("amazonUrl", ""),
  item.optString("notes", ""), item.optString("status", "Watching"), item.optString("sourceKey", ""),
  item.optBoolean("estimateAvailable", true),
  item.optString("imageUrl", ""), item.optInt("rankAtScan", 0).takeIf { it > 0 },
  item.optString("confidenceAtScan", ""), item.optString("basisAtScan", ""), item.optString("quantityLabel", ""),
  item.optDouble("lotCostAtScan").takeIf { it.isFinite() && it >= 0.0 },
  item.optDouble("lotCashAtScan").takeIf { it.isFinite() }, item.optString("scarcityAtScan", ""))

fun loadDeals(context: Context): MutableList<Deal> {
  val prefs = context.getSharedPreferences("FlipFinderDeals", Context.MODE_PRIVATE)
  val array = JSONArray(prefs.getString("deals", "[]") ?: "[]")
  val deals = mutableListOf<Deal>()
  val sourceTitles = runCatching { loadScanHistory(context).associate { it.key to it.ebayTitle } }.getOrDefault(emptyMap())
  for (i in 0 until array.length()) {
    val item = array.optJSONObject(i) ?: continue
    val deal = savedDealFromJson(item)
    val sourceTitle = sourceTitles[deal.sourceKey]?.takeIf { it.isNotBlank() }
    deals.add(if (sourceTitle != null && deal.notes.lineSequence().none { it.startsWith("eBay title at scan: ") })
      deal.copy(notes = deal.notes + "\n" + "eBay title at scan: $sourceTitle") else deal)
  }
  return deals
}

fun saveDeals(context: Context, deals: List<Deal>) {
  val array = JSONArray()
  deals.forEach { array.put(it.toSavedJson()) }
  context.getSharedPreferences("FlipFinderDeals", Context.MODE_PRIVATE)
    .edit().putString("deals", array.toString()).apply()
}

fun csvCell(value: String): String =
  "\"" + value.replace("\"", "\"\"") + "\""

@Composable
fun CategoryPicker(
  selected: String,
  onSelected: (String) -> Unit,
  options: List<String> = productCategories
) {
  var expanded by remember { mutableStateOf(false) }
  Box {
    OutlinedButton(onClick = { expanded = true }) { Text(selected) }
    DropdownMenu(expanded, { expanded = false }) {
      options.forEach { option ->
        DropdownMenuItem(text = { Text(option) }, onClick = {
          onSelected(option)
          expanded = false
        })
      }
    }
  }
}

@Composable
fun StatusPicker(selected: String, onSelected: (String) -> Unit) =
  CategoryPicker(selected, onSelected, inventoryStatuses)

@Composable
fun MoneyInput(label: String, value: String, enabled: Boolean = true,
       onValueChange: (String) -> Unit) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    modifier = Modifier.fillMaxWidth(),
    singleLine = true,
    enabled = enabled
  )
}

@Composable
private fun ProductLink(label: String, url: String) {
  val uriHandler = LocalUriHandler.current
  var error by remember(url) { mutableStateOf(false) }
  if (url.startsWith("https://", true) || url.startsWith("http://", true)) {
    TextButton(onClick = {
      try {
        uriHandler.openUri(url)
        error = false
      } catch (_: Exception) {
        error = true
      }
    }) { Text(label) }
    if (error) Text("Could not open link: $url")
  }
}

private fun ebayRecheckProblem(original: EbayListing, fresh: EbayListing): String? {
  if (fresh.availability != "IN_STOCK")
    return "Stock was not confirmed. Use the item number to check the original listing manually."
  if (fresh.currency != "USD" || fresh.shipping == null || fresh.importCost == null ||
      fresh.deliveryUnavailable || fresh.originCountry.isBlank())
    return "Current shipping, import charges or currency could not be verified. Rescan before relying on this estimate."
  if (fresh.restricted || fresh.choiceListing || fresh.alternativeListing ||
      fresh.ambiguousLot || fresh.quantityEvidence.conflict || fresh.identifiers.size > 1 || !isFactoryNew(fresh))
    return "Product or condition changed or is ambiguous. Rescan this deal."
  if (fresh.sellerName.isBlank())
    return "Seller could not be verified. Use the item number to check the original listing manually."
  if ((original.sellerName.isNotBlank() && !original.sellerName.equals(fresh.sellerName, true)) ||
      original.originCountry != fresh.originCountry ||
      normalized(original.title) != normalized(fresh.title) ||
      original.quantityEvidence.count != fresh.quantityEvidence.count ||
      original.quantityEvidence.conflict != fresh.quantityEvidence.conflict ||
      (original.quantityEvidence.textConfirmed && !fresh.quantityEvidence.textConfirmed) ||
      !original.condition.equals(fresh.condition, true))
    return "Listing details changed since the scan. Rescan before relying on this estimate."
  if (original.sellerDetail.individuallyBoxedClaim &&
      (!fresh.sellerDetail.individuallyBoxedClaim ||
       original.sellerDetail.statedLotCount != fresh.sellerDetail.statedLotCount ||
       original.sellerDetail.spf != fresh.sellerDetail.spf ||
       !matchingCapacitySets(original.sellerDetail.capacitiesMl, fresh.sellerDetail.capacitiesMl)))
    return "Seller retail packaging or unit evidence changed. Rescan before relying on this estimate."
  if (original.shipping == null || original.importCost == null ||
      feeCents(original.price) != feeCents(fresh.price) ||
      feeCents(original.shipping) != feeCents(fresh.shipping) ||
      feeCents(original.importCost) != feeCents(fresh.importCost)) {
    return "Costs changed since the scan: item ${money(fresh.price)}, shipping ${money(fresh.shipping)}, " +
      "import ${money(fresh.importCost)}. Rescan for updated profit."
  }
  return null
}

@Composable
private fun VerifiedEbayLink(listing: EbayListing, amazonUrl: String, onWarning: (String) -> Unit) {
  val scope = rememberCoroutineScope()
  val uriHandler = LocalUriHandler.current
  val url = canonicalEbayUrl(listing.listingId)
  var busy by remember(listing) { mutableStateOf(false) }
  var status by remember(listing) { mutableStateOf("") }
  var warning by remember(listing) { mutableStateOf(false) }
  var unavailable by remember(listing) { mutableStateOf(false) }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(Modifier.weight(1f)) {
    if (url.isNotBlank()) {
    TextButton(enabled = !busy && !unavailable && !ScanRuntime.scanning, onClick = {
      busy = true
      warning = false
      status = ""
      scope.launch {
        try {
          val fresh = fetchEbayDetails(listing, listing.deliveryZip, strictFresh = true)
          val problem = ebayRecheckProblem(listing, fresh)
          if (problem == null) {
            status = "eBay stock and costs rechecked for ZIP ${listing.deliveryZip}. Verify final checkout."
            onWarning("")
            uriHandler.openUri(url)
          } else {
            warning = true
            status = problem
            onWarning("eBay listing needs review · profit at scan only")
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          warning = true
          unavailable = unavailableEbayListing(e)
          onWarning(if (unavailable) "eBay listing unavailable · profit at scan only"
            else "eBay recheck unsuccessful · profit at scan only")
          status = if (unavailable) "Original eBay listing is unavailable. Do not buy a substitute using this estimate."
            else "Could not verify/open the original listing. Try again. ${e.message.orEmpty().take(100)}"
        } finally { busy = false }
      }
    }) { Text(if (busy) "Checking eBay…" else if (unavailable) "Listing unavailable" else "Open eBay listing") }
    if (ScanRuntime.scanning) Text("Available after scan", style = MaterialTheme.typography.labelSmall)
    } else Text("Exact eBay item ID unavailable", style = MaterialTheme.typography.bodySmall)
    }
    Column(Modifier.weight(1f)) { ProductLink("Open Amazon product", amazonUrl) }
  }
  if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall,
    color = if (warning) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AmazonRankLines(product: AmazonProduct) {
  if (product.mainCategoryRanks.isEmpty()) {
    Text("Main category rank unavailable", style = MaterialTheme.typography.bodySmall)
  } else {
    product.mainCategoryRanks.forEach { rank ->
      Text("Main category: #${String.format(Locale.US, "%,d", rank.rank)} in ${rank.category}",
        style = MaterialTheme.typography.bodyMedium)
    }
  }
  // A classification may duplicate a broad rank. Show each distinct classification,
  // but avoid printing an identical category and number a second time.
  val subRanks = product.subcategoryRanks.filterNot { sub ->
    product.mainCategoryRanks.any { main ->
      main.rank == sub.rank && main.category.equals(sub.category, true)
    }
  }
  subRanks.forEach { rank ->
    Text("Subcategory: #${String.format(Locale.US, "%,d", rank.rank)} in ${rank.category}",
      style = MaterialTheme.typography.bodySmall)
  }
  if (product.subcategoryRanks.isEmpty()) {
    Text("Subcategory ranks unavailable", style = MaterialTheme.typography.bodySmall)
  }
}

@Composable
private fun HelpTip(title: String, message: String) {
  var open by remember { mutableStateOf(false) }
  IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
    Icon(Icons.Filled.HelpOutline, contentDescription = "Help: $title", modifier = Modifier.size(19.dp),
      tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
  if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text(title) },
    text = { Text(message) }, confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } })
}

@Composable
private fun CompactHeader(title: String, expanded: Boolean, onToggle: () -> Unit,
  subtitle: String = "", modifier: Modifier = Modifier) {
  Row(modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(role = Role.Button, onClick = onToggle),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
    if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant)
    Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
      contentDescription = if (expanded) "Collapse $title" else "Expand $title")
  }
}

@Composable
private fun CompactCheck(label: String, checked: Boolean, onChecked: (Boolean) -> Unit,
  enabled: Boolean = true, modifier: Modifier = Modifier) {
  Row(modifier.fillMaxWidth().heightIn(min = 40.dp)
    .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChecked),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(start = 4.dp))
    Text(label, style = MaterialTheme.typography.bodyMedium,
      color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun CompactMoney(label: String, value: String, enabled: Boolean, modifier: Modifier = Modifier,
  onValueChange: (String) -> Unit) {
  OutlinedTextField(value = value, onValueChange = onValueChange, label = { Text(label) },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    textStyle = MaterialTheme.typography.bodyMedium, singleLine = true,
    enabled = enabled, modifier = modifier)
}

@Composable
private fun CompactDropdown(selected: String, options: List<String>, onSelected: (String) -> Unit,
  label: (String) -> String = { it }, enabled: Boolean = true) {
  var open by remember { mutableStateOf(false) }
  Box(Modifier.fillMaxWidth()) {
    OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
      Text(label(selected), style = MaterialTheme.typography.labelLarge, maxLines = 1,
        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
      Icon(Icons.Filled.ExpandMore, contentDescription = "Choose", modifier = Modifier.size(18.dp))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false },
      modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)) {
      options.forEach { option -> DropdownMenuItem(text = { Text(label(option)) }, onClick = {
        onSelected(option)
        open = false
      }) }
    }
  }
}

@Composable
private fun MetricLine(label: String, value: String, emphasized: Boolean = false, color: Color = Color.Unspecified) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(label, style = if (emphasized) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
      modifier = Modifier.weight(if (emphasized) 0.60f else 0.52f),
      maxLines = if (emphasized) 1 else 2, overflow = TextOverflow.Ellipsis)
    Text(value, style = if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall,
      modifier = Modifier.weight(if (emphasized) 0.40f else 0.48f), textAlign = TextAlign.End,
      color = color, fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal,
      maxLines = if (emphasized) 1 else 2, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun HistoryTabs(selected: HistoryPeriod, onSelected: (HistoryPeriod) -> Unit) {
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    HistoryPeriod.values().forEach { period ->
      FilterChip(selected = selected == period, onClick = { onSelected(period) }, label = { Text(period.label) })
    }
  }
}

private fun connectedEvents(a: MarketEvent, b: MarketEvent): Boolean =
  a.value != null && b.value != null &&
    (a.kind != MarketKind.RANK || a.category == b.category) &&
    // Imported change histories can contain long genuine flat periods. Sparse
    // spot observations cannot establish that a price was constant for weeks.
    ((a.imported && b.imported) || b.timestamp - a.timestamp <= 2 * DAY_MS)

private fun observedDrops(events: List<MarketEvent>): Int =
  events.zipWithNext().count { (a,b) -> a.category.isNotBlank() && connectedEvents(a,b) && b.value!! < a.value!! }

// Read-only historical market data. The credential is encrypted in private
// local storage; returned series stay in memory, with no automatic recording.
private data class KeepaMarketplaceOffer(
  val sellerId: String,
  val channel: String,
  val condition: Int,
  val price: Double?,
  val shipping: Double?,
  val listedAtSnapshot: Boolean,
  val firstRecorded: Long?,
  val lastSeen: Long?,
  val stock: Int?,
  val stockObservedAt: Long?,
  val purchaseLimit: Boolean,
  val shippable: Boolean?,
  val preorder: Boolean,
  val prime: Boolean,
  val declinesTracked: Long?,
  val declines30d: Long?
) {
  val total: Double? get() = if (price != null && shipping != null) price + shipping else null
}
private data class KeepaHistory(
  val events: List<MarketEvent>,
  val updatedAt: Long?,
  val offersUpdatedAt: Long?,
  val tokensLeft: Int?,
  val categoryKnown: Boolean,
  val marketplaceOffers: List<KeepaMarketplaceOffer>,
  val offerSnapshotKnown: Boolean,
  val offerRefreshSuccessful: Boolean?,
  val stockRequested: Boolean,
  val monthlyBought: Int?
)
private class KeepaReadFailure(val publicMessage: String, val tokens: Int? = null,
  val retryMs: Long = 0L) : Exception(publicMessage)

private fun keepaTimestamp(minutes: Long, now: Long): Long? {
  if (minutes !in 1L..100_000_000L) return null
  val timestamp = (minutes + 21_564_000L) * 60_000L
  return timestamp.takeIf { it <= now + 60_000L }
}

private data class KeepaSellerProfile(val name: String, val feedback: Int?,
  val ratings: Int?, val fetchedAt: Long)
private data class KeepaSellerBatch(val profiles: Map<String, KeepaSellerProfile>, val tokensLeft: Int?)
private fun validKeepaSellerId(id: String): Boolean = id.matches(Regex("[A-Z0-9]{8,24}"))
private fun keepaSellerProfiles(root: JSONObject, requested: List<String>, now: Long): KeepaSellerBatch {
  val sellers = root.optJSONObject("sellers") ?: JSONObject()
  val profiles = requested.mapNotNull { id ->
    val seller = sellers.optJSONObject(id) ?: return@mapNotNull null
    if (seller.optString("sellerId") != id || seller.optInt("domainId", -1) != 1)
      return@mapNotNull null
    val name = seller.optString("sellerName", "").trim().takeUnless { it.equals("null", true) }.orEmpty().take(160)
    val csv = seller.optJSONArray("csv")
    fun latest(series: Int): Int? {
      val data = csv?.optJSONArray(series) ?: return null
      if (data.length() < 2 || data.length() % 2 != 0 ||
          keepaTimestamp(data.optLong(data.length()-2,-1L),now) == null) return null
      return data.optInt(data.length()-1,-1).takeIf { it >= 0 }
    }
    val feedback = latest(0)?.takeIf { it <= 100 } ?:
      seller.optJSONArray("positiveRating")?.optInt(3,-1)?.takeIf { it in 0..100 }
    val ratings = latest(1) ?: seller.optJSONArray("ratingCount")?.optInt(3,-1)?.takeIf { it >= 0 }
    id to KeepaSellerProfile(name, feedback, ratings, now)
  }.toMap()
  return KeepaSellerBatch(profiles, root.optInt("tokensLeft",-1).takeIf { it >= 0 })
}

// Stock change points cannot establish sales. Count only actual decreases in
// comparable, uncapped, closely spaced observations, never extrapolate gaps.
private data class StockDeclines(val tracked: Long?, val recent: Long?)
private fun observedStockDeclines(stock: JSONArray?, limits: JSONArray?, now: Long): StockDeclines {
  if (stock == null || stock.length() < 8 || stock.length() % 2 != 0 ||
      limits != null && limits.length() % 2 != 0) return StockDeclines(null,null)
  fun series(data: JSONArray): List<Pair<Long,Int>>? {
    val points = mutableListOf<Pair<Long,Int>>()
    for (i in 0 until data.length() step 2) {
      val at = keepaTimestamp(data.optLong(i,-1L),now) ?: return null
      if (points.lastOrNull()?.let { at <= it.first } == true) return null
      points.add(at to data.optInt(i+1,Int.MIN_VALUE))
    }
    return points
  }
  val points = series(stock) ?: return StockDeclines(null,null)
  val caps = if (limits != null) series(limits) ?: return StockDeclines(null,null) else emptyList()
  if (caps.any { it.second != 1 && it.second != -1 }) return StockDeclines(null,null)
  var capIndex = 0
  var capped = false
  var comparisons = 0
  var comparisons30 = 0
  var tracked = 0L
  var recent = 0L
  val cutoff = now - 30L * DAY_MS
  for ((a,b) in points.zipWithNext()) {
    while (capIndex < caps.size && caps[capIndex].first <= a.first) {
      capped = caps[capIndex++].second == 1
    }
    val capChanged = capIndex < caps.size && caps[capIndex].first <= b.first
    if (capped || capChanged || a.second < 0 || b.second < 0 || b.first-a.first > 7L*DAY_MS) continue
    val decline = (a.second.toLong()-b.second.toLong()).coerceAtLeast(0L)
    comparisons++
    tracked += decline
    if (a.first >= cutoff) {
      comparisons30++
      recent += decline
    }
  }
  return StockDeclines(tracked.takeIf { comparisons >= 3 },
    recent.takeIf { comparisons30 >= 3 && points.last().first >= now-7L*DAY_MS })
}

// A product request returns change points, not daily snapshots. US prices are
// cents; merchant-fulfilled prices are triples with shipping in cents.
private fun decodeKeepaMarketplaceOffers(product: JSONObject, now: Long): List<KeepaMarketplaceOffer> {
  val offers = product.optJSONArray("offers") ?: return emptyList()
  val order = product.optJSONArray("liveOffersOrder")
  val activeIndices = if (order == null) emptyList() else
    (0 until order.length()).map { order.optInt(it, -1) }.filter { it in 0 until offers.length() }.distinct()
  val active = activeIndices.toSet()
  // First the recorded active snapshot, then past observations by the latest
  // provider lastSeen. Never label historical entries current by price alone.
  val past = (0 until offers.length()).filterNot { it in active }
    .sortedByDescending { offers.optJSONObject(it)?.optLong("lastSeen", -1L) ?: -1L }
  return (activeIndices + past.take(100)).mapNotNull { index ->
    val offer = offers.optJSONObject(index) ?: return@mapNotNull null
    val prices = offer.optJSONArray("offerCSV")
    val validPrices = prices?.takeIf { it.length() >= 3 && it.length() % 3 == 0 }
    val lastPriceTime = validPrices?.let { keepaTimestamp(it.optLong(it.length()-3,-1L), now) }
    val price = if (lastPriceTime != null) validPrices?.let { it.optLong(it.length()-2,-2L) }
      ?.takeIf { it > 0 }?.div(100.0) else null
    val shipping = if (lastPriceTime != null) validPrices?.let { it.optLong(it.length()-1,-2L) }
      ?.takeIf { it >= 0 }?.div(100.0) else null
    val first = validPrices?.let { csv ->
      (0 until csv.length() step 3).mapNotNull { i -> keepaTimestamp(csv.optLong(i,-1L),now) }.minOrNull()
    }
    val stockCsv = offer.optJSONArray("stockCSV")?.takeIf { it.length() >= 2 && it.length() % 2 == 0 }
    val stockPoint = stockCsv?.let { keepaTimestamp(it.optLong(it.length()-2,-1L),now) }
    val stock = if (stockPoint != null) stockCsv?.let { it.optInt(it.length()-1,-1) }?.takeIf { it >= 0 } else null
    val stockObserved = stockPoint
    val limits = offer.optJSONArray("stockLimit")
    val declines = observedStockDeclines(stockCsv, limits, now)
    val limit = if (limits != null && limits.length() % 2 == 0 && stockObserved != null)
      (0 until limits.length() step 2).mapNotNull { i ->
        keepaTimestamp(limits.optLong(i,-1L),now)?.takeIf { it <= stockObserved }?.let { it to limits.optInt(i+1,-1) }
      }.maxByOrNull { it.first }?.second == 1 else false
    val channel = when {
      offer.optBoolean("isAmazon") -> "Amazon"
      !offer.has("isFBA") || offer.isNull("isFBA") -> "Unknown"
      offer.optBoolean("isFBA") -> "FBA"
      else -> "FBM"
    }
    val seller = offer.optString("sellerId","").takeUnless { it == "null" }.orEmpty()
    KeepaMarketplaceOffer(seller,channel,offer.optInt("condition",0),price,shipping,index in active,
      first,keepaTimestamp(offer.optLong("lastSeen",-1L),now),stock,stockObserved,limit,
      if (offer.has("isShippable") && !offer.isNull("isShippable")) offer.optBoolean("isShippable") else null,
      offer.optBoolean("isPreorder"), offer.optBoolean("isPrime"), declines.tracked, declines.recent)
  }
}

private fun decodeKeepaHistory(root: JSONObject, asin: String, now: Long, stockRequested: Boolean = false): KeepaHistory {
  val products = root.optJSONArray("products") ?: JSONArray()
  val product = (0 until products.length()).asSequence().mapNotNull { products.optJSONObject(it) }
    .firstOrNull { it.optString("asin").equals(asin, true) && it.optInt("domainId", 1) == 1 }
    ?: throw KeepaReadFailure("Keepa has no historical data for this ASIN.", root.optInt("tokensLeft", -1).takeIf { it >= 0 })
  val csv = product.optJSONArray("csv") ?: JSONArray()
  val updated = keepaTimestamp(product.optLong("lastUpdate", -1L), now)
  val offersUpdates = csv.optJSONArray(15)
  val offersUpdated = if (offersUpdates != null && offersUpdates.length() >= 2) {
    (0 until offersUpdates.length() - 1 step 2).mapNotNull {
      keepaTimestamp(offersUpdates.optLong(it, -1L), now)
    }.maxOrNull()
  } else null
  val references = product.optJSONArray("salesRankReferenceHistory") ?: JSONArray()
  val categories = (0 until references.length() - 1 step 2).mapNotNull { i ->
    keepaTimestamp(references.optLong(i, -1L), now)?.let {
      it to references.optLong(i + 1, -1L).takeIf { id -> id > 0 }?.toString().orEmpty()
    }
  }.sortedBy { it.first }.distinctBy { it.first }
  val latestCategory = product.optLong("salesRankReference", -1L).takeIf { it > 0 }?.toString().orEmpty()
  fun categoryAt(timestamp: Long): String {
    if (categories.isEmpty()) return latestCategory
    val index = categories.binarySearch { it.first.compareTo(timestamp) }
    return categories.getOrNull(if (index >= 0) index else -index - 2)?.second.orEmpty()
  }
  val result = mutableListOf<MarketEvent>()
  for ((kind, index, stride) in listOf(Triple(MarketKind.AMAZON, 0, 2),
      Triple(MarketKind.FBA, 10, 2), Triple(MarketKind.FBM, 7, 3),
      Triple(MarketKind.RANK, 3, 2))) {
    val source = csv.optJSONArray(index) ?: continue
    if (source.length() % stride != 0) continue // malformed series, not guessed values
    val points = mutableListOf<MarketEvent>()
    for (i in 0 until source.length() step stride) {
      val timestamp = keepaTimestamp(source.optLong(i, -1L), now) ?: continue
      val raw = source.optLong(i + 1, -1L)
      val shipping = if (stride == 3) source.optLong(i + 2, -1L) else 0L
      val value = if (raw <= 0 || shipping < 0) null else if (kind == MarketKind.RANK)
        raw.toDouble() else raw.toDouble() / 100.0 + shipping.toDouble() / 100.0
      points.add(MarketEvent(timestamp, kind, value,
        if (kind == MarketKind.RANK) categoryAt(timestamp) else "", true))
    }
    // Do not join ranks across known changes to the main category.
    if (kind == MarketKind.RANK && points.isNotEmpty()) {
      for (reference in categories) {
        if (reference.first > points.minOf { it.timestamp } &&
          reference.first <= (updated ?: points.maxOf { it.timestamp })) {
          points.add(MarketEvent(reference.first, kind, null, reference.second, true))
        }
      }
    }
    val sorted = points.sortedBy { it.timestamp }.groupBy { it.timestamp }
      .values.map { sameTime -> sameTime.firstOrNull { it.value != null } ?: sameTime.last() }
    result.addAll(sorted)
    val last = sorted.lastOrNull() ?: continue
    val through = if (kind == MarketKind.FBA || kind == MarketKind.FBM) offersUpdated else updated
    // Carry the last change only to the provider's own last update, not today.
    if (through != null && through > last.timestamp) result.add(last.copy(timestamp = through))
  }
  return KeepaHistory(result, updated, offersUpdated, root.optInt("tokensLeft", -1).takeIf { it >= 0 },
    categories.any { it.second.isNotBlank() } || latestCategory.isNotBlank(),
    decodeKeepaMarketplaceOffers(product,now),
    product.optJSONArray("liveOffersOrder")?.let { order ->
      val returned = product.optJSONArray("offers")
      (0 until order.length()).all { i ->
        returned?.optJSONObject(order.optInt(i,-1)) != null
      }
    } ?: (product.optBoolean("offersSuccessful") && product.has("liveOffersOrder") && product.isNull("liveOffersOrder")),
    if (product.has("offersSuccessful") && !product.isNull("offersSuccessful")) product.optBoolean("offersSuccessful") else null,
    stockRequested,product.optInt("monthlySold",-1).takeIf { it > 0 })
}

private suspend fun requestKeepaJson(address: URL, readTimeout: Int): JSONObject =
  withContext(Dispatchers.IO) {
    val connection = address.openConnection() as HttpURLConnection
    try {
      connection.instanceFollowRedirects = false
      connection.requestMethod = "GET"
      connection.connectTimeout = 15_000
      connection.readTimeout = readTimeout
      connection.setRequestProperty("Accept-Encoding", "gzip")
      val status = connection.responseCode
      val input = if (status == 200) connection.inputStream else connection.errorStream
      val root = if (input == null) JSONObject() else input.use { stream ->
        val decoded = if (connection.contentEncoding.equals("gzip", true)) java.util.zip.GZIPInputStream(stream) else stream
        decoded.use { data ->
          val out = java.io.ByteArrayOutputStream()
          val buffer = ByteArray(8192)
          while (true) {
            val count = data.read(buffer)
            if (count < 0) break
            if (out.size() + count > 24 * 1024 * 1024)
              throw KeepaReadFailure("Keepa history is too large to load safely on this device.")
            out.write(buffer, 0, count)
          }
          JSONObject(out.toString("UTF-8"))
        }
      }
      val tokens = root.optInt("tokensLeft", -1).takeIf { it >= 0 }
      if (status == 429) throw KeepaReadFailure("Keepa token allowance reached. Try again after tokens refill.",
        tokens, root.optLong("refillIn", 15_000L).coerceIn(1000L, 120_000L))
      if (status == 401 || status == 403) throw KeepaReadFailure("Keepa did not authorize this key.", tokens)
      if (status != 200 || root.has("error") && !root.isNull("error"))
        throw KeepaReadFailure("Keepa data unavailable (HTTP $status).", tokens)
      root
    } finally { connection.disconnect() }
  }

private suspend fun requestKeepaHistory(asin: String, key: String, stock: Boolean = false,
  refresh: Boolean = false): KeepaHistory = withContext(Dispatchers.IO) {
  val encodedKey = URLEncoder.encode(key, "UTF-8")
  val address = URL("https://api.keepa.com/product?key=$encodedKey&domain=1&asin=$asin" +
    "&history=1&offers=20&update=${if (refresh) 1 else 168}" + (if (stock) "&stock=1" else ""))
  decodeKeepaHistory(requestKeepaJson(address, if (stock) 75_000 else 45_000),
    asin, System.currentTimeMillis(), stock)
}

private suspend fun requestKeepaSellers(ids: List<String>, key: String): KeepaSellerBatch = withContext(Dispatchers.IO) {
  require(ids.isNotEmpty() && ids.size <= 10 && ids.all(::validKeepaSellerId))
  val encodedKey = URLEncoder.encode(key, "UTF-8")
  val encodedIds = URLEncoder.encode(ids.joinToString(","), "UTF-8")
  val root = requestKeepaJson(URL("https://api.keepa.com/seller?key=$encodedKey&domain=1&seller=$encodedIds"), 35_000)
  if (root.optJSONObject("sellers") == null)
    throw KeepaReadFailure("Seller information unavailable.", root.optInt("tokensLeft",-1).takeIf { it >= 0 })
  keepaSellerProfiles(root, ids, System.currentTimeMillis())
}

// Encrypt the credential with an app-specific, non-exportable Android
// Keystore key. Only the ciphertext is stored, outside Android Auto Backup.
// All access is serialized by the session's storageBusy guard on the main thread.
private object KeepaCredentialStore {
  private const val ALIAS = "FlipFinder.Keepa.Credential.v1"
  private const val FILE_NAME = "keepa_credential_v1.enc"
  private const val IV_LENGTH = 12
  private const val FORMAT = 1
  private fun store(): java.security.KeyStore =
    java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
  private fun file(context: Context): android.util.AtomicFile =
    android.util.AtomicFile(context.noBackupFilesDir.resolve(FILE_NAME))

  private fun createKey(): javax.crypto.SecretKey {
    val generator = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
    generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
      ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
        android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
      .setKeySize(256)
      .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
      .setRandomizedEncryptionRequired(true)
      .build())
    return generator.generateKey()
  }

  fun read(context: Context): String? {
    val encrypted = try { file(context).readFully() }
      catch (e: java.io.FileNotFoundException) { return null }
    require(encrypted.size in (1 + IV_LENGTH + 16)..4096 &&
      encrypted[0].toInt() == FORMAT)
    val key = store().getKey(ALIAS, null) as? javax.crypto.SecretKey
      ?: throw IllegalStateException("Credential encryption key unavailable")
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key,
      javax.crypto.spec.GCMParameterSpec(128, encrypted.copyOfRange(1, 1 + IV_LENGTH)))
    val plain = cipher.doFinal(encrypted, 1 + IV_LENGTH, encrypted.size - 1 - IV_LENGTH)
    return try { plain.toString(Charsets.UTF_8).takeIf { it.isNotBlank() } }
      finally { plain.fill(0) }
  }

  fun write(context: Context, value: String) {
    require(value.isNotBlank() && value.length <= 512)
    val keyStore = store()
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    try {
      val key = (keyStore.getKey(ALIAS, null) as? javax.crypto.SecretKey) ?: createKey()
      cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
    } catch (e: java.security.InvalidKeyException) {
      // The user has explicitly provided a replacement credential; recover
      // from an invalidated Keystore key by creating a new encryption key.
      keyStore.deleteEntry(ALIAS)
      cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, createKey())
    } catch (e: java.security.UnrecoverableKeyException) {
      keyStore.deleteEntry(ALIAS)
      cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, createKey())
    }
    val iv = cipher.iv
    require(iv.size == IV_LENGTH)
    val plain = value.toByteArray(Charsets.UTF_8)
    val encrypted = try { cipher.doFinal(plain) } finally { plain.fill(0) }
    val payload = byteArrayOf(FORMAT.toByte()) + iv + encrypted
    val target = file(context)
    val stream = target.startWrite()
    try {
      stream.write(payload)
      target.finishWrite(stream)
    } catch (e: Exception) {
      target.failWrite(stream)
      throw e
    }
    // An atomic write may report an I/O problem without throwing. Verify that
    // the stored ciphertext actually decrypts before claiming the key is saved.
    check(read(context) == value) { "Credential save could not be verified" }
  }

  fun forget(context: Context) {
    val target = file(context)
    target.delete()
    val base = target.baseFile
    val filesRemain = listOf(base, java.io.File(base.path + ".bak"),
      java.io.File(base.path + ".new")).any { it.exists() }
    // Remove the Keystore key too, rendering any leftover ciphertext useless.
    val keyRemoved = runCatching {
      val keyStore = store()
      keyStore.deleteEntry(ALIAS)
      !keyStore.containsAlias(ALIAS)
    }.getOrDefault(false)
    check(!filesRemain || keyRemoved) { "Credential could not be removed" }
  }
}

private object CloudCredentialStore {
  private const val ALIAS = "FlipFinder.Cloud.Credential.v1"
  private const val FILE_NAME = "cloud_credential_v1.enc"
  private const val IV_LENGTH = 12
  private const val FORMAT = 1
  private fun store(): java.security.KeyStore =
    java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
  private fun file(context: Context): android.util.AtomicFile =
    android.util.AtomicFile(context.noBackupFilesDir.resolve(FILE_NAME))

  private fun createKey(): javax.crypto.SecretKey {
    val generator = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore")
    generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
      ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
        android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
      .setKeySize(256)
      .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
      .setRandomizedEncryptionRequired(true)
      .build())
    return generator.generateKey()
  }

  fun read(context: Context): String? {
    val encrypted = try { file(context).readFully() }
      catch (e: java.io.FileNotFoundException) { return null }
    require(encrypted.size in (1 + IV_LENGTH + 16)..4096 &&
      encrypted[0].toInt() == FORMAT)
    val key = store().getKey(ALIAS, null) as? javax.crypto.SecretKey
      ?: throw IllegalStateException("Credential encryption key unavailable")
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key,
      javax.crypto.spec.GCMParameterSpec(128, encrypted.copyOfRange(1, 1 + IV_LENGTH)))
    val plain = cipher.doFinal(encrypted, 1 + IV_LENGTH, encrypted.size - 1 - IV_LENGTH)
    return try { plain.toString(Charsets.UTF_8).takeIf { it.isNotBlank() } }
      finally { plain.fill(0) }
  }

  fun write(context: Context, value: String) {
    require(value.isNotBlank() && value.length <= 512)
    val keyStore = store()
    val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
    try {
      val key = (keyStore.getKey(ALIAS, null) as? javax.crypto.SecretKey) ?: createKey()
      cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
    } catch (e: java.security.InvalidKeyException) {
      // The user has explicitly provided a replacement credential; recover
      // from an invalidated Keystore key by creating a new encryption key.
      keyStore.deleteEntry(ALIAS)
      cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, createKey())
    } catch (e: java.security.UnrecoverableKeyException) {
      keyStore.deleteEntry(ALIAS)
      cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, createKey())
    }
    val iv = cipher.iv
    require(iv.size == IV_LENGTH)
    val plain = value.toByteArray(Charsets.UTF_8)
    val encrypted = try { cipher.doFinal(plain) } finally { plain.fill(0) }
    val payload = byteArrayOf(FORMAT.toByte()) + iv + encrypted
    val target = file(context)
    val stream = target.startWrite()
    try {
      stream.write(payload)
      target.finishWrite(stream)
    } catch (e: Exception) {
      target.failWrite(stream)
      throw e
    }
    // An atomic write may report an I/O problem without throwing. Verify that
    // the stored ciphertext actually decrypts before claiming the key is saved.
    check(read(context) == value) { "Credential save could not be verified" }
  }

  fun forget(context: Context) {
    val target = file(context)
    target.delete()
    val base = target.baseFile
    val filesRemain = listOf(base, java.io.File(base.path + ".bak"),
      java.io.File(base.path + ".new")).any { it.exists() }
    // Remove the Keystore key too, rendering any leftover ciphertext useless.
    val keyRemoved = runCatching {
      val keyStore = store()
      keyStore.deleteEntry(ALIAS)
      !keyStore.containsAlias(ALIAS)
    }.getOrDefault(false)
    check(!filesRemain || keyRemoved) { "Credential could not be removed" }
  }
}

// Private personal catalog. No provider keys or raw provider responses are
// stored in this client-side queue. Cloudflare authenticates every request.
private class CloudRequestFailure(val status: Int, message: String) : IOException(message)

private suspend fun cloudRequest(path: String, token: String, body: JSONObject? = null): JSONObject =
  withContext(Dispatchers.IO) {
    val connection = URL(WORKER_URL + path).openConnection() as HttpURLConnection
    try {
      connection.instanceFollowRedirects = false
      connection.connectTimeout = 10000
      connection.readTimeout = 30000
      connection.setRequestProperty("Authorization", "Bearer $token")
      connection.setRequestProperty("Accept", "application/json")
      if (body != null) {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        connection.setFixedLengthStreamingMode(bytes.size)
        connection.outputStream.use { it.write(bytes) }
      } else connection.requestMethod = "GET"
      val code = connection.responseCode
      val stream = if (code in 200..299) connection.inputStream else connection.errorStream
      val output = java.io.ByteArrayOutputStream()
      stream?.use {
        val buffer = ByteArray(4096)
        while (true) {
          val n = it.read(buffer)
          if (n < 0) break
          if (output.size() + n > 256000) throw IOException("Database response too large.")
          output.write(buffer, 0, n)
        }
      }
      val data = runCatching { JSONObject(output.toString("UTF-8")) }.getOrNull()
      if (code !in 200..299) {
        val safe = when (code) {
          401, 403 -> "Database access token rejected."
          429 -> when (data?.optString("error")) {
            "Initial daily Keepa discovery budget reached." -> "Daily discovery budget reached. Try after the UTC reset."
            else -> "Waiting for Keepa allowance. Existing candidates remain usable."
          }
          502 -> "Keepa discovery failed. No automatic retry."
          503 -> "Database or Keepa allowance unavailable."
          else -> "Database request failed (HTTP $code)."
        }
        throw CloudRequestFailure(code, safe)
      }
      data ?: throw IOException("Invalid database response.")
    } finally { connection.disconnect() }
  }

private data class CloudObservation(val asin: String, val outcome: String, val observedAt: Long,
  val targetBuyCents: Long? = null, val verified: Boolean = false, val deferReason: String? = null) {
  fun json(): JSONObject = JSONObject().put("asin", asin).put("outcome", outcome)
    .put("observedAt", observedAt).put("targetBuyCents", targetBuyCents ?: JSONObject.NULL)
    .put("identityVerified", verified).put("packVerified", verified)
    .put("qualifies", verified && outcome == "matched")
    .put("deferReason", deferReason ?: JSONObject.NULL)
}

private fun cloudOutcomePriority(outcome: String): Int = when (outcome) {
  "matched" -> 8
  "review" -> 7
  "near_miss" -> 6
  "no_profit" -> 5
  "no_supply" -> 4
  "rejected" -> 3
  "deferred" -> 2
  else -> 1
}

private data class CloudPairFeedback(val asin: String, val listingId: String, val verdict: String) {
  val key: String get() = "$asin|$listingId"
}
private val cloudFeedbackIdPattern = Regex("""v1\|[0-9]{1,20}\|[0-9]{1,20}""")
private fun cloudFeedbackListingId(listing: EbayListing): String? =
  listing.listingId.takeIf { cloudFeedbackIdPattern.matches(it) }

private fun cloudValidAsin(asin: String): Boolean = asin.matches(Regex("[A-Z0-9]{10}"))

private fun cloudStrictMatch(deal: ScannerDeal): Boolean {
  val e = deal.ebay.quantityEvidence
  val a = deal.amazon.quantityEvidence
  return deal.matchConfidence == MatchConfidence.HIGH && deal.ebay.detailed &&
    deal.quantityPlan == null && e.textConfirmed && a.textConfirmed &&
    !e.conflict && !a.conflict && e.count != null && e.count == a.count &&
    !deal.ebay.ambiguousLot && !deal.ebay.choiceListing && !deal.ebay.alternativeListing &&
    !componentPackageRisk(deal.ebay.title) && !componentPackageRisk(deal.amazon.title) &&
    deal.ebay.identityFacts.idKeys.intersect(deal.amazon.identityFacts.idKeys).isNotEmpty() &&
    !manufacturerIdentityConflict(deal.ebay, deal.amazon) &&
    !accessoryHostConflict(deal.ebay, deal.amazon) &&
    !primaryModelConflict(deal.ebay, deal.amazon) &&
    explicitProductVariantReason(deal.ebay, deal.amazon) == null &&
    !explicitSaleCountConflict(deal.ebay, e.count)
}

private val cloudDiscoveryLabels = linkedMapOf(
  "auto" to "Auto mix (recommended)",
  "low_competition" to "Low competition",
  "balanced" to "Balanced demand",
  "scarcity" to "Scarcity",
  "multipack" to "Multi-pack signals"
)
private val cloudDiscoveryRotation = listOf("low_competition", "balanced", "scarcity", "multipack")
private fun cloudDiscoveryDescription(key: String): String = when (key) {
  "low_competition" -> "New price \$40–\$250; 90-day average at least \$40; estimated monthly sales 10+; 1–5 new offers; 90-day average offers at most 8; Amazon out of stock at least 50% of 90 days."
  "balanced" -> "New price \$40–\$200; 90-day average at least \$40; estimated monthly sales 20+; 1–12 new offers; 90-day average offers at most 15."
  "scarcity" -> "New price \$40–\$300; 90-day average at least \$35; estimated monthly sales 5+; 1–3 new offers; new-offer stock gaps at least 20% of 90 days."
  "multipack" -> "New price \$25–\$200; 90-day average at least \$25; estimated monthly sales 10+; 1–12 new offers; 90-day average offers at most 15; catalog package quantity 2+. Strategy-only quantity scans screen for explicit retail packs of 2–24 and research related pack sizes. Not proof of retail packaging."
  else -> "Rotates low competition, balanced demand, scarcity and multi-pack signals, one page per discovery. Each strategy has its own page cursor."
}

// Explicit strategy runs only; ordinary and hybrid scans are never attributed
// to a profile simply because a product also belongs to that profile.
private data class DiscoveryProfileRun(
  val strategy: String, val attempted: Int, val searched: Int, val checked: Int,
  val requests: Int, val qualifying: Int, val products: Int, val review: Int,
  val seconds: Long, val incomplete: Boolean, val bestNet: Double?, val roiSum: Double,
  val relatedSearched: Int = 0, val relatedQualifying: Int = 0
) {
  fun json(): JSONObject = JSONObject().put("strategy", strategy).put("attempted", attempted)
    .put("searched", searched).put("checked", checked).put("requests", requests)
    .put("qualifying", qualifying).put("products", products).put("review", review)
    .put("seconds", seconds).put("incomplete", incomplete)
    .put("bestNet", bestNet ?: JSONObject.NULL).put("roiSum", roiSum)
    .put("relatedSearched", relatedSearched).put("relatedQualifying", relatedQualifying)
  companion object {
    fun read(row: JSONObject): DiscoveryProfileRun? {
      val strategy = row.optString("strategy")
      if (strategy !in cloudDiscoveryRotation) return null
      val attempted = row.optInt("attempted", -1)
      val searched = row.optInt("searched", -1)
      val checked = row.optInt("checked", -1)
      val requests = row.optInt("requests", -1)
      val qualifying = row.optInt("qualifying", -1)
      val products = row.optInt("products", -1)
      val review = row.optInt("review", -1)
      val seconds = row.optLong("seconds", -1)
      val best = row.optDouble("bestNet").takeIf { it.isFinite() && it > 0 }
      val roi = row.optDouble("roiSum", 0.0)
      val relatedSearched = row.optInt("relatedSearched", 0)
      val relatedQualifying = row.optInt("relatedQualifying", 0)
      if (relatedSearched !in 0..30 || relatedQualifying !in 0..qualifying) return null
      if (attempted !in 0..30 || searched !in 0..attempted || checked !in 0..60 ||
          requests < 0 || qualifying !in 0..checked || review !in 0..checked ||
          products < 0 || seconds < 0 || !roi.isFinite()) return null
      return DiscoveryProfileRun(strategy, attempted, searched, checked, requests, qualifying,
        products, review, seconds, row.optBoolean("incomplete"), best, roi, relatedSearched, relatedQualifying)
    }
  }
}

private data class CloudVerifiedRetailQuote(
  val asin: String, val listingId: String, val zip: String, val checkedAt: Long,
  val expiresAt: Long, val landed: Long, val sale: Long, val fees: Long,
  val prep: Long, val buffer: Long, val profit: Long, val minimum: Long,
  val eligibility: String, val packs: Int, val sourceAsin: String, val historical: Boolean,
  val lastAttemptOutcome: String
) {
  companion object {
    fun read(row: JSONObject, now: Long, historical: Boolean = false): CloudVerifiedRetailQuote? {
      val asin = row.optString("asin")
      val id = row.optString("listing_id")
      val zip = row.optString("zip")
      val checkedAt = row.optLong("checked_ms", -1L)
      val expires = row.optLong("expires_ms", -1L)
      val eligibility = row.optString("eligibility")
      val outcome = row.optString("outcome")
      val packs = row.optInt("pack_count", 1)
      val sourceAsin = row.optString("source_asin", asin)
      if (packs !in 1..24 || !cloudValidAsin(sourceAsin) ||
          (historical && (checkedAt < now - 30L * 24 * 60 * 60 * 1000L || row.optInt("historical_only") != 1))) return null
      if (!cloudValidAsin(asin) || !cloudFeedbackIdPattern.matches(id) || !id.endsWith("|0") ||
          !zip.matches(Regex("[0-9]{5}")) || checkedAt <= 0 || checkedAt > now + 60000L ||
          (!historical && expires <= now) || expires <= checkedAt || expires > checkedAt + 2L * 60 * 60 * 1000L ||
          (eligibility != "clear" && eligibility != "approval_required") ||
          outcome != "qualified_$eligibility") return null
      fun cents(key: String): Long? = row.optLong(key, -1L).takeIf { it in 0L..1_000_000_000L }
      val landed = cents("landed_cents") ?: return null
      val sale = cents("sell_cents") ?: return null
      val fees = cents("fee_cents") ?: return null
      val prep = cents("prep_cents") ?: return null
      val buffer = cents("purchase_buffer_cents") ?: return null
      val profit = cents("profit_cents") ?: return null
      val minimum = cents("minimum_profit_cents") ?: return null
      val packMinimum = if (packs > 1) cents("minimum_pack_profit_cents") ?: return null else 0L
      if (profit < packs * packMinimum || sale % packs != 0L || fees % packs != 0L || prep % packs != 0L) return null
      if (landed <= 0 || sale <= 0 || fees <= 0 || minimum <= 0 || profit < minimum ||
          sale - landed - fees - prep - buffer != profit) return null
      return CloudVerifiedRetailQuote(asin,id,zip,checkedAt,expires,landed,sale,fees,prep,buffer,profit,minimum,eligibility,packs,sourceAsin,historical,row.optString("last_attempt_outcome",outcome))
    }
  }
}

private data class CloudAutomationSnapshot(
  val enabled: Boolean, val observedAt: Long, val scoutStatus: String,
  val scoutFinished: Long, val recentNew: Int, val recentSearch: Int, val recentLeads: Int,
  val activeLeads: Int, val verificationEnabled: Boolean, val verificationStatus: String,
  val verificationFinished: Long, val detailChecks: Int, val reviewChecks: Int,
  val belowProfit: Int, val currentClear: Int, val currentApproval: Int,
  val minProfit: Long?, val prep: Long?, val bufferBps: Int?,
  val outcomes: List<Pair<String, Int>>, val deals: List<CloudVerifiedRetailQuote>,
  val recoveryEnabled: Boolean, val recoveryLookups: Int, val recovered: Int, val modelHints: Int, val sealedLots: Int,
  val packMinimum: Long?, val history: List<CloudVerifiedRetailQuote>
) {
  companion object {
    fun read(data: JSONObject): CloudAutomationSnapshot? {
      val scout = data.optJSONObject("continuousDiscovery") ?: return null
      if (scout.optInt("version") < 1) return null
      val now = data.optLong("observedAt", System.currentTimeMillis())
      val verify = scout.optJSONObject("verification")
      val config = verify?.optJSONObject("config")
      val rows = verify?.optJSONArray("allDeals") ?: verify?.optJSONArray("deals") ?: JSONArray()
      val historyRows = verify?.optJSONArray("history") ?: JSONArray()
      val recovery = verify?.optJSONObject("recovery")
      val counts = verify?.optJSONArray("outcomes") ?: JSONArray()
      return CloudAutomationSnapshot(scout.optBoolean("enabled"),now,scout.optString("last_status","not_started"),
        scout.optLong("last_finished_ms"),scout.optInt("last_new_products"),scout.optInt("last_search"),
        scout.optInt("last_leads"),scout.optInt("freshLeads"),
        verify?.optBoolean("enabled") == true,verify?.optString("last_status","not_started") ?: "not_started",
        verify?.optLong("last_finished_ms") ?: 0L,verify?.optInt("last_details") ?: 0,
        verify?.optInt("last_review") ?: 0,verify?.optInt("last_below") ?: 0,
        verify?.optInt("freshClear") ?: 0,verify?.optInt("freshApproval") ?: 0,
        config?.optLong("min",-1L)?.takeIf { it > 0 },config?.optLong("extra",-1L)?.takeIf { it >= 0 },
        config?.optInt("tax",-1)?.takeIf { it >= 0 },
        (0 until minOf(counts.length(), 30)).mapNotNull { n ->
          val row = counts.optJSONObject(n) ?: return@mapNotNull null
          val reason = row.optString("reason").take(100)
          val count = row.optInt("count")
          if (reason.isBlank() || count <= 0) null else reason.replace('_',' ') to count
        },
        (0 until minOf(rows.length(), 20)).mapNotNull { n ->
          rows.optJSONObject(n)?.let { CloudVerifiedRetailQuote.read(it,now) }
        }.distinctBy { it.asin to it.listingId },
        (verify?.optInt("version") ?: 0) >= 2, recovery?.optInt("last_recovery") ?: 0,
        recovery?.optInt("last_recovered") ?: 0, recovery?.optInt("last_model_hints") ?: 0,
        recovery?.optInt("last_bulk") ?: 0, config?.optLong("packMin", -1L)?.takeIf { it >= 0 },
        (0 until minOf(historyRows.length(), 20)).mapNotNull { n ->
          historyRows.optJSONObject(n)?.let { CloudVerifiedRetailQuote.read(it, now, true) }
        }.distinctBy { it.asin to it.listingId })
    }
  }
}

@Composable
private fun CloudAutomationPanel(snapshot: CloudAutomationSnapshot, enabled: Boolean, refresh: () -> Unit) {
  var expanded by remember { mutableStateOf(true) }
  var diagnostics by remember { mutableStateOf(false) }
  var showHistory by remember { mutableStateOf(false) }
  var now by remember { mutableStateOf(System.currentTimeMillis()) }
  LaunchedEffect(snapshot.observedAt) {
    while (true) {
      now = System.currentTimeMillis()
      delay(15000L)
    }
  }
  val active = snapshot.deals.filter { it.expiresAt > now }
  val history = (snapshot.deals.filter { it.expiresAt <= now } + snapshot.history)
    .distinctBy { it.asin to it.listingId }
    .filter { old -> active.none { it.asin == old.asin && it.listingId == old.listingId } }
    .filter { it.checkedAt >= now - 30L * 24 * 60 * 60 * 1000L }
    .sortedByDescending { it.checkedAt }
  val format = DateTimeFormatter.ofPattern("MMM d · h:mm a", Locale.US).withZone(ZoneId.systemDefault())
  fun time(ms: Long): String = if (ms > 0) format.format(Instant.ofEpochMilli(ms)) else "Not run yet"
  fun state(s: String): String = when (s) {
    "ok" -> "Successful"
    "not_started" -> "Pending first run"
    "no_due_targets" -> "No due targets"
    "no_due_leads" -> "No due leads"
    "running" -> "Running"
    else -> s.replace('_',' ').replaceFirstChar { it.uppercaseChar() }
  }
  fun amount(cents: Long): String = money(cents / 100.0)
  val clear = active.count { it.eligibility == "clear" }
  val approval = active.count { it.eligibility == "approval_required" }
  FinderCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
      CompactHeader("Automatic cloud scanner",expanded,{expanded = !expanded},
        if (!snapshot.enabled) "Paused" else "$clear clear · $approval approval")
      if (expanded) {
        Text(if (snapshot.enabled) "Discovery configured · runs independently of your phone" else "Cloud discovery disabled",
          style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
        Text("Discovery: ${state(snapshot.scoutStatus)} · ${time(snapshot.scoutFinished)}",
          style=MaterialTheme.typography.bodySmall)
        Text("Last run: ${snapshot.recentNew} new ASINs · ${snapshot.recentSearch} eBay searches · ${snapshot.recentLeads} sourcing leads",
          style=MaterialTheme.typography.labelSmall)
        Text("${snapshot.activeLeads} unexpired sourcing leads",style=MaterialTheme.typography.labelSmall)
        if (snapshot.verificationEnabled) {
          Text("Exact retail verification: ${state(snapshot.verificationStatus)} · ${time(snapshot.verificationFinished)}",
            style=MaterialTheme.typography.bodySmall)
          Text("Last run: ${snapshot.detailChecks} listing checks · ${snapshot.reviewChecks} unsupported/review · ${snapshot.belowProfit} below profit",
            style=MaterialTheme.typography.labelSmall)
          val settings = listOfNotNull(snapshot.minProfit?.let { "Minimum ${amount(it)}" },
            snapshot.prep?.let { "${amount(it)} prep/inbound per pack" },
            snapshot.bufferBps?.let { "${it / 100.0}% purchase-cost buffer" })
          if (settings.isNotEmpty()) Text(settings.joinToString(" · "),style=MaterialTheme.typography.labelSmall)
          if (snapshot.recoveryEnabled) {
            Text("Recovery: ${snapshot.recoveryLookups} lookups · ${snapshot.recovered} exact recoveries · ${snapshot.modelHints} unverified model hints · ${snapshot.sealedLots} documented lots",
              style=MaterialTheme.typography.labelSmall)
            Text("Original sealed retail packages only. Documented identical lots supported; no splitting or repackaging.",
              style=MaterialTheme.typography.labelSmall)
            snapshot.packMinimum?.let { Text("Lots must also earn ${amount(it)} per retail pack.",style=MaterialTheme.typography.labelSmall) }
          } else Text("One seller-reported sealed retail package. Bulk conversion remains with the normal scanner.",
            style=MaterialTheme.typography.labelSmall)
          Text("Fresh quotes shown: $clear clear · $approval approval required",
            color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.titleSmall)
          if (active.isEmpty()) Text("No fresh qualifying cloud quotes. Discovery continues in the background.",
            style=MaterialTheme.typography.bodySmall)
          for (quote in active) {
            FinderCard(Modifier.fillMaxWidth()) {
              Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text("ASIN ${quote.asin}",style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold)
                if (quote.sourceAsin != quote.asin)
                  Text("Recovered from ASIN ${quote.sourceAsin}",style=MaterialTheme.typography.labelSmall)
                Text("Estimated ${if (quote.packs > 1) "lot" else "net"} profit ${amount(quote.profit)}",
                  color=if (quote.eligibility=="clear") Color(0xFF4BD184) else Color(0xFFFFC653),
                  style=MaterialTheme.typography.titleMedium)
                Text(if (quote.eligibility=="clear") "New-condition listing restriction check: clear"
                  else "Amazon approval required before buying/listing",
                  color=if (quote.eligibility=="clear") Color(0xFF4BD184) else Color(0xFFFFC653),
                  style=MaterialTheme.typography.bodySmall)
                if (quote.packs > 1)
                  Text("${quote.packs} original retail packs · ${money(quote.profit / 100.0 / quote.packs)} profit per pack · ${money(quote.sale / 100.0 / quote.packs)} Amazon price per pack",
                    style=MaterialTheme.typography.labelSmall)
                Text("eBay delivered ${amount(quote.landed)} · total revenue ${amount(quote.sale)} · estimated FBA fees ${amount(quote.fees)}",
                  style=MaterialTheme.typography.labelSmall)
                Text("Prep/inbound ${amount(quote.prep)} · purchase buffer ${amount(quote.buffer)} · ZIP ${quote.zip}",
                  style=MaterialTheme.typography.labelSmall)
                Text("Checked ${time(quote.checkedAt)} · refresh before purchase",
                  style=MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                  ProductLink("Open eBay",canonicalEbayUrl(quote.listingId))
                  ProductLink("Open Amazon","https://www.amazon.com/dp/${quote.asin}")
                }
              }
            }
          }
          if (snapshot.currentClear+snapshot.currentApproval > active.size)
            Text("Showing up to 20 fresh quotes from the most recent refresh.",style=MaterialTheme.typography.labelSmall)
          if (snapshot.recoveryEnabled) {
            CompactHeader("Previous opportunities",showHistory,{showHistory = !showHistory},"${history.size} shown")
            if (showHistory) {
              Text("Past estimates only — not current offers or approval. Recent opportunities are automatically rechecked.",
                style=MaterialTheme.typography.labelSmall,color=Color(0xFFFFC653))
              if (history.isEmpty()) Text("No previous qualifying quotes retained yet.",style=MaterialTheme.typography.bodySmall)
              for (quote in history.take(20)) {
                FinderCard(Modifier.fillMaxWidth()) {
                  Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text("ASIN ${quote.asin}",style=MaterialTheme.typography.titleSmall)
                    Text("Past estimated profit ${amount(quote.profit)} · ${quote.packs} retail pack(s)",style=MaterialTheme.typography.bodySmall)
                    Text("Quote from ${time(quote.checkedAt)} · last recorded outcome: ${quote.lastAttemptOutcome.replace('_',' ')}",
                      style=MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                      ProductLink("Check eBay",canonicalEbayUrl(quote.listingId))
                      ProductLink("Check Amazon","https://www.amazon.com/dp/${quote.asin}")
                    }
                  }
                }
              }
            }
          }
          if (snapshot.outcomes.isNotEmpty()) {
            CompactHeader("Verification outcomes",diagnostics,{diagnostics = !diagnostics})
            if (diagnostics) for ((reason,count) in snapshot.outcomes)
              Text("$count · $reason",style=MaterialTheme.typography.labelSmall)
          }
          Text("Estimates are not guaranteed sales or FBA eligibility. Confirm seller packaging, actual costs and restrictions before purchase.",
            style=MaterialTheme.typography.labelSmall)
        } else Text("Scheduled verification is not enabled yet. Sourcing leads are not deals.",
            style=MaterialTheme.typography.labelSmall)
        Text("Updated ${time(snapshot.observedAt)}",style=MaterialTheme.typography.labelSmall)
        OutlinedButton(onClick=refresh,enabled=enabled,modifier=Modifier.fillMaxWidth()) {Text("Refresh cloud results")}
      }
    }
  }
}

private object CloudIntelligence {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val network = Mutex()
  private var token = ""
  private var loaded = false
  private val pending = linkedMapOf<String, JSONObject>()
  private val retentionMs = 6L * 24 * 60 * 60 * 1000
  var continuousSnapshot by mutableStateOf<CloudAutomationSnapshot?>(null)
    private set
  var connected by mutableStateOf(false)
    private set
  var busy by mutableStateOf(false)
    private set
  var useCandidates by mutableStateOf(true)
    private set
  var autoDiscover by mutableStateOf(false)
    private set
  var discoveryStrategy by mutableStateOf("auto")
    private set
  var discoverySummary by mutableStateOf("")
    private set
  fun updateDiscoveryStrategy(context: Context, value: String) {
    if (value !in cloudDiscoveryLabels) return
    discoveryStrategy = value
    if (value !in cloudDiscoveryRotation) strategyOnly = false
    prefs(context).edit().putString("discoveryStrategy", value).apply()
  }
  var databaseOnly by mutableStateOf(false)
    private set
  fun updateDatabaseOnlyMode(value: Boolean) {
    databaseOnly = value
    if (!value) { replenishmentOnly = false; strategyOnly = false }
  }
  var strategyOnly by mutableStateOf(false)
    private set
  fun updateStrategyOnlyMode(value: Boolean) {
    strategyOnly = value && databaseOnly && databaseVersion >= 5 && discoveryStrategy in cloudDiscoveryRotation
    if (strategyOnly) replenishmentOnly = false
  }
  var profileDue by mutableStateOf<Map<String, Pair<Int, Int>>>(emptyMap())
    private set
  var profileRuns by mutableStateOf<List<DiscoveryProfileRun>>(emptyList())
    private set
  private const val PROFILE_RUN_LIMIT = 50
  fun recordProfileRun(context: Context, run: DiscoveryProfileRun): Boolean {
    if (run.strategy !in cloudDiscoveryRotation || (run.attempted == 0 && run.requests == 0)) return true
    val next = cloudDiscoveryRotation.flatMap { key ->
      ((if (run.strategy == key) listOf(run) else emptyList()) +
        profileRuns.filter { it.strategy == key }).take(PROFILE_RUN_LIMIT)
    }
    val saved = prefs(context).edit().putString("discoveryProfileRuns",
      JSONArray(next.map { it.json() }).toString()).commit()
    if (saved) profileRuns = next
    return saved
  }
  private fun restoreProfileRuns(context: Context) {
    val rows = runCatching { JSONArray(prefs(context).getString("discoveryProfileRuns", "[]") ?: "[]") }.getOrNull()
    profileRuns = if (rows == null) emptyList() else {
      val parsed = (0 until minOf(rows.length(), PROFILE_RUN_LIMIT * cloudDiscoveryRotation.size)).mapNotNull { index ->
        rows.optJSONObject(index)?.let { DiscoveryProfileRun.read(it) }
      }
      cloudDiscoveryRotation.flatMap { key -> parsed.filter { it.strategy == key }.take(PROFILE_RUN_LIMIT) }
    }
  }
  var replenishmentOnly by mutableStateOf(false)
    private set
  fun updateReplenishmentMode(value: Boolean) {
    replenishmentOnly = value && databaseOnly && databaseVersion >= 2
    if (replenishmentOnly) strategyOnly = false
  }
  var feedbackRows by mutableStateOf<Map<String, CloudPairFeedback>>(emptyMap())
    private set
  var feedbackStatus by mutableStateOf("")
    private set
  fun feedbackFor(asin: String, listing: EbayListing): String? =
    if (feedbackRows.isEmpty()) null else cloudFeedbackListingId(listing)?.let { feedbackRows["$asin|$it"]?.verdict }
  fun rejects(asin: String, listing: EbayListing): Boolean = feedbackFor(asin, listing) == "reject"
  var databaseVersion by mutableStateOf(0)
    private set
  var sellerEligibilityVersion by mutableStateOf(0)
    private set
  var sellerEligibilityConfigured by mutableStateOf(false)
    private set
  var sellerEligibilitySummary by mutableStateOf("")
    private set
  var sellerCheckMessage by mutableStateOf("")
    private set
  val canCheckSellerEligibility: Boolean get() = connected && sellerEligibilityVersion >= 1 && sellerEligibilityConfigured
  var learningSummary by mutableStateOf("")
    private set
  var outcomeSummary by mutableStateOf("")
    private set
  var status by mutableStateOf("Connect your private Cloudflare database.")
    private set
  var syncStatus by mutableStateOf("")
    private set
  var productCount by mutableStateOf<Int?>(null)
    private set
  var matchedCount by mutableStateOf(0)
    private set
  var watchCount by mutableStateOf(0)
    private set
  var keepaConfigured by mutableStateOf(false)
    private set
  var budgetText by mutableStateOf("")
    private set
  var pendingCount by mutableStateOf(0)
    private set

  private fun prefs(context: Context) = context.getSharedPreferences("FlipFinderPersonalCatalog", Context.MODE_PRIVATE)
  private fun errorMessage(e: Exception): String =
    if (e is CloudRequestFailure) e.message ?: "Database request failed."
    else "Database connection unavailable. Try Refresh."

  private fun checkAuthentication(e: Exception) {
    if (e is CloudRequestFailure && e.status in listOf(401, 403)) {
      connected = false
      status = "Database access token rejected. Reconnect."
    }
  }
  private fun discardExpired() {
    val oldest = System.currentTimeMillis() - retentionMs
    pending.entries.removeAll { it.value.optLong("observedAt") < oldest }
    pendingCount = pending.size
  }
  private fun loadQueue(context: Context) {
    val saved = runCatching { JSONArray(prefs(context).getString("outbox", "[]") ?: "[]") }.getOrNull() ?: JSONArray()
    for (i in 0 until minOf(saved.length(), 5000)) {
      val row = saved.optJSONObject(i) ?: continue
      val asin = row.optString("asin")
      if (cloudValidAsin(asin)) pending[asin] = row
    }
    discardExpired()
  }
  // A successful commit persists the outbox before attempting remote writes.
  private fun saveQueue(context: Context): Boolean {
    discardExpired()
    while (pending.size > 5000) pending.remove(pending.keys.first())
    pendingCount = pending.size
    return prefs(context).edit().putString("outbox", JSONArray(pending.values.toList()).toString()).commit()
  }

  fun restore(context: Context) {
    if (loaded) return
    loaded = true
    val app = context.applicationContext
    val settings = prefs(app)
    useCandidates = settings.getBoolean("useCandidates", true)
    autoDiscover = settings.getBoolean("autoDiscover", false)
    discoveryStrategy = settings.getString("discoveryStrategy", "auto")?.takeIf { it in cloudDiscoveryLabels } ?: "auto"
    loadQueue(app)
    restoreProfileRuns(app)
    busy = true
    scope.launch {
      try {
        token = withContext(Dispatchers.IO) { CloudCredentialStore.read(app) }.orEmpty()
        if (token.isNotBlank()) {
          network.withLock { refreshLocked() }
          flush(app)
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { checkAuthentication(e); status = errorMessage(e) }
      finally { busy = false }
    }
  }

  private fun updateStatus(data: JSONObject) {
    check(data.optInt("personalDatabaseVersion") >= 1)
    databaseVersion = data.optInt("personalDatabaseVersion")
    continuousSnapshot = CloudAutomationSnapshot.read(data)
    sellerEligibilityVersion = data.optInt("sellerEligibilityVersion", 0)
    sellerEligibilityConfigured = sellerEligibilityVersion >= 1 && data.optBoolean("sellerEligibilityConfigured", false)
    val eligibilityCounts = data.optJSONObject("sellerEligibilityCounts")
    sellerEligibilitySummary = when {
      sellerEligibilityVersion < 1 -> "Deploy the selling-eligibility Worker."
      sellerEligibilityVersion < 2 -> "Update the Worker to retain approval-required database candidates."
      !sellerEligibilityConfigured -> "Add AMAZON_SELLER_ID as a Cloudflare Worker secret."
      else -> "${eligibilityCounts?.optInt("clear") ?: 0} clear · ${eligibilityCounts?.optInt("approval_required") ?: 0} approval required · ${eligibilityCounts?.optInt("restricted") ?: 0} restricted (fresh saved checks)"
    }
    if (databaseVersion < 2) replenishmentOnly = false
    if (databaseVersion < 5) strategyOnly = false
    val dueProfiles = data.optJSONObject("discoveryProfileDue")
    profileDue = if (databaseVersion >= 5 && dueProfiles != null) cloudDiscoveryRotation.associateWith { key ->
      val row = dueProfiles.optJSONObject(key)
      val due = row?.optInt("due") ?: 0
      due to (row?.optInt("fresh") ?: 0)
    } else emptyMap()
    learningSummary = data.optJSONObject("learning")?.let { learning ->
      val fresh = learning.optInt("fresh")
      val active = learning.optInt("active")
      val due = learning.optInt("due")
      val tracked = learning.optInt("replenishment")
      val trackedDue = learning.optInt("replenishment_due")
      val repeated = learning.optInt("repeated_misses")
      val waiting = if (databaseVersion >= 3) "\n${learning.optInt("deferred_cooling")} incomplete attempts cooling down · ${learning.optInt("fresh_due")} due without completed cloud check" else ""
      "$due due now · $fresh without a completed cloud check · ${(active - due).coerceAtLeast(0)} cooling down\n" +
        "$tracked prior-match targets · $trackedDue due for replenishment\n" +
        "$repeated products with consecutive misses" + waiting
    } ?: ""
    discoverySummary = if (databaseVersion >= 4) data.optJSONObject("discoveryProfiles")?.let { profiles ->
      val due = data.optJSONObject("learning")?.optInt("guided_due") ?: 0
      "$due guided candidates due · " + cloudDiscoveryRotation.joinToString(" · ") { key ->
        "${cloudDiscoveryLabels[key]} ${profiles.optInt(key)}"
      }
    }.orEmpty() else ""
    outcomeSummary = data.optJSONObject("byOutcome")?.let { outcomes ->
      "${outcomes.optInt("no_supply")} no matching supply · ${outcomes.optInt("no_profit")} no profit · " +
        "${outcomes.optInt("near_miss")} near miss · ${outcomes.optInt("review")} review"
    } ?: ""
    productCount = data.optInt("products")
    matchedCount = data.optJSONObject("byState")?.optInt("matched") ?: 0
    watchCount = data.optJSONObject("byState")?.optInt("watch") ?: 0
    keepaConfigured = data.optBoolean("keepaConfigured")
    data.optJSONObject("keepaFinderBudget")?.let {
      budgetText = "Keepa discovery budget: ${it.optInt("reserved")}/${it.optInt("limit")} tokens reserved today"
    }
    connected = true
  }

  private suspend fun feedbackLocked() {
    if (databaseVersion < 3) { feedbackRows = emptyMap(); return }
    val rows = cloudRequest("personal/feedback", token).optJSONArray("feedback")
      ?: throw IOException("Missing manual feedback.")
    val next = linkedMapOf<String, CloudPairFeedback>()
    for (i in 0 until rows.length()) {
      val row = rows.optJSONObject(i) ?: throw IOException("Invalid feedback record.")
      val asin = row.optString("asin")
      val id = row.optString("listing_key")
      val verdict = row.optString("verdict")
      if (!cloudValidAsin(asin) || !cloudFeedbackIdPattern.matches(id) ||
        verdict !in listOf("approve", "reject")) throw IOException("Invalid feedback record.")
      val value = CloudPairFeedback(asin, id, verdict)
      next[value.key] = value
    }
    feedbackRows = next.toMap()
  }
  suspend fun requestSellerEligibility(asins: List<String>, cacheOnly: Boolean = false,
    force: Boolean = false): Map<String, SellerEligibility> {
    if (!canCheckSellerEligibility || token.isBlank() || asins.isEmpty()) return emptyMap()
    val clean = asins.map { it.uppercase(Locale.US) }.filter { cloudValidAsin(it) }.distinct()
    if (clean.isEmpty() || clean.size > (if (cacheOnly) 40 else 6)) return emptyMap()
    return network.withLock {
      if (!canCheckSellerEligibility || token.isBlank()) return@withLock emptyMap<String, SellerEligibility>()
      try {
        val data = cloudRequest("personal/eligibility", token, JSONObject().put("asins", JSONArray(clean))
          .put("cacheOnly", cacheOnly).put("force", force))
        if (data.optInt("sellerEligibilityVersion", 0) < 1) return@withLock emptyMap<String, SellerEligibility>()
        if (!data.optBoolean("configured", false)) {
          sellerEligibilityConfigured = false
          sellerEligibilitySummary = "Amazon seller ID is not configured in the Worker."
          return@withLock emptyMap<String, SellerEligibility>()
        }
        val rows = data.optJSONArray("results") ?: return@withLock emptyMap<String, SellerEligibility>()
        val parsed = linkedMapOf<String, SellerEligibility>()
        for (i in 0 until rows.length()) {
          val row = rows.optJSONObject(i) ?: continue
          val asin = row.optString("asin")
          if (asin !in clean) continue
          val evidence = SellerEligibility(row.optString("status", "unknown"), row.optLong("checkedAt", 0L),
            row.optLong("expiresAt", 0L))
          parsed[asin] = if (evidence.currentStatus != "unknown") evidence else SellerEligibility()
        }
        parsed
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { checkAuthentication(e); emptyMap<String, SellerEligibility>() }
    }
  }

  fun checkSellerAsin(value: String) {
    val asin = value.trim().uppercase(Locale.US)
    if (!cloudValidAsin(asin) || !canCheckSellerEligibility || busy || ScanRuntime.scanning) return
    busy = true
    sellerCheckMessage = "Checking $asin with Amazon..."
    scope.launch {
      try {
        val evidence = requestSellerEligibility(listOf(asin), force = true)[asin] ?: SellerEligibility()
        sellerCheckMessage = "$asin · ${evidence.label}"
        // Reclassify the current cards only; never override identity feedback or saved purchase history.
        if (!ScanRuntime.scanning) ScanRuntime.scannerResults = ScanRuntime.scannerResults.map {
          if (it.amazon.asin.equals(asin, true)) it.copy(sellerEligibility = evidence) else it
        }
        if (connected && token.isNotBlank()) {
          try { network.withLock { updateStatus(cloudRequest("personal/status", token)) } }
          catch (e: CancellationException) { throw e }
          catch (e: Exception) { checkAuthentication(e) }
        }
      } finally { busy = false }
    }
  }

  suspend fun refreshFeedbackForScan(): Boolean {
    if (!connected) return true
    return network.withLock {
      try {
        // Refresh eligibility configuration before every scan as well as stored identity feedback.
        try { updateStatus(cloudRequest("personal/status", token)) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          sellerEligibilityConfigured = false
          sellerEligibilitySummary = "Could not refresh eligibility configuration."
          checkAuthentication(e)
          if (!connected) return@withLock false
        }
        if (databaseVersion >= 3) feedbackLocked()
        true
      }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { checkAuthentication(e); feedbackStatus = errorMessage(e); false }
    }
  }
  fun submitFeedback(asin: String, listingId: String, verdict: String) {
    if (!connected || databaseVersion < 3 || busy || ScanRuntime.scanning) return
    busy = true
    feedbackStatus = "Saving comparison feedback..."
    scope.launch {
      try {
        network.withLock {
          val data = cloudRequest("personal/feedback", token, JSONObject()
            .put("asin", asin).put("listingKey", listingId).put("verdict", verdict))
          check(data.optString("verdict") == verdict)
          val updated = feedbackRows.toMutableMap()
          val item = CloudPairFeedback(asin, listingId, verdict)
          if (verdict == "clear") updated.remove(item.key) else updated[item.key] = item
          feedbackRows = updated.toMap()
          feedbackStatus = when (verdict) {
            "approve" -> "Identity approval saved. Price and matching safeguards still apply."
            "reject" -> "Rejected exact ASIN/listing variation. Future scans skip this pair."
            else -> "Comparison feedback cleared."
          }
          refreshLocked()
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { checkAuthentication(e); feedbackStatus = errorMessage(e) }
      finally { busy = false }
    }
  }
  private suspend fun refreshLocked() {
    if (token.isBlank()) return
    updateStatus(cloudRequest("personal/status", token))
    feedbackLocked()
    status = "Database connected."
  }

  fun connect(context: Context, value: String) {
    if (busy) return
    val secret = value.trim()
    if (secret.length !in 20..512 || secret.any { it.code !in 33..126 }) {
      status = "Enter the private FLIPFINDER_ACCESS_TOKEN value."
      return
    }
    val app = context.applicationContext
    busy = true
    scope.launch {
      try {
        network.withLock {
          val data = cloudRequest("personal/status", secret)
          check(data.optInt("personalDatabaseVersion") >= 1)
          withContext(Dispatchers.IO) { CloudCredentialStore.write(app, secret) }
          if (token != secret) ScanRuntime.scannerResults = ScanRuntime.scannerResults.map {
            it.copy(sellerEligibility = SellerEligibility())
          }
          token = secret
          sellerCheckMessage = ""
          feedbackRows = emptyMap()
          updateStatus(data)
          feedbackLocked()
          status = "Database connected."
        }
        flush(app)
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { status = errorMessage(e) }
      finally { busy = false }
    }
  }
  fun refresh(context: Context) {
    if (busy || token.isBlank()) return
    busy = true
    scope.launch {
      try { network.withLock { refreshLocked() }; flush(context.applicationContext) }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { checkAuthentication(e); status = errorMessage(e) }
      finally { busy = false }
    }
  }
  fun disconnect(context: Context) {
    if (busy) return
    busy = true
    scope.launch {
      try {
        network.withLock {
          withContext(Dispatchers.IO) { CloudCredentialStore.forget(context.applicationContext) }
          token = ""; connected = false; databaseOnly = false; replenishmentOnly = false; strategyOnly = false; profileDue = emptyMap()
          continuousSnapshot = null
          databaseVersion = 0; feedbackRows = emptyMap(); feedbackStatus = ""; learningSummary = ""; outcomeSummary = ""; productCount = null; budgetText = ""
          sellerEligibilityVersion = 0; sellerEligibilityConfigured = false; sellerEligibilitySummary = ""; sellerCheckMessage = ""
          ScanRuntime.scannerResults = ScanRuntime.scannerResults.map { it.copy(sellerEligibility = SellerEligibility()) }
          status = "Disconnected. Cloud records are preserved."
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { status = "Could not remove the stored token. Try again." }
      finally { busy = false }
    }
  }
  fun setUse(context: Context, value: Boolean) {
    useCandidates = value
    prefs(context).edit().putBoolean("useCandidates", value).apply()
  }
  fun setAuto(context: Context, value: Boolean) {
    autoDiscover = value
    prefs(context).edit().putBoolean("autoDiscover", value).apply()
  }

  private suspend fun discoverLocked(context: Context, forcedStrategy: String? = null) {
    val settings = prefs(context)
    val guided = databaseVersion >= 4
    val auto = guided && forcedStrategy == null && discoveryStrategy == "auto"
    val rotation = settings.getInt("finderStrategyIndex", 0).coerceIn(0, cloudDiscoveryRotation.lastIndex)
    val key = if (!guided) "legacy" else forcedStrategy ?: if (auto) cloudDiscoveryRotation[rotation] else discoveryStrategy
    val pageKey = if (guided) "finderPage_$key" else "finderPage"
    val page = settings.getInt(pageKey, 0).coerceIn(0, 199)
    val body = JSONObject().put("page", page)
    if (guided) body.put("strategy", key)
    else body.put("minPriceCents", 4000).put("maxPriceCents", 20000)
      .put("minHistoricalPriceCents", 4000).put("minMonthlySold", 10)
    val data = cloudRequest("personal/discover", token, body)
    val count = data.optJSONArray("asins")?.length() ?: 0
    val total = data.optInt("totalResults", -1)
    val fallback = if (count < 50 || page == 199 || (total >= 0 && (page + 1) * 50 >= total)) 0 else page + 1
    val next = data.optInt("nextPage", fallback).coerceIn(0, 199)
    if (guided) check(data.optString("strategy") == key) { "Discovery strategy response did not match." }
    val edit = settings.edit().putInt(pageKey, next)
    if (auto) edit.putInt("finderStrategyIndex", (rotation + 1) % cloudDiscoveryRotation.size)
    edit.apply()
    val profile = if (guided) " · ${cloudDiscoveryLabels[key]}" else ""
    val result = "Keepa$profile: $count candidates · ${data.optInt("newProducts")} new"
    budgetText = "Keepa discovery budget: ${data.optInt("budgetReserved")}/${data.optInt("budgetLimit")} tokens reserved today"
    try { refreshLocked() }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { checkAuthentication(e) }
    status = result + if (data.isNull("tokensLeft")) "" else " · ${data.optInt("tokensLeft")} tokens left"
  }

  fun discover(context: Context) {
    if (busy || !connected || !keepaConfigured) return
    busy = true
    scope.launch {
      try { network.withLock { discoverLocked(context.applicationContext) } }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { checkAuthentication(e); status = errorMessage(e) }
      finally { busy = false }
    }
  }

  suspend fun candidates(context: Context, limit: Int, discover: Boolean, replenish: Boolean = false,
    strategy: String? = null): List<DueCloudProduct>? {
    if (replenish && databaseVersion < 2) return null
    if (strategy != null && (databaseVersion < 5 || strategy !in cloudDiscoveryRotation || replenish || discover)) return null
    if (!connected || token.isBlank() || limit <= 0) return null
    return network.withLock {
      if (discover && keepaConfigured && !ScanRuntime.stopRequested) {
        try { discoverLocked(context) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { checkAuthentication(e); status = errorMessage(e) }
      }
      if (!connected || ScanRuntime.stopRequested) return@withLock null
      try {
        val mode = if (replenish) "replenishment" else "all"
        val suffix = strategy?.let { "&strategy=$it" }.orEmpty()
        val result = cloudRequest("personal/candidates?limit=${limit.coerceIn(1,100)}&mode=$mode$suffix", token)
        if (strategy != null && (result.optString("strategy") != strategy || result.optString("mode") != "all"))
          throw IOException("Worker does not support the selected strategy.")
        if (replenish && result.optString("mode") != "replenishment")
          throw IOException("Worker does not support replenishment mode.")
        val rows = result.optJSONArray("candidates") ?: throw IOException("Missing due products.")
        (0 until rows.length()).mapNotNull { i ->
          val row = rows.optJSONObject(i) ?: return@mapNotNull null
          val asin = row.optString("asin")
          if (!cloudValidAsin(asin)) return@mapNotNull null
          DueCloudProduct(asin, row.optString("source"), row.optInt("check_count") > 0)
        }.distinctBy { it.asin }.take(limit)
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { checkAuthentication(e); status = errorMessage(e); null }
    }
  }

  // A dedicated rotating mix of the four existing Finder profiles. D1 supplies
  // due candidates, not live prices. Refill once, through the same token budget,
  // only when the distinct due pool cannot fill the requested sample.
  suspend fun valueFirstSeeds(context: Context, cap: Int): ValueFirstSeedBatch {
    val settings = prefs(context)
    val size = cloudDiscoveryRotation.size
    val cursor = Math.floorMod(settings.getInt("valueFirstProfileCursorV1", 0), size)
    val order = (0 until size).map { cloudDiscoveryRotation[(cursor + it) % size] }
    val lists = linkedMapOf<String, List<DueCloudProduct>>()
    var failed = 0
    for (profile in order) {
      if (ScanRuntime.stopRequested || !connected) break
      val rows = candidates(context, cap.coerceIn(1, 100), false, strategy = profile)
      if (rows == null) failed++ else lists[profile] = rows
    }
    var refill = "not needed"
    if (lists.values.flatten().distinctBy { it.asin }.size < cap &&
        lists.isNotEmpty() && keepaConfigured && connected && !ScanRuntime.stopRequested) {
      val profile = order.filter { it in lists }.minByOrNull { lists[it]?.size ?: 0 }
      if (profile != null) {
        try {
          network.withLock { discoverLocked(context, forcedStrategy = profile) }
          if (!ScanRuntime.stopRequested) {
            val more = candidates(context, cap.coerceIn(1, 100), false, strategy = profile)
            if (more != null) {
              val before = lists.values.flatten().distinctBy { it.asin }.size
              lists[profile] = more
              val after = lists.values.flatten().distinctBy { it.asin }.size
              refill = "${cloudDiscoveryLabels[profile]} · ${(after - before).coerceAtLeast(0)} additional due"
            } else { failed++; refill = "refill completed; due reload unavailable" }
          }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          checkAuthentication(e)
          refill = "unavailable (existing Keepa budget/connection)"
        }
      }
    }
    val distinct = linkedMapOf<String, DueCloudProduct>()
    for (depth in 0 until (lists.values.maxOfOrNull { it.size } ?: 0)) {
      for (profile in order) {
        val row = lists[profile]?.getOrNull(depth) ?: continue
        distinct.putIfAbsent(row.asin, row)
        if (distinct.size >= cap) break
      }
      if (distinct.size >= cap) break
    }
    if (distinct.isNotEmpty() && !ScanRuntime.stopRequested)
      settings.edit().putInt("valueFirstProfileCursorV1", (cursor + 1) % size).apply()
    return ValueFirstSeedBatch(distinct.values.toList(), lists.mapValues { it.value.size }, failed, refill)
  }

  // Called once at completion/stop, not every checkpoint. A replay uses the
  // same observation timestamp and cannot increment server counts.
  fun record(context: Context, deals: List<ScannerDeal>, criteria: ResultCriteria,
    candidates: Map<String, Long?>, searchedWithoutMatch: Set<String>, observedAt: Long,
    conclusiveChecks: Map<String, String> = emptyMap(), deferredChecks: Map<String, String> = emptyMap()) {
    if (!connected || token.isBlank() || observedAt <= 0L) return
    val app = context.applicationContext
    val rows = linkedMapOf<String, CloudObservation>()
    fun add(row: CloudObservation) {
      if (!cloudValidAsin(row.asin)) return
      val prior = rows[row.asin]
      if (prior == null || cloudOutcomePriority(row.outcome) > cloudOutcomePriority(prior.outcome))
        rows[row.asin] = row
    }
    candidates.forEach { (asin, ceiling) ->
      add(CloudObservation(asin, if (asin in searchedWithoutMatch) "no_supply" else "candidate", observedAt, ceiling))
    }
    conclusiveChecks.forEach { (asin, outcome) ->
      if (outcome in listOf("no_profit", "review", "rejected"))
        add(CloudObservation(asin, outcome, observedAt, candidates[asin]))
    }
    if (databaseVersion >= 3) deferredChecks.forEach { (asin, reason) ->
      add(CloudObservation(asin, "deferred", observedAt, deferReason = reason))
    }
    val qualifying = selectResults(deals, criteria)
      .filter { it.eligibleConfidence && it.basis == EstimateBasis.CURRENT && it.cashSurplus > 0.0 && it.profitPerSale > 0.0 }
      .map { it.amazon.asin to listingKey(it.ebay) }.toSet()
    deals.filter { it.ebay.detailed && !rejects(it.amazon.asin, it.ebay) &&
      functionalComponentConflict(it.ebay.componentEvidence, it.amazon.title) == null &&
      productFormConflict(it.ebay.identityFacts, it.amazon.identityFacts) == null &&
      !refrigeratorModelConflict(it.ebay.title, it.amazon.title) &&
      !retailContentsConflict(it.ebay.title, it.amazon.title, it.ebay.size, it.amazon.size) &&
      (it.quantityPlan == null || !retailPlanConflict(it.ebay.title, it.amazon.title, it.quantityPlan.ebayUnits, it.quantityPlan.amazonUnits, it.ebay.size, it.amazon.size)) }.forEach { deal ->
      val asin = deal.amazon.asin
      if (deal.matchConfidence == MatchConfidence.LOW || deal.sellerEligibility.blocked ||
        (!deal.sellerEligibility.discoverable && deal.profitPerSale > 0.0 && deal.cashSurplus > 0.0)) {
        add(CloudObservation(asin, "review", observedAt, candidates[asin]))
        return@forEach
      }
      val verified = cloudStrictMatch(deal)
      val live = deal.pricing.lowestOffer?.let { deal.atPrice(it.totalPrice, EstimateBasis.CURRENT, it.fulfillment) }
      val qualifies = (asin to listingKey(deal.ebay)) in qualifying
      val outcome = when {
        qualifies && verified -> "matched"
        qualifies || !verified || live == null || !live.hasEstimate -> "review"
        live.cashSurplus > 0.0 -> "near_miss"
        else -> "no_profit"
      }
      add(CloudObservation(asin, outcome, observedAt, candidates[asin], verified && qualifies))
    }
    for (row in rows.values) {
      val old = pending[row.asin]
      val oldAt = old?.optLong("observedAt") ?: 0L
      if (oldAt < row.observedAt || (oldAt == row.observedAt &&
          cloudOutcomePriority(row.outcome) > cloudOutcomePriority(old?.optString("outcome").orEmpty())))
        pending[row.asin] = row.json()
    }
    if (rows.isNotEmpty()) {
      if (!saveQueue(app)) syncStatus = "Local database queue could not be saved."
      else syncStatus = "${pending.size} product outcomes queued."
      scope.launch {
        try { flush(app) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { checkAuthentication(e); syncStatus = "Sync pending · ${errorMessage(e)}" }
      }
    }
  }

  fun noteRecordingFailure() { syncStatus = "Some scan outcomes could not be queued. Existing cloud records are preserved." }

  private suspend fun flush(context: Context): Unit = network.withLock {
    if (!connected || token.isBlank()) return@withLock
    discardExpired()
    var sent = 0
    // Limit each sync pass to 10 bounded batches; remaining rows stay on disk.
    repeat(10) {
      val batch = pending.values.take(40)
      if (batch.isEmpty()) return@repeat
      val data = cloudRequest("personal/record", token, JSONObject().put("products", JSONArray(batch)))
      check(data.optInt("accepted") == batch.size)
      for (row in batch) {
        val asin = row.optString("asin")
        if (pending[asin] === row) pending.remove(asin)
      }
      sent += batch.size
      if (!saveQueue(context)) {
        syncStatus = "Cloud received records; local queue cleanup failed."
        return@withLock
      }
    }
    if (sent > 0) {
      syncStatus = "$sent outcomes synced · ${pending.size} pending"
      refreshLocked()
    }
  }
}

// Per-scan evidence; D1 owns durable, account-scoped caching.
// Three consecutive unavailable live responses suspend further upstream probes
// for this scan. Unknown comparisons remain visible as review only.
private class SellerEligibilitySession {
  private val values = linkedMapOf<String, SellerEligibility>()
  private val cacheProbed = mutableSetOf<String>()
  private val liveRequested = mutableSetOf<String>()
  private val reviewRequested = mutableSetOf<String>()
  private val preflightRequested = linkedSetOf<String>()
  private val skippedBeforePricing = mutableSetOf<String>()
  private var preflightClearPromotions = 0
  private var consecutiveUnknown = 0
  val unavailable: Boolean get() = !CloudIntelligence.canCheckSellerEligibility || consecutiveUnknown >= 3
  val hasUnresolved: Boolean get() = reviewRequested.any { cached(it).currentStatus == "unknown" }

  fun cached(asin: String): SellerEligibility =
    values[asin.uppercase(Locale.US)] ?: SellerEligibility()

  suspend fun prime(asins: List<String>, stop: () -> Boolean) {
    if (!CloudIntelligence.canCheckSellerEligibility) return
    val needed = asins.map { it.uppercase(Locale.US) }.filter { cloudValidAsin(it) && it !in cacheProbed }.distinct()
    for (batch in needed.chunked(40)) {
      if (stop() || !CloudIntelligence.canCheckSellerEligibility) break
      cacheProbed.addAll(batch)
      val rows = CloudIntelligence.requestSellerEligibility(batch, cacheOnly = true)
      for ((asin, evidence) in rows) if (evidence.currentStatus != "unknown") values[asin] = evidence
      if (rows.isEmpty()) break
    }
  }

  fun excludeBeforePricing(asin: String): Boolean {
    if (!cached(asin).blocked) return false
    skippedBeforePricing.add(asin.uppercase(Locale.US))
    return true
  }

  fun noteClearPromotion() { preflightClearPromotions++ }

  // Small account-specific discovery pilot. A live positive-result check
  // still runs for unknown candidates; no brand-wide inference is made.
  // The Worker accepts up to six live ASINs per request. Batches of three
  // keep the request comfortably within the mobile timeout and let us
  // stop on repeated unavailable responses.
  suspend fun preflight(asins: List<String>, stop: () -> Boolean) {
    val candidates = asins.map { it.uppercase(Locale.US) }.filter {
      cloudValidAsin(it) && it !in preflightRequested && cached(it).currentStatus == "unknown"
    }.distinct().take((12 - preflightRequested.size).coerceAtLeast(0))
    for (batch in candidates.chunked(3)) {
      if (stop() || unavailable) break
      preflightRequested.addAll(batch)
      val rows = CloudIntelligence.requestSellerEligibility(batch)
      for (asin in batch) {
        val evidence = rows[asin] ?: SellerEligibility()
        if (evidence.currentStatus == "unknown") consecutiveUnknown++
        else {
          consecutiveUnknown = 0
          values[asin] = evidence
        }
      }
    }
  }

  suspend fun checkPositive(asin: String, stop: () -> Boolean): SellerEligibility {
    val key = asin.uppercase(Locale.US)
    reviewRequested.add(key)
    val prior = cached(key)
    if (prior.currentStatus != "unknown" || stop() || unavailable || !liveRequested.add(key)) return prior
    val evidence = CloudIntelligence.requestSellerEligibility(listOf(key))[key] ?: SellerEligibility()
    if (evidence.currentStatus == "unknown") consecutiveUnknown++ else {
      consecutiveUnknown = 0
      values[key] = evidence
    }
    return evidence
  }

  fun summary(): String {
    val keys = reviewRequested + skippedBeforePricing + preflightRequested
    val counts = keys.groupingBy { cached(it).currentStatus }.eachCount()
    val early = preflightRequested.groupingBy { cached(it).currentStatus }.eachCount()
    return "Selling eligibility (ASINs): ${counts["clear"] ?: 0} clear · ${counts["approval_required"] ?: 0} approval required · ${counts["restricted"] ?: 0} restricted · ${counts["unknown"] ?: 0} unknown · ${skippedBeforePricing.size} outright restrictions screened before pricing (${skippedBeforePricing.count { it !in preflightRequested }} cached, ${skippedBeforePricing.count { it in preflightRequested }} early)" +
      (if (preflightRequested.isNotEmpty() || preflightClearPromotions > 0)
        " · early eligibility: ${preflightRequested.size}/12 ASINs requested, ${early["clear"] ?: 0} clear, ${early["approval_required"] ?: 0} approval required (retained), ${early["restricted"] ?: 0} restricted, ${early["unknown"] ?: 0} unknown; $preflightClearPromotions cached-clear price slots promoted"
      else "") +
      when {
        !CloudIntelligence.canCheckSellerEligibility -> " · not configured or disconnected"
        consecutiveUnknown >= 3 -> " · checks paused after 3 unavailable responses"
        else -> ""
      }
  }
}

@Composable
private fun DiscoveryPerformancePanel(cloud: CloudIntelligence) {
  var expanded by remember { mutableStateOf(false) }
  val runs = cloud.profileRuns
  CompactHeader("Discovery performance", expanded, { expanded = !expanded }, "${runs.size} runs")
  if (!expanded) return
  Text("Last 50 runs per strategy on this device · current-price estimates", style = MaterialTheme.typography.labelSmall)
  cloudDiscoveryRotation.forEach { key ->
    val group = runs.filter { it.strategy == key }
    val due = cloud.profileDue[key]
    val attempts = group.sumOf { it.attempted.toLong() }
    val searched = group.sumOf { it.searched.toLong() }
    val qualified = group.sumOf { it.qualifying.toLong() }
    val requests = group.sumOf { it.requests.toLong() }
    val productHits = group.sumOf { it.products.toLong() }
    val inspected = group.sumOf { it.checked.toLong() }
    val review = group.sumOf { it.review.toLong() }
    val seconds = group.sumOf { it.seconds }
    val best = group.mapNotNull { it.bestNet }.maxOrNull()
    val averageRoi = if (qualified > 0) group.sumOf { it.roiSum } / qualified else null
    val dealYield = if (requests > 0) String.format(Locale.US, "%.2f", 100.0 * qualified / requests) else "—"
    val bestLabel = best?.let { money(it) } ?: "—"
    val roiLabel = averageRoi?.let { percent(it) } ?: "—"
    FinderCard(Modifier.fillMaxWidth()) {
      Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(cloudDiscoveryLabels[key] ?: key, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge)
          Text(due?.let { "${it.first} due" } ?: "— due", style = MaterialTheme.typography.labelSmall)
        }
        if (group.isEmpty()) Text("Not tested yet", style = MaterialTheme.typography.bodySmall)
        else {
          Text("${group.size} runs · ${group.count { it.incomplete }} incomplete · $searched searched / $attempts attempted",
            style = MaterialTheme.typography.labelSmall)
          Text("$qualified qualifying · $productHits matched ASINs · $review review only", style = MaterialTheme.typography.bodySmall)
          if (key == "multipack") Text("Due targets above · related pack variants: ${group.sumOf { it.relatedSearched.toLong() }} searched, ${group.sumOf { it.relatedQualifying.toLong() }} qualifying (included in deals).",
            style = MaterialTheme.typography.labelSmall)
          Text("$inspected listings checked · $requests eBay requests", style = MaterialTheme.typography.labelSmall)
          Text("$dealYield deals / 100 requests · ${seconds / 60}m ${seconds % 60}s total", style = MaterialTheme.typography.labelSmall)
          Text("Best net/pack $bestLabel · Avg ROI $roiLabel",
            style = MaterialTheme.typography.labelSmall)
          val last = group.first()
          Text("Last: ${last.searched} searched" +
            (if (last.relatedSearched > 0) " + ${last.relatedSearched} related" else "") +
            " · ${last.qualifying} deals · ${last.requests} requests" +
            if (last.incomplete) " · incomplete" else "", style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
  Text("Counts are unique within each run; repeats across runs count again. Profiles can overlap and share cooldowns. " +
    "Use the same profit filters when comparing strategies. Estimates are not verified sales.", style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun CloudIntelligencePanel(scanning: Boolean, compatible: Boolean) {
  val context = LocalContext.current
  var expanded by remember { mutableStateOf(false) }
  var enterToken by remember { mutableStateOf(false) }
  var input by remember { mutableStateOf("") }
  var feedbackExpanded by remember { mutableStateOf(false) }
  var feedbackPage by remember { mutableStateOf(0) }
  var eligibilityExpanded by remember { mutableStateOf(false) }
  var eligibilityAsin by remember { mutableStateOf("") }
  LaunchedEffect(Unit) { CloudIntelligence.restore(context) }
  val cloud = CloudIntelligence
  val enabled = !scanning && !cloud.busy
  FinderCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
      CompactHeader("Personal database", expanded, { expanded = !expanded },
        if (cloud.connected) "${cloud.productCount ?: 0} products" else "Not connected")
      if (!expanded && cloud.connected) Text(
        if (cloud.strategyOnly) "${cloudDiscoveryLabels[cloud.discoveryStrategy]} only" else if (cloud.replenishmentOnly) "Replenishment scan selected" else if (cloud.databaseOnly) "Database-only scan selected" else if (cloud.pendingCount > 0) "${cloud.pendingCount} outcomes pending sync" else "Learns from completed scans",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
      if (expanded) {
        Text(cloud.status, style = MaterialTheme.typography.bodySmall)
        if (cloud.syncStatus.isNotBlank()) Text(cloud.syncStatus, style = MaterialTheme.typography.labelSmall)
        if (cloud.connected || cloud.databaseOnly) {
          CompactCheck("Database-only scan", cloud.databaseOnly,
            { cloud.updateDatabaseOnlyMode(it) }, enabled && (compatible || cloud.databaseOnly))
          if (cloud.databaseOnly) Text("Up to 30 due products · 60 eBay searches · 60 listing checks. No category discovery or new Keepa page.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
          if (cloud.databaseOnly && cloud.databaseVersion >= 2) {
            CompactCheck("Replenishment only", cloud.replenishmentOnly,
              { cloud.updateReplenishmentMode(it) }, enabled && compatible)
            if (cloud.replenishmentOnly) Text("Recheck due products with a previous qualifying match; no new candidate discovery.",
              style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
          }
          if (cloud.databaseOnly && cloud.databaseVersion >= 5) {
            CompactCheck("Selected discovery strategy only", cloud.strategyOnly,
              { cloud.updateStrategyOnlyMode(it) }, enabled && compatible && cloud.discoveryStrategy in cloudDiscoveryRotation)
            if (cloud.discoveryStrategy !in cloudDiscoveryRotation)
              Text("Choose a specific discovery strategy below to enable strategy-only scanning.", style = MaterialTheme.typography.labelSmall)
            if (cloud.strategyOnly) Text("${cloudDiscoveryLabels[cloud.discoveryStrategy]} · " +
              (cloud.profileDue[cloud.discoveryStrategy]?.let { "${it.first} due (${it.second} first check)" } ?: "due count unavailable") +
              " · no fallback to other profiles.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            if (cloud.strategyOnly && cloud.discoveryStrategy == "multipack")
              Text("With quantity matching enabled: within the 30 catalog lookup cap, up to 6 searches for related pack sizes. No new Keepa page.", style = MaterialTheme.typography.labelSmall)
          }
          if (cloud.databaseOnly && !compatible) Text("Select Automatic, Hybrid or Amazon-first, and all categories; or turn off database-only.",
            style = MaterialTheme.typography.labelSmall)
        }
        if (cloud.connected) {
          cloud.continuousSnapshot?.let { snapshot -> CloudAutomationPanel(snapshot,enabled) { cloud.refresh(context) } }
          Text("${cloud.matchedCount} verified algorithmic matches · ${cloud.watchCount} watch candidates · ${cloud.pendingCount} pending sync",
            style = MaterialTheme.typography.bodySmall)
          if (cloud.databaseVersion >= 2) {
            if (cloud.learningSummary.isNotBlank()) Text(cloud.learningSummary,
              style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            if (cloud.outcomeSummary.isNotBlank()) Text(cloud.outcomeSummary, style = MaterialTheme.typography.labelSmall)
            Text("Fresh products prioritized above routine retries. Previous matches and near misses receive faster rechecks.",
              style = MaterialTheme.typography.labelSmall)
          }
          CompactHeader("Selling eligibility", eligibilityExpanded, { eligibilityExpanded = !eligibilityExpanded },
            if (cloud.canCheckSellerEligibility) "Configured" else "Not configured")
          if (eligibilityExpanded) {
            Text(cloud.sellerEligibilitySummary, style = MaterialTheme.typography.bodySmall)
            Text("Checks account-level New-condition listing restrictions per ASIN (not separate FBA/FBM eligibility). Outright restrictions are skipped. Approval-required opportunities are included and labeled; obtain approval before purchasing or listing. Unknown status is review only.",
              style = MaterialTheme.typography.labelSmall)
            OutlinedTextField(value = eligibilityAsin, onValueChange = {
              eligibilityAsin = it.uppercase(Locale.US).filter { c -> c.isLetterOrDigit() }.take(10)
            }, label = { Text("Amazon ASIN") }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = enabled)
            TextButton(onClick = { cloud.checkSellerAsin(eligibilityAsin) },
              enabled = enabled && cloud.canCheckSellerEligibility && cloudValidAsin(eligibilityAsin)) {
              Text("Check selling eligibility")
            }
            if (cloud.sellerCheckMessage.isNotBlank()) Text(cloud.sellerCheckMessage,
              color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
          }
          if (cloud.databaseVersion >= 3) {
            CompactHeader("Match feedback", feedbackExpanded, { feedbackExpanded = !feedbackExpanded },
              "${cloud.feedbackRows.size} decisions")
            if (feedbackExpanded) {
              if (cloud.feedbackStatus.isNotBlank()) Text(cloud.feedbackStatus, style = MaterialTheme.typography.labelSmall)
              Text("Approve or reject only product identity. Use selling eligibility for Amazon restrictions; clear any earlier rejection that was solely due to restricted selling.",
                style = MaterialTheme.typography.labelSmall)
              val decisions = cloud.feedbackRows.values.toList()
              val last = ((decisions.size - 1).coerceAtLeast(0)) / 10
              val page = feedbackPage.coerceIn(0,last)
              decisions.drop(page * 10).take(10).forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text("${item.asin} · ${item.listingId.replace("v1|", "")}\n${item.verdict}",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                  TextButton(onClick = { cloud.submitFeedback(item.asin, item.listingId, "clear") },
                    enabled = enabled) { Text("Clear") }
                }
              }
              if (last > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { feedbackPage = (page - 1).coerceAtLeast(0) }, enabled = page > 0) { Text("Previous") }
                Text("${page + 1}/${last + 1}", style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = { feedbackPage = (page + 1).coerceAtMost(last) }, enabled = page < last) { Text("Next") }
              }
            }
          }
          Text("Matches are not verified sales. Cloud discovery does not establish profit.",
            style = MaterialTheme.typography.labelSmall)
          if (cloud.budgetText.isNotBlank()) Text(cloud.budgetText, style = MaterialTheme.typography.labelSmall)
          CompactCheck("Prioritize due database products", cloud.useCandidates,
            { cloud.setUse(context, it) }, enabled && !cloud.databaseOnly)
          if (!compatible) Text("Database targets are used in automatic Hybrid or Amazon-first searches with all categories selected. Other searches still record results.",
            style = MaterialTheme.typography.labelSmall)
          CompactCheck("Discover one Keepa page at scan start", cloud.autoDiscover,
            { cloud.setAuto(context, it) }, enabled && cloud.useCandidates && cloud.keepaConfigured && !cloud.databaseOnly)
          if (cloud.databaseVersion >= 4) {
            Text("Discovery strategy", style = MaterialTheme.typography.labelMedium)
            CompactDropdown(cloud.discoveryStrategy, cloudDiscoveryLabels.keys.toList(),
              { cloud.updateDiscoveryStrategy(context, it) }, label = { cloudDiscoveryLabels[it] ?: it },
              enabled = enabled && (cloud.keepaConfigured || cloud.databaseVersion >= 5))
            Text(cloudDiscoveryDescription(cloud.discoveryStrategy), style = MaterialTheme.typography.labelSmall)
            if (cloud.discoverySummary.isNotBlank()) Text(cloud.discoverySummary,
              style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text("Up to 50 candidates per page. Profile counts can overlap; all matches still require live verification.",
              style = MaterialTheme.typography.labelSmall)
          } else {
          Text("Keepa discovery: up to 50 ASINs; current price \$40–\$200, 90-day average new price at least \$40, estimated monthly sales 10+. Finder budget and token reserve enforced by Worker.",
            style = MaterialTheme.typography.labelSmall)
          }
          if (cloud.databaseVersion >= 5 || cloud.profileRuns.isNotEmpty()) DiscoveryPerformancePanel(cloud)
          OutlinedButton(onClick = { cloud.discover(context) }, enabled = enabled && cloud.keepaConfigured,
            modifier = Modifier.fillMaxWidth()) { Text("Discover candidates") }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { cloud.refresh(context) }, enabled = enabled) { Text("Refresh & sync") }
            TextButton(onClick = { cloud.disconnect(context) }, enabled = enabled) { Text("Disconnect") }
          }
          if (cloud.continuousSnapshot == null) Text("Unattended cloud scanning is not enabled in this Worker version.", style = MaterialTheme.typography.labelSmall)
        } else {
          OutlinedButton(onClick = { input = ""; enterToken = true }, enabled = enabled,
            modifier = Modifier.fillMaxWidth()) { Text("Connect database") }
          if (cloud.pendingCount > 0) Text("${cloud.pendingCount} outcomes retained locally.", style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
  if (enterToken) AlertDialog(
    onDismissRequest = { input = ""; enterToken = false },
    title = { Text("Connect personal database") },
    text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text("Enter the FLIPFINDER_ACCESS_TOKEN you created in Cloudflare. Not your Keepa API key.")
      OutlinedTextField(value = input, onValueChange = { input = it }, singleLine = true,
        label = { Text("Private access token") },
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    } },
    confirmButton = { TextButton(onClick = { cloud.connect(context, input); input = ""; enterToken = false },
      enabled = input.trim().length in 20..512) { Text("Connect") } },
    dismissButton = { TextButton(onClick = { input = ""; enterToken = false }) { Text("Cancel") } }
  )
}

// Finish a manually started request if the panel is collapsed. Reopening it
// or changing the period uses the same session result, without another charge.
private object KeepaHistorySession {
  private var credential = ""
  var version by mutableStateOf(0)
    private set
  var connected by mutableStateOf(false)
    private set
  var tokensLeft by mutableStateOf<Int?>(null)
    private set
  val histories = mutableStateMapOf<String, KeepaHistory>()
  val sellerProfiles = mutableStateMapOf<String, KeepaSellerProfile>()
  private val sellerCheckedAt = mutableStateMapOf<String, Long>()
  var sellersLoading by mutableStateOf(false)
    private set
  var sellerMessage by mutableStateOf("")
    private set
  private var sellerJob: Job? = null
  fun pendingSellers(ids: List<String>): List<String> {
    val now = System.currentTimeMillis()
    return ids.filter(::validKeepaSellerId).distinct().filter { id ->
      val checked = sellerCheckedAt[id]
      checked == null || now-checked >= (if (sellerProfiles[id] != null) DAY_MS else 60*60*1000L)
    }
  }
  fun loadSellers(ids: List<String>, manual: Boolean = false) {
    if (!connected || sellersLoading) return
    val pending = pendingSellers(ids)
    if (pending.isEmpty()) return
    val generation = version
    val key = credential
    sellersLoading = true
    sellerMessage = ""
    sellerJob = scope.launch {
      try {
        lock.withLock {
          if (SystemClock.elapsedRealtime() < retryAfter)
            throw KeepaReadFailure("Keepa tokens refilling. Tap Load seller names later.")
          val batch = pending.take(minOf(10, tokensLeft?.coerceAtLeast(if (manual) 1 else 0) ?: 10))
          if (batch.isEmpty()) throw KeepaReadFailure("Keepa tokens low. Tap Load seller names later.")
          val result = requestKeepaSellers(batch, key)
          if (version == generation) {
            result.tokensLeft?.let { tokensLeft = it }
            val now = System.currentTimeMillis()
            batch.forEach { id ->
              sellerCheckedAt[id] = now
              result.profiles[id]?.let { sellerProfiles[id] = it }
            }
            while (sellerCheckedAt.size > 400) {
              val oldest = sellerCheckedAt.entries.minByOrNull { it.value }?.key ?: break
              sellerCheckedAt.remove(oldest); sellerProfiles.remove(oldest)
            }
          }
        }
      } catch (e: CancellationException) { throw e }
      catch (e: KeepaReadFailure) {
        if (version == generation) {
          sellerMessage = e.publicMessage
          e.tokens?.let { tokensLeft = it }
          if (e.retryMs > 0) retryAfter = SystemClock.elapsedRealtime()+e.retryMs
        }
      } catch (_: Exception) {
        if (version == generation) sellerMessage = "Seller lookup unavailable. Try again."
      } finally {
        if (version == generation) { sellersLoading = false; sellerJob = null }
      }
    }
  }
  val loading = mutableStateMapOf<String, Boolean>()
  val errors = mutableStateMapOf<String, String>()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val lock = Mutex()
  private val jobs = mutableMapOf<String, Job>()
  private val order = mutableListOf<String>()
  private var retryAfter = 0L
  var storageInitialized by mutableStateOf(false)
    private set
  var storageBusy by mutableStateOf(false)
    private set
  var storageMessage by mutableStateOf("")
    private set

  // Restore only when a history panel is opened. This neither blocks app
  // startup nor starts any background requests for unseen products.
  fun restore(context: Context) {
    if (storageInitialized || storageBusy) return
    storageBusy = true
    val appContext = context.applicationContext
    scope.launch {
      try {
        val saved = withContext(Dispatchers.IO) { KeepaCredentialStore.read(appContext) }
        if (!saved.isNullOrBlank()) setKey(saved)
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        storageMessage = "Saved Keepa key could not be unlocked. Enter it again to reconnect."
      } finally {
        storageInitialized = true
        storageBusy = false
      }
    }
  }

  fun save(context: Context, value: String) {
    if (!storageInitialized || storageBusy) return
    val trimmed = value.trim()
    if (trimmed.isEmpty() || trimmed.length > 512) return
    storageBusy = true
    storageMessage = ""
    val appContext = context.applicationContext
    scope.launch {
      try {
        withContext(Dispatchers.IO) { KeepaCredentialStore.write(appContext, trimmed) }
        setKey(trimmed)
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        storageMessage = "Unable to securely save the key. Try again."
      } finally {
        storageBusy = false
      }
    }
  }

  fun disconnect(context: Context) {
    if (!storageInitialized || storageBusy) return
    storageBusy = true
    storageMessage = ""
    val appContext = context.applicationContext
    scope.launch {
      try {
        withContext(Dispatchers.IO) { KeepaCredentialStore.forget(appContext) }
        setKey("")
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        storageMessage = "Unable to remove the saved key. Try Disconnect again."
      } finally {
        storageBusy = false
      }
    }
  }

  private fun setKey(value: String) {
    version++
    jobs.values.toList().forEach { it.cancel() }
    jobs.clear()
    sellerJob?.cancel()
    sellerJob = null
    sellersLoading = false
    sellerMessage = ""
    sellerProfiles.clear()
    sellerCheckedAt.clear()
    histories.clear()
    loading.clear()
    errors.clear()
    order.clear()
    retryAfter = 0L
    tokensLeft = null
    credential = value.trim()
    connected = credential.isNotBlank()
  }
  fun load(rawAsin: String, force: Boolean = false, stock: Boolean = false) {
    val asin = rawAsin.uppercase(Locale.US)
    if (!connected || !asin.matches(Regex("[A-Z0-9]{10}")) ||
      loading[asin] == true || !force && (histories.containsKey(asin) || errors.containsKey(asin))) return
    val key = credential
    val includeStock = stock
    val generation = version
    if (SystemClock.elapsedRealtime() < retryAfter) {
      errors[asin] = "Keepa is refilling its token allowance. Try again shortly."
      return
    }
    errors.remove(asin)
    loading[asin] = true
    // New requests are serialized; every requested ASIN is explicit.
    jobs[asin] = scope.launch {
      try {
        val history = lock.withLock {
          if (SystemClock.elapsedRealtime() < retryAfter)
            throw KeepaReadFailure("Keepa is refilling its token allowance. Try again shortly.")
          requestKeepaHistory(asin, key, includeStock, refresh = force)
        }
        if (version == generation) {
          histories[asin] = history
          tokensLeft = history.tokensLeft
          order.remove(asin)
          order.add(asin)
          while (order.size > 12) histories.remove(order.removeAt(0))
        }
      } catch (e: CancellationException) { throw e }
      catch (e: KeepaReadFailure) {
        if (version == generation) {
          errors[asin] = e.publicMessage
          e.tokens?.let { tokensLeft = it }
          if (e.retryMs > 0) retryAfter = SystemClock.elapsedRealtime() + e.retryMs
        }
      } catch (e: Exception) {
        // Exception messages may contain the request URL (and credential).
        if (version == generation) errors[asin] = "Could not load Keepa history. Check the connection and try again."
      } finally {
        if (version == generation) {
          loading.remove(asin)
          jobs.remove(asin)
        }
      }
    }
  }
}

@Composable
private fun KeepaHistoryPanel(rawAsin: String, period: HistoryPeriod) {
  val asin = rawAsin.uppercase(Locale.US)
  val context = LocalContext.current
  var keyDialog by remember { mutableStateOf(false) }
  val generation = KeepaHistorySession.version
  val history = KeepaHistorySession.histories[asin]
  val loading = KeepaHistorySession.loading[asin] == true
  val error = KeepaHistorySession.errors[asin]
  LaunchedEffect(Unit) { KeepaHistorySession.restore(context) }
  LaunchedEffect(asin, generation) { KeepaHistorySession.load(asin) }
  DisableSelection {
    if (KeepaHistorySession.storageMessage.isNotBlank()) {
      Text(KeepaHistorySession.storageMessage, color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.labelSmall)
    }
    if (!KeepaHistorySession.storageInitialized || KeepaHistorySession.storageBusy) {
      LinearProgressIndicator(Modifier.fillMaxWidth())
      Text(if (KeepaHistorySession.storageInitialized) "Updating saved Keepa key…"
        else "Checking saved Keepa key…", style = MaterialTheme.typography.labelSmall)
    } else if (!KeepaHistorySession.connected) {
      Text("Connect an existing Keepa API key to load actual historical prices and rank.",
        style = MaterialTheme.typography.bodySmall)
      Text("The key is encrypted and saved on this device for future sessions. Historical data is not recorded locally.",
        style = MaterialTheme.typography.labelSmall)
      OutlinedButton(onClick = { keyDialog = true }) { Text("Connect Keepa") }
    } else {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Keepa" + (KeepaHistorySession.tokensLeft?.let { " · $it tokens left" } ?: ""),
          style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { keyDialog = true }) { Text("Change key") }
        TextButton(onClick = { KeepaHistorySession.disconnect(context) }) { Text("Disconnect") }
      }
      if (loading) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Loading actual historical data…", style = MaterialTheme.typography.labelSmall)
      }
      if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { KeepaHistorySession.load(asin, true) }, enabled = !loading) { Text("Retry") }
      }
      if (history == null && error == null && !loading) {
        TextButton(onClick = { KeepaHistorySession.load(asin, true) }) { Text("Load historical data") }
      }
      if (history != null) {
        MarketHistoryChart(asin, period, history)
        TextButton(onClick = { KeepaHistorySession.load(asin, true) }, enabled = !loading) { Text("Refresh historical data") }
      }
      Text("Uncached historical requests with FBA/FBM can use 5–12 tokens. Switching time ranges does not request data again.",
        style = MaterialTheme.typography.labelSmall)
    }
    if (keyDialog) KeepaKeyDialog { keyDialog = false }
  }
}

@Composable
private fun KeepaKeyDialog(onDismiss: () -> Unit) {
  val context = LocalContext.current
  var draftKey by remember { mutableStateOf("") }
  AlertDialog(onDismissRequest = { draftKey = ""; onDismiss() },
    title = { Text("Connect Keepa") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Enter your existing key once. It will be encrypted and remembered on this device. Disconnect removes the saved key. Do not share it in screenshots or messages.")
        OutlinedTextField(value = draftKey, onValueChange = { draftKey = it },
          label = { Text("API key") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
          visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
      }
    },
    confirmButton = {
      TextButton(onClick = {
        KeepaHistorySession.save(context, draftKey)
        draftKey = ""; onDismiss()
      }, enabled = draftKey.trim().length in 1..512 && !KeepaHistorySession.storageBusy) { Text("Connect") }
    },
    dismissButton = { TextButton(onClick = { draftKey = ""; onDismiss() }) { Text("Cancel") } })
}

@Composable
private fun KeepaConnectionSettings() {
  val context = LocalContext.current
  var keyDialog by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { KeepaHistorySession.restore(context) }
  Text("Keepa", style = MaterialTheme.typography.titleMedium)
  if (KeepaHistorySession.storageMessage.isNotBlank())
    Text(KeepaHistorySession.storageMessage, style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.error)
  when {
    !KeepaHistorySession.storageInitialized || KeepaHistorySession.storageBusy ->
      LinearProgressIndicator(Modifier.fillMaxWidth())
    KeepaHistorySession.connected -> {
      MetricLine("API key", "Saved on this device", color = MaterialTheme.colorScheme.tertiary)
      MetricLine("Last reported tokens", KeepaHistorySession.tokensLeft?.toString() ?: "Not checked yet")
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { keyDialog = true }, modifier = Modifier.weight(1f)) {
          Text("Change key")
        }
        OutlinedButton(onClick = { KeepaHistorySession.disconnect(context) }, modifier = Modifier.weight(1f)) {
          Text("Disconnect")
        }
      }
    }
    else -> OutlinedButton(onClick = { keyDialog = true }, modifier = Modifier.fillMaxWidth()) {
      Text("Connect Keepa")
    }
  }
  Text("Opening settings does not request historical data or consume tokens. The balance is from the last Keepa response.",
    style = MaterialTheme.typography.labelSmall)
  if (keyDialog) KeepaKeyDialog { keyDialog = false }
}

// Preserve the last known change at the left edge only if its tracked interval
// reaches this window. Do not fill any time after the last provider update.
private fun clipMarketEvents(events: List<MarketEvent>, start: Long, end: Long): List<MarketEvent> {
  val sorted = events.sortedBy { it.timestamp }
  val visible = sorted.filter { it.timestamp in start..end }
  val earlier = sorted.lastOrNull { it.timestamp < start }
  val afterStart = sorted.firstOrNull { it.timestamp >= start }
  val baseline = earlier?.takeIf { afterStart != null && afterStart.timestamp > start &&
    (afterStart.kind != MarketKind.RANK || afterStart.value == null || it.category == afterStart.category) }
    ?.copy(timestamp = start)
  return listOfNotNull(baseline) + visible
}

@Composable
private fun MarketHistoryChart(asin: String, period: HistoryPeriod,
  history: KeepaHistory) {
  val now = remember(history, period) { System.currentTimeMillis() }
  val start = period.days?.let { now - it.toLong() * DAY_MS }
    ?: history.events.minOfOrNull { it.timestamp } ?: now - DAY_MS
  val end = maxOf(now, start + 1L)
  val series = remember(history, start, end) {
    MarketKind.values().filter { it != MarketKind.LOWEST }.associateWith { kind ->
      clipMarketEvents(history.events.filter { it.kind == kind }, start, end)
    }
  }
  val token = remember(asin) { Any() }
  var selected by remember(asin, period) { mutableStateOf<Long?>(null) }
  DisposableEffect(token, period) {
    onDispose { if (MarketUi.activeChart === token) MarketUi.activeChart = null }
  }
  val cursor = selected.takeIf { MarketUi.activeChart === token }
  val plotted = remember(series) { series.values.flatten().filter { it.value != null } }
  val prices = remember(plotted) { plotted.filter { it.kind != MarketKind.RANK }.mapNotNull { it.value } }
  val ranks = remember(plotted) { plotted.filter { it.kind == MarketKind.RANK }.mapNotNull { it.value } }
  val priceMin = prices.minOrNull() ?: 0.0
  val priceMax = prices.maxOrNull() ?: 1.0
  val pPad = maxOf((priceMax-priceMin)*0.1, priceMax*0.025, 0.5)
  val pLow = (priceMin-pPad).coerceAtLeast(0.0)
  val pHigh = maxOf(priceMax+pPad,pLow+1.0)
  val rankMin = ranks.minOrNull() ?: 0.0
  val rankMax = ranks.maxOrNull() ?: 1.0
  val rPad = maxOf((rankMax-rankMin)*0.1,rankMax*0.025,1.0)
  val rLow = (rankMin-rPad).coerceAtLeast(0.0)
  val rHigh = maxOf(rankMax+rPad,rLow+1.0)
  fun displayed(kind: MarketKind): MarketEvent? {
    val events = series[kind].orEmpty()
    val index = if (cursor == null) events.lastIndex else events.binarySearch { it.timestamp.compareTo(cursor) }
      .let { if (it >= 0) it else -it - 2 }
    val point = events.getOrNull(index)
    // No claim of a price after its last known observation or in an explicit gap.
    if (cursor != null && point != null && point.timestamp != cursor) {
      val next = events.getOrNull(index + 1)
      if (next == null || (next.value != null && !connectedEvents(point,next))) return null
    }
    return point?.takeIf { it.value != null }
  }
  val grid = MaterialTheme.colorScheme.outlineVariant
  val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
  DisableSelection {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
          for (kind in listOf(MarketKind.AMAZON, MarketKind.FBM)) {
            Text("● ${kind.label}  ${displayed(kind)?.value?.let { money(it) } ?: "—"}", color = kind.color,
              style = MaterialTheme.typography.labelLarge)
          }
        }
        Column(Modifier.weight(1f)) {
          Text("● FBA  ${displayed(MarketKind.FBA)?.value?.let { money(it) } ?: "—"}", color = MarketKind.FBA.color,
            style = MaterialTheme.typography.labelLarge)
          Text("● Rank  ${displayed(MarketKind.RANK)?.value?.let { "#%,d".format(Locale.US,it.toLong()) } ?: "—"}",
            color = MarketKind.RANK.color, style = MaterialTheme.typography.labelLarge)
        }
      }
      if (plotted.isEmpty()) {
        Text("No historical prices or ranks returned for this period.", style = MaterialTheme.typography.bodySmall)
      } else {
        Canvas(Modifier.fillMaxWidth().height(205.dp).pointerInput(token, period, start, end) {
          fun choose(x: Float) {
            val left = 44.dp.toPx()
            val width = (size.width - left - 54.dp.toPx()).coerceAtLeast(1f)
            val at = start + ((end-start).toDouble() * ((x-left)/width).toDouble().coerceIn(0.0,1.0)).toLong()
            selected = at
            MarketUi.activeChart = token
          }
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            choose(down.position.x)
            while (true) {
              val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
              if (!change.pressed) break
              change.consume()
              choose(change.position.x)
            }
          }
        }) {
          val left = 44.dp.toPx()
          val top = 8.dp.toPx()
          val width = (size.width-left-54.dp.toPx()).coerceAtLeast(1f)
          val height = (size.height-top-25.dp.toPx()).coerceAtLeast(1f)
          fun x(t: Long): Float = left + width * ((t-start).toDouble()/(end-start)).toFloat().coerceIn(0f,1f)
          fun y(kind: MarketKind, v: Double): Float {
            val lo = if (kind == MarketKind.RANK) rLow else pLow
            val hi = if (kind == MarketKind.RANK) rHigh else pHigh
            return top + height * (1f - ((v-lo)/(hi-lo)).toFloat().coerceIn(0f,1f))
          }
          val stroke = 1.dp.toPx()
          val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.dp.toPx(); color = labelColor.toArgb()
          }
          drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            for (i in 0..4) {
              val frac = i/4f
              val yy = top+height*frac
              drawLine(grid, Offset(left,yy),Offset(left+width,yy),strokeWidth=stroke)
              paint.color = labelColor.toArgb(); paint.textAlign = AndroidPaint.Align.LEFT
              if (prices.isNotEmpty()) native.drawText("$" +
                (if (pHigh-pLow < 10.0) "%.2f" else "%.0f").format(Locale.US,pHigh-(pHigh-pLow)*frac),
                0f,yy+3.dp.toPx(),paint)
              paint.color = MarketKind.RANK.color.toArgb()
              if (ranks.isNotEmpty()) {
                val value = rHigh-(rHigh-rLow)*frac
                native.drawText(if (rHigh >= 10000) (if (rHigh-rLow < 5000) "#%.1fk" else "#%.0fk").format(Locale.US,value/1000)
                  else "#%.0f".format(Locale.US,value),
                  left+width+4.dp.toPx(),yy+3.dp.toPx(),paint)
              }
            }
            for (i in 0..4) {
              val xx = left+width*i/4f
              drawLine(grid,Offset(xx,top),Offset(xx,top+height),strokeWidth=stroke)
              if (i % 2 == 0) {
                val day = start + (end-start)*i/4
                val date = DateTimeFormatter.ofPattern(if (end-start > 365L*DAY_MS) "MMM yyyy" else "MMM d",Locale.US)
                  .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(day))
                paint.textAlign=AndroidPaint.Align.CENTER; paint.color=labelColor.toArgb()
                native.drawText(date,xx,top+height+15.dp.toPx(),paint)
              }
            }
          }
          series.forEach { (kind, events) ->
            for ((a,b) in events.zipWithNext()) {
              val av = a.value ?: continue
              // A known price persists until the next recorded change, including
              // an explicit unavailable event. Never draw across a category change.
              if (b.value != null && !connectedEvents(a,b)) continue
              val ax=x(a.timestamp); val bx=x(b.timestamp); val ay=y(kind,av)
              if (kind == MarketKind.AMAZON) {
                val fill=Path().apply { moveTo(ax,top+height); lineTo(ax,ay); lineTo(bx,ay); lineTo(bx,top+height); close() }
                drawPath(fill,kind.color.copy(alpha=0.16f))
              }
              drawLine(kind.color,Offset(ax,ay),Offset(bx,ay),strokeWidth=2.dp.toPx())
              b.value?.let { drawLine(kind.color,Offset(bx,ay),Offset(bx,y(kind,it)),strokeWidth=2.dp.toPx()) }
            }
            // Isolated observations remain visible without inventing a trend.
            events.forEachIndexed { i, e ->
              if (e.value != null && (i == 0 || !connectedEvents(events[i-1],e)) &&
                (i == events.lastIndex || !connectedEvents(e,events[i+1])))
                drawCircle(kind.color,2.5.dp.toPx(),Offset(x(e.timestamp),y(kind,e.value)))
            }
          }
          if (cursor != null) {
            val xx=x(cursor)
            drawLine(labelColor,Offset(xx,top),Offset(xx,top+height),strokeWidth=1.dp.toPx())
            series.keys.forEach { kind ->
              displayed(kind)?.value?.let { drawCircle(kind.color,4.dp.toPx(),Offset(xx,y(kind,it))) }
            }
          }
        }
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(period.days?.let { "$it days ago" } ?: "Earliest", style = MaterialTheme.typography.labelSmall)
        Text(if (history.categoryKnown) "${observedDrops(series[MarketKind.RANK].orEmpty())} rank drops"
          else "Rank drops unknown", color = MarketKind.RANK.color, style = MaterialTheme.typography.labelSmall)
        Text("Today", style = MaterialTheme.typography.labelSmall)
      }
      if (cursor != null) Text(timeLabel(cursor), modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
      Text("Source: Keepa · Amazon US", style = MaterialTheme.typography.labelMedium)
      history.updatedAt?.let { Text("Price and main-rank data updated: ${timeLabel(it)}", style = MaterialTheme.typography.labelSmall) }
      history.offersUpdatedAt?.let { Text("FBA/FBM data updated: ${timeLabel(it)}", style = MaterialTheme.typography.labelSmall) }
      Text("Rank drops are not confirmed sales. No line is drawn after a series' last known update or through unavailable data.",
        style = MaterialTheme.typography.labelSmall)
    }
  }
}

private fun parseMarketImport(text: String, product: AmazonProduct): List<MarketEvent> {
  val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
  require(lines.size in 1..10001) { "Enter at most 10,000 rows." }
  val rows = if (lines.first().trim().equals("timestamp,amazon,fba,fbm,rank,lowest",true)) lines.drop(1) else lines
  require(rows.isNotEmpty()) { "No data rows." }
  val now = System.currentTimeMillis()
  val kinds = listOf(MarketKind.AMAZON,MarketKind.FBA,MarketKind.FBM,MarketKind.RANK,MarketKind.LOWEST)
  val seen = mutableSetOf<Long>()
  return rows.flatMapIndexed { index, line ->
    val cells = line.split(",").map { it.trim() }
    require(cells.size == 6) { "Row ${index+1}: expected 6 columns." }
    val timestamp = runCatching { Instant.parse(cells[0]).toEpochMilli() }.getOrElse {
      runCatching { java.time.LocalDate.parse(cells[0]).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }
        .getOrElse { throw IllegalArgumentException("Row ${index+1}: use ISO date/time.") }
    }
    require(timestamp in 1..now && seen.add(timestamp)) { "Row ${index+1}: invalid or repeated timestamp." }
    kinds.mapIndexed { i, kind ->
      val cell = cells[i+1]
      val value = if (cell.isBlank() || cell == "-") null else cell.toDoubleOrNull()?.takeIf {
        it.isFinite() && it > 0 && it <= Int.MAX_VALUE.toDouble() && (kind != MarketKind.RANK || (it % 1.0 == 0.0 && it <= Int.MAX_VALUE))
      } ?: throw IllegalArgumentException("Row ${index+1}: invalid ${kind.label} value.")
      require(kind != MarketKind.RANK || value == null || rankCategory(product).isNotBlank()) { "No main category verified for this ASIN." }
      MarketEvent(timestamp,kind,value,if (kind == MarketKind.RANK) rankCategory(product) else "",true)
    }
  }
}

@Composable
private fun ReturnedOfferHeading(pricing: AmazonPriceResult) {
  val offers = pricing.offers
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    for (kind in listOf(MarketKind.AMAZON,MarketKind.FBA,MarketKind.FBM)) {
      Text("${kind.label} (${offers.count { it.channel == kind.label }})", color = kind.color,
        style = MaterialTheme.typography.labelLarge)
    }
  }
  Text("Returned offers · ${timeLabel(pricing.observedAt)}", style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun ReturnedOfferCards(pricing: AmazonPriceResult) {
  val offers = pricing.offers
  offers.forEachIndexed { index, offer ->
    val color = MarketKind.values().firstOrNull { it.label == offer.channel }?.color ?: MaterialTheme.colorScheme.onSurfaceVariant
    val cached = KeepaHistorySession.sellerProfiles[offer.sellerId]
    Surface(color=MaterialTheme.colorScheme.surface, shape=MaterialTheme.shapes.medium, modifier=Modifier.fillMaxWidth()) {
      Column(Modifier.padding(9.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(6.dp)) {
          Text(offer.sellerName.ifBlank { if (offer.channel == "Amazon") "Amazon" else
            cached?.name?.takeIf { it.isNotBlank() } ?: offer.sellerId.takeIf { it.isNotBlank() }?.let { "Seller ID $it" }
              ?: "Seller unavailable · ${index+1}" },
            modifier=Modifier.weight(1f), style=MaterialTheme.typography.titleSmall, maxLines=2, overflow=TextOverflow.Ellipsis)
          Surface(color=color.copy(alpha=0.13f),shape=MaterialTheme.shapes.small) {
            Text(offer.channel,color=color,style=MaterialTheme.typography.labelMedium,modifier=Modifier.padding(horizontal=6.dp,vertical=3.dp))
          }
          Text(money(offer.totalPrice),color=color,style=MaterialTheme.typography.titleMedium)
        }
        val rating = (offer.feedbackPercent ?: cached?.feedback?.toDouble())?.let { "${percent(it)} positive" +
          ((offer.feedbackCount ?: cached?.ratings)?.let { n -> " ($n ratings)" } ?: "") } ?: "rating unavailable"
        Text("New · $rating",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Observed: ${timeLabel(pricing.observedAt)}",
          style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun ReturnedOfferNotice() {
  Text("Amazon pricing snapshot returns selected offers, not every seller. It does not supply seller stock or sales.",
    style=MaterialTheme.typography.labelSmall)
}

@Composable
private fun OfferScrollViewport(height: androidx.compose.ui.unit.Dp, content: @Composable ColumnScope.() -> Unit) {
  val scroll = rememberScrollState()
  Box(Modifier.fillMaxWidth().heightIn(max = height)) {
    Column(Modifier.fillMaxWidth().padding(end=7.dp).verticalScroll(scroll),
      verticalArrangement=Arrangement.spacedBy(5.dp), content=content)
    val track = MaterialTheme.colorScheme.outlineVariant
    val thumb = MaterialTheme.colorScheme.onSurfaceVariant
    if (scroll.maxValue > 0 && scroll.maxValue != Int.MAX_VALUE) {
      Canvas(Modifier.matchParentSize()) {
        val w = 3.dp.toPx()
        val x = size.width-w
        drawRect(track.copy(alpha=0.45f), Offset(x,0f), Size(w,size.height))
        val h = (size.height * size.height/(size.height+scroll.maxValue)).coerceAtLeast(14.dp.toPx()).coerceAtMost(size.height)
        val y=(size.height-h)*scroll.value.toFloat()/scroll.maxValue
        drawRect(thumb,Offset(x,y),Size(w,h))
      }
    }
  }
}

@Composable
private fun ReturnedOffers(pricing: AmazonPriceResult, compact: Boolean = false) {
  if (compact) {
    // Keep the entire scanner Offers tab within the existing 205 dp chart height.
    // Headings, all offer cards and the disclaimer scroll in one bounded viewport.
    DisableSelection {
      OfferScrollViewport(205.dp) {
        ReturnedOfferHeading(pricing)
        if (pricing.offers.isEmpty()) {
          Text("No valid current New offers returned.", style = MaterialTheme.typography.bodySmall)
        } else {
          ReturnedOfferCards(pricing)
          ReturnedOfferNotice()
        }
      }
    }
  } else {
    // Preserve the existing Amazon Search layout, including its 286 dp seller list.
    ReturnedOfferHeading(pricing)
    if (pricing.offers.isEmpty()) {
      Text("No valid current New offers returned.", style = MaterialTheme.typography.bodySmall)
    } else {
      OfferScrollViewport(286.dp) { ReturnedOfferCards(pricing) }
      ReturnedOfferNotice()
    }
  }
}

@Composable
private fun ManualHistory(asin: String, defaultPeriod: HistoryPeriod) {
  var period by rememberSaveable(asin, defaultPeriod) { mutableStateOf(defaultPeriod) }
  HistoryTabs(period) { period = it }
  KeepaHistoryPanel(asin, period)
}

private fun keepaOfferCondition(code: Int): String = when (code) {
  1 -> "New"
  2 -> "Used · Like new"
  3 -> "Used · Very good"
  4 -> "Used · Good"
  5 -> "Used · Acceptable"
  6 -> "Refurbished"
  7, 8, 9, 10 -> "Collectible"
  11 -> "Rental"
  else -> "Condition unknown"
}

private fun compactOfferCount(value: Long?): String =
  value?.let { "%,d".format(Locale.US,it) } ?: "—"
private fun compactOfferDate(time: Long?): String =
  time?.let { DateTimeFormatter.ofPattern("MMM d, yyyy",Locale.US)
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(it)) } ?: "—"

@Composable
private fun KeepaMarketplaceCard(offer: KeepaMarketplaceOffer) {
  val profile = KeepaHistorySession.sellerProfiles[offer.sellerId]
  val color = MarketKind.values().firstOrNull { it.label == offer.channel }?.color
    ?: MaterialTheme.colorScheme.onSurfaceVariant
  var details by remember(offer.sellerId, offer.channel, offer.condition) { mutableStateOf(false) }
  Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.small,
    modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Column(Modifier.weight(1f)) {
          Text(if (offer.channel == "Amazon") "Amazon" else profile?.name?.takeIf { it.isNotBlank() }
            ?: offer.sellerId.takeIf { it.isNotBlank() }?.let { "Seller ID $it" } ?: "Seller unavailable",
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
          val feedback = listOfNotNull(profile?.feedback?.let { "$it% positive" },
            profile?.ratings?.let { "${compactOfferCount(it.toLong())} ratings" }).joinToString(" · ")
          Text(listOf(keepaOfferCondition(offer.condition), feedback).filter { it.isNotBlank() }.joinToString(" · "),
            style = MaterialTheme.typography.labelSmall)
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(offer.channel + if (offer.prime) " · Prime" else "", color = color,
            style = MaterialTheme.typography.labelSmall)
          Text(offer.total?.let { money(it) } ?: offer.price?.let { money(it) + " + ship?" } ?: "—",
            color = color, style = MaterialTheme.typography.titleMedium)
        }
      }
      if (offer.preorder || offer.shippable == false)
        Text(if (offer.preorder) "Preorder" else "Shipping unavailable", color = Color(0xFFFBBF24),
          style = MaterialTheme.typography.labelSmall)
      HorizontalDivider()
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Column(Modifier.weight(1f)) {
          Text(if (offer.purchaseLimit) "Order limit" else "Stock est.", style = MaterialTheme.typography.labelSmall)
          Text(compactOfferCount(offer.stock?.toLong()), style = MaterialTheme.typography.titleSmall)
        }
        Column(Modifier.weight(1f)) {
          Text("Stock ↓ total", style = MaterialTheme.typography.labelSmall)
          Text(compactOfferCount(offer.declinesTracked), style = MaterialTheme.typography.titleSmall)
        }
        Column(Modifier.weight(1f)) {
          Text("Stock ↓ 30d", style = MaterialTheme.typography.labelSmall)
          Text(compactOfferCount(offer.declines30d), style = MaterialTheme.typography.titleSmall)
        }
      }
      Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { details = !details },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("First ${compactOfferDate(offer.firstRecorded)} · Last ${compactOfferDate(offer.lastSeen)}",
          modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(if (details) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = if (details) "Hide offer details" else "Show offer details", modifier = Modifier.size(18.dp))
      }
      if (details) {
        CopyIdentifierLine("Seller ID", offer.sellerId)
        Text("Stock observed: " + (offer.stockObservedAt?.let { timeLabel(it) } ?: "—"), style = MaterialTheme.typography.labelSmall)
        Text("Last seen: " + (offer.lastSeen?.let { timeLabel(it) } ?: "—"), style = MaterialTheme.typography.labelSmall)
        Text("Stock ↓ counts decreases in closely spaced uncapped observations; removals and inventory changes may not be sales. No extrapolation.",
          style = MaterialTheme.typography.labelSmall)
      }
    }
  }
}

@Composable
private fun HistoricalOffersPanel(rawAsin: String, scanPricing: AmazonPriceResult? = null) {
  val asin = rawAsin.uppercase(Locale.US)
  val context = LocalContext.current
  val generation = KeepaHistorySession.version
  val history = KeepaHistorySession.histories[asin]
  val loading = KeepaHistorySession.loading[asin] == true
  val error = KeepaHistorySession.errors[asin]
  var keyDialog by remember { mutableStateOf(false) }
  var showPast by rememberSaveable(asin) { mutableStateOf(false) }
  val current = history?.marketplaceOffers.orEmpty().filter { it.listedAtSnapshot }
  val past = history?.marketplaceOffers.orEmpty().filterNot { it.listedAtSnapshot }
  val activeIds = current.filter { it.channel != "Amazon" }.map { it.sellerId }.distinct()
  val displayedIds = (activeIds + if (showPast) past.filter { it.channel != "Amazon" }.map { it.sellerId } else emptyList()).distinct()
  val pendingNames = KeepaHistorySession.pendingSellers(displayedIds)
  LaunchedEffect(Unit) { KeepaHistorySession.restore(context) }
  // Opening Offers explicitly requests stock once; a graph-only cache can be
  // enriched. Do not retry failed requests automatically.
  LaunchedEffect(asin, generation, history?.stockRequested, loading, error) {
    if (KeepaHistorySession.connected && !loading && error == null) {
      if (history == null) KeepaHistorySession.load(asin, stock = true)
      else if (!history.stockRequested) KeepaHistorySession.load(asin, true, stock = true)
    }
  }
  LaunchedEffect(asin, generation, history?.stockRequested, activeIds, loading, error) {
    if (!loading && history != null && (history.stockRequested || error != null))
      KeepaHistorySession.loadSellers(activeIds)
  }

  if (!KeepaHistorySession.storageInitialized || KeepaHistorySession.storageBusy) {
    LinearProgressIndicator(Modifier.fillMaxWidth())
    Text("Checking Keepa key…", style = MaterialTheme.typography.labelSmall)
  } else if (!KeepaHistorySession.connected) {
    Text("Connect Keepa to load detailed offers.", style = MaterialTheme.typography.bodySmall)
    if (KeepaHistorySession.storageMessage.isNotBlank()) Text(KeepaHistorySession.storageMessage,
      color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
    OutlinedButton(onClick = { keyDialog = true }) { Text("Connect Keepa") }
  } else {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text("Keepa · ${KeepaHistorySession.tokensLeft?.let { "$it tokens" } ?: "Amazon US"}",
        modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
      TextButton(onClick = { KeepaHistorySession.load(asin, true, stock = true) },
        enabled = !loading) { Text("Refresh") }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
    if (history != null) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (kind in listOf(MarketKind.AMAZON, MarketKind.FBA, MarketKind.FBM))
          Text("${kind.label} (${current.count { it.channel == kind.label }})", color = kind.color,
            style = MaterialTheme.typography.labelMedium)
      }
      Text(if (history.offerSnapshotKnown) "${current.size} recorded · ${history.offersUpdatedAt?.let { timeLabel(it) } ?: "date unknown"}"
        else "Current offer snapshot unavailable", style = MaterialTheme.typography.labelSmall)
      if (history.offerRefreshSuccessful == false)
        Text("Offer refresh failed; records may be stale.", color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelSmall)
      if (KeepaHistorySession.sellersLoading)
        Text("Loading seller names…", style = MaterialTheme.typography.labelSmall)
      if (current.isNotEmpty() || showPast && past.isNotEmpty()) {
        key(asin, showPast) {
          OfferScrollViewport(260.dp) {
            current.forEach { KeepaMarketplaceCard(it) }
            if (showPast && past.isNotEmpty()) {
              Text("Earlier records · not confirmed active", color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelMedium)
              past.forEach { KeepaMarketplaceCard(it) }
            }
          }
        }
      } else Text(if (loading) "Loading offers…" else "No recorded current offers.", style = MaterialTheme.typography.bodySmall)
      if (past.isNotEmpty() || pendingNames.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          if (past.isNotEmpty()) TextButton(onClick = { showPast = !showPast }) {
            Text(if (showPast) "Hide older" else "Earlier (${past.size})")
          }
          if (pendingNames.isNotEmpty()) TextButton(onClick = { KeepaHistorySession.loadSellers(displayedIds, manual = true) },
            enabled = !KeepaHistorySession.sellersLoading && !loading) { Text("Load seller names") }
        }
      }
      if (KeepaHistorySession.sellerMessage.isNotBlank() && pendingNames.isNotEmpty())
        Text(KeepaHistorySession.sellerMessage, color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelSmall)
      Text("Stock ↓ = observed decreases, not sales. — = unavailable. Stock and new seller lookups use extra Keepa tokens.",
        style = MaterialTheme.typography.labelSmall)
    }
  }
  if (scanPricing != null && (history == null || !history.offerSnapshotKnown ||
      current.isEmpty() || history.offerRefreshSuccessful == false)) {
    HorizontalDivider()
    Text("Amazon scan snapshot", style = MaterialTheme.typography.titleSmall)
    ReturnedOffers(scanPricing, compact = true)
  }
  if (keyDialog) KeepaKeyDialog { keyDialog = false }
}

@Composable
private fun PriceHistoryPanel(asin: String, defaultPeriod: HistoryPeriod,
  scanPricing: AmazonPriceResult? = null) {
  var selectedTab by rememberSaveable(asin) { mutableStateOf(0) }
  val tabState = rememberSaveableStateHolder()
  DisableSelection {
    TabRow(selectedTabIndex = selectedTab) {
      Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 },
        text = { Text("Graph") })
      Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 },
        text = { Text("Offers") })
    }
  }
  when (selectedTab) {
    0 -> tabState.SaveableStateProvider("graph") {
      ManualHistory(asin, defaultPeriod)
    }
    1 -> tabState.SaveableStateProvider("offers") {
      HistoricalOffersPanel(asin, scanPricing)
    }
  }
}

private fun validHistoryAsin(raw: String): String? =
  raw.trim().uppercase(Locale.US).takeIf { it.matches(Regex("[A-Z0-9]{10}")) }

private val historyAsinPath = Regex(
  """(?:^|/)(?:dp|gp/product|gp/aw/d|exec/obidos/asin)/([A-Za-z0-9]{10})(?=/|$)""",
  RegexOption.IGNORE_CASE)

private fun historyAsinFromAmazonUrl(raw: String): String? {
  val url = raw.trim()
  if (url.isBlank()) return null
  val uri = runCatching { java.net.URI(if (url.contains("://")) url else "https://$url") }
    .getOrNull() ?: return null
  val host = uri.host?.lowercase(Locale.US) ?: return null
  val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
  if (scheme !in setOf("http", "https") || uri.userInfo != null ||
      (host != "amazon.com" && !host.endsWith(".amazon.com"))) return null
  return historyAsinPath.findAll(uri.path.orEmpty()).mapNotNull { validHistoryAsin(it.groupValues[1]) }
    .toSet().singleOrNull()
}

// Scanner-generated keys end with |ASIN; older calculator-saved deals
// can recover their ASIN directly from their existing Amazon product link.
// Do not query ambiguous or mismatched identifiers.
private fun resolvedHistoryAsin(storedAsin: String = "", amazonUrl: String = "",
  sourceKey: String = ""): String? {
  val fromKey = if ('|' in sourceKey) validHistoryAsin(sourceKey.substringAfterLast('|')) else null
  return listOfNotNull(validHistoryAsin(storedAsin), historyAsinFromAmazonUrl(amazonUrl), fromKey)
    .toSet().singleOrNull()
}

@Composable
private fun StoredHistoricalDataSection(asin: String?, defaultPeriod: HistoryPeriod,
  missingMessage: String) {
  // A new visit is collapsed: merely opening a Saved or Search History page
  // must not trigger Keepa requests for all products in view.
  var expanded by remember(asin) { mutableStateOf(false) }
  HorizontalDivider()
  CompactHeader("Historical Data", expanded, { expanded = !expanded })
  if (expanded) {
    if (asin == null) {
      Text(missingMessage, style = MaterialTheme.typography.bodySmall)
    } else {
      PriceHistoryPanel(asin, defaultPeriod)
    }
  }
}

@Composable
private fun ComparisonRow(label: String, ebay: String, amazon: String, heading: Boolean = false) {
  Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.Top) {
    Text(label, modifier = Modifier.weight(0.85f), style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant)
    for (value in listOf(ebay, amazon)) {
      Text(value.ifBlank { "—" }, modifier = Modifier.weight(1f),
        style = if (heading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
        fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal)
    }
  }
}

@Composable
private fun DetailLine(label: String, value: String, prominent: Boolean = false,
  color: Color = Color.Unspecified) {
  Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.Top) {
    Text(label, modifier = Modifier.weight(1.2f),
      style = if (prominent) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall)
    Text(value.ifBlank { "—" }, modifier = Modifier.weight(0.8f), textAlign = TextAlign.End,
      style = if (prominent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall,
      fontWeight = if (prominent) FontWeight.SemiBold else FontWeight.Normal, color = color)
  }
}

@Composable
private fun CopyIdentifierLine(label: String, value: String) {
  val context = LocalContext.current
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Text(label, modifier = Modifier.weight(1f),
      style = MaterialTheme.typography.bodySmall)
    if (value.isBlank()) {
      Text("—", style = MaterialTheme.typography.bodySmall)
    } else {
      DisableSelection {
        OutlinedButton(onClick = {
          val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
          clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
          // Android 13+ provides its own clipboard confirmation.
          if (Build.VERSION.SDK_INT < 33)
            Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
        }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
          Text(value, style = MaterialTheme.typography.labelLarge)
          Spacer(Modifier.width(8.dp))
          Text("Copy", style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}

@Composable
fun ScannerResultCard(result: ScannerDeal, expanded: Boolean, onExpand: () -> Unit, onUse: () -> Unit,
  saved: Boolean, onSave: () -> Unit, defaultPeriod: HistoryPeriod = HistoryPeriod.D90, targetPerPack: Double = 0.0,
  targetLotProfit: Double? = null) {
  var matchExpanded by rememberSaveable { mutableStateOf(false) }
  var breakdownExpanded by rememberSaveable { mutableStateOf(false) }
  var priceHistoryExpanded by rememberSaveable { mutableStateOf(false) }
  var identifiersExpanded by rememberSaveable { mutableStateOf(false) }
  var offerExpanded by rememberSaveable { mutableStateOf(false) }
  var ranksExpanded by rememberSaveable { mutableStateOf(false) }
  var liveListingWarning by remember(result.ebay) { mutableStateOf("") }
  val feedbackId = cloudFeedbackListingId(result.ebay)
  val decision = CloudIntelligence.feedbackFor(result.amazon.asin, result.ebay)
  var feedbackConfirm by remember(result.ebay, result.amazon.asin) { mutableStateOf("") }
  val plan = result.quantityPlan
  val lowest = result.pricing.lowestOffer
  val confidenceColor = when (result.matchConfidence) {
    MatchConfidence.HIGH -> Color(0xFF4ADE80)
    MatchConfidence.MEDIUM -> Color(0xFFFBBF24)
    MatchConfidence.LOW -> MaterialTheme.colorScheme.error
  }
  val profitColor = if (liveListingWarning.isNotBlank() || !result.eligibleConfidence || !result.sellerEligibility.clear) Color(0xFFFBBF24)
    else if (plan != null && result.profit >= 0) Color(0xFFFBBF24)
    else if (result.profit >= 0) Color(0xFF4ADE80) else MaterialTheme.colorScheme.error
  val ebayUnits = (plan?.ebayUnits ?: result.ebay.quantityEvidence.count ?: result.ebay.packQuantity)?.toString() ?: "Unknown"
  val amazonUnits = (plan?.amazonUnits ?: result.amazon.quantityEvidence.count ?: result.amazon.packQuantity)?.toString() ?: "Unknown"
  val estimateLabel = when (result.basis) {
    EstimateBasis.CURRENT -> "Current price"
    EstimateBasis.HISTORICAL -> "Historical estimate"
    EstimateBasis.UNPRICED -> "Unpriced"
  }
  FinderCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      // Keep confidence accessible without turning the card into a long list of repeated titles.
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.heightIn(min = 36.dp).clickable(role = Role.Button, onClick = { matchExpanded = !matchExpanded }),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
          Text(result.matchConfidence.label, color = confidenceColor,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
          Icon(if (matchExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = if (matchExpanded) "Hide match verification" else "Show match verification",
            tint = confidenceColor, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(when {
          result.basis == EstimateBasis.UNPRICED -> "Research only · unpriced"
          !result.eligibleConfidence -> "Review only · $estimateLabel"
          result.sellerEligibility.approvalRequired -> "Approval required · $estimateLabel"
          plan != null -> "Packaging review · $estimateLabel"
          else -> estimateLabel
        }, style = MaterialTheme.typography.labelMedium,
          color = if (plan == null && result.eligibleConfidence && result.sellerEligibility.clear && result.basis == EstimateBasis.CURRENT)
            MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFFBBF24))
      }
      if (matchExpanded) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest,
          MaterialTheme.shapes.small).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(result.matchReason, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
          if (result.matchConfidence == MatchConfidence.LOW) Text("Low identity confidence · review score capped at 49/100. Verify before relying on the estimate.",
            color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelSmall)
          if (primaryModelConflict(result.ebay, result.amazon)) {
            if (plan != null && verifiedPackUnitIdentity(result.ebay, result.amazon))
              Text("Documented pack-specific product numbers differ; check retail packaging.",
                color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
            else Text("Primary model numbers differ. Verify the exact product.",
              color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
          if (plan != null) Text("Unit identity is a separate check from retail packaging. Confirm the pack form and product number match the Amazon listing before selling; a split lot is not a factory-sealed smaller pack by default. Alternative comparisons for one lot cannot be added together.",
            color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
          Text("Full titles, identifiers and variants are in Listing comparison.", style = MaterialTheme.typography.labelSmall)
          if (CloudIntelligence.connected && CloudIntelligence.databaseVersion >= 3 && feedbackId != null) {
            Text("Manual identity feedback · not selling restrictions", style = MaterialTheme.typography.labelMedium)
            if (decision != null) Text(if (decision == "approve") "Approved by you · verification still required"
              else "Rejected by you · future scans skip this exact pair", style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              TextButton(onClick = { feedbackConfirm = "approve" },
                enabled = !ScanRuntime.scanning && !CloudIntelligence.busy && decision != "approve") { Text("Approve") }
              TextButton(onClick = { feedbackConfirm = "reject" },
                enabled = !ScanRuntime.scanning && !CloudIntelligence.busy && decision != "reject") { Text("Reject") }
              if (decision != null) TextButton(onClick = { feedbackConfirm = "clear" },
                enabled = !ScanRuntime.scanning && !CloudIntelligence.busy) { Text("Clear") }
            }
            if (CloudIntelligence.feedbackStatus.isNotBlank()) Text(CloudIntelligence.feedbackStatus, style = MaterialTheme.typography.labelSmall)
          }
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (result.amazon.imageUrl.isNotBlank()) AsyncImage(model = result.amazon.imageUrl,
          contentDescription = result.amazon.title, modifier = Modifier.size(52.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(result.amazon.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
          val rank = result.amazon.mainCategoryRanks.firstOrNull()
          if (rank == null) Text("Main rank unavailable", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
          else {
            Text("#${String.format(Locale.US, "%,d", rank.rank)}", style = MaterialTheme.typography.labelMedium)
            Text(rank.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2, overflow = TextOverflow.Ellipsis)
          }
        }
      }

      CopyIdentifierLine("ASIN", validHistoryAsin(result.amazon.asin).orEmpty())
      Text(result.sellerEligibility.label, style = MaterialTheme.typography.labelMedium,
        color = if (result.sellerEligibility.clear) Color(0xFF4ADE80) else Color(0xFFFBBF24))
      if (result.sellerEligibility.clear) Text("Checked ${dateLabel(result.sellerEligibility.checkedAt)} · recheck eligibility, authenticity and FBA requirements before purchase.",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (result.sellerEligibility.approvalRequired)
        Text("Potential opportunity, not currently approved. Obtain approval in Seller Central and recheck New-condition and FBA eligibility before buying.",
          color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelSmall)
      if (!result.sellerEligibility.clear && CloudIntelligence.canCheckSellerEligibility)
        TextButton(onClick = { CloudIntelligence.checkSellerAsin(result.amazon.asin) },
          enabled = !ScanRuntime.scanning && !CloudIntelligence.busy) { Text("Check selling eligibility") }
      val freshness = if (ScanRuntime.previouslySeen(listingKey(result.ebay)))
        "Previously seen" else "First seen in retained history"
      Text(listOf(result.sourceAtScan, freshness).filter { it.isNotBlank() }.joinToString(" · "),
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      val scarcity = scarcitySignal(result)
      if (scarcity.isNotBlank()) Text(scarcity, style = MaterialTheme.typography.labelSmall,
        color = Color(0xFFFBBF24))
      if (liveListingWarning.isNotBlank()) Text(liveListingWarning,
        style = MaterialTheme.typography.labelMedium, color = Color(0xFFFBBF24))
      if (result.hasEstimate) {
        DetailLine(if (plan != null) "Estimated profit / complete packs" else "Estimated net profit", money(result.profit), true, profitColor)
        if (plan != null) DetailLine("Profit / Amazon pack", money(result.profitPerSale), color = profitColor)
        Text("Margin ${percent(result.margin)}  ·  ROI ${percent(result.roi)}", style = MaterialTheme.typography.bodySmall)
        
        val warnings = listOfNotNull(
          if (result.fulfillmentCostMissing) "Fulfillment cost not included" else null,
          if (result.activeFeeQuote == null) "FBA fee estimate missing" else null,
          if (result.cashSurplus <= 0.0 && plan != null) "Full-lot cash surplus is not positive" else null)
        if (warnings.isNotEmpty()) Text(warnings.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
          color = Color(0xFFFBBF24))
      } else {
        Text("Profit unavailable", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFBBF24))
        Text(if (result.pricing.noCurrentOffer) "No current New offer returned. Verify demand and resale price." else "No fee-verified price scenario is available.", style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
      }

      // Two equally sized tiles make the price bases obvious without expanding anything.
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceContainerLowest,
          MaterialTheme.shapes.small).padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text("eBay · total lot", style = MaterialTheme.typography.labelMedium)
          Text(money(result.buyingTotal), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text("$ebayUnits units · landed cost", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceContainerLowest,
          MaterialTheme.shapes.small).padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text("Amazon · per pack", style = MaterialTheme.typography.labelMedium)
          Text(if (result.hasEstimate) money(result.sellingPrice / result.sales) else "Unavailable",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
          Text(when (result.basis) {
            EstimateBasis.HISTORICAL -> "Historical median · ${result.historyPeriod.label}"
            EstimateBasis.CURRENT -> "${lowest?.fulfillment ?: "Unknown"} offer"
            EstimateBasis.UNPRICED -> "Price or FBA fee unavailable"
          }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text("$amazonUnits units / pack", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      if (plan != null) {
        val countedSupplyPlan = countedSupplyKind(result.ebay.title) != null
        Text("${plan.ebayUnits} ${if (countedSupplyPlan) "retail packs" else "units"} → ${plan.sellablePacks} potential Amazon packs" +
          (if (plan.leftovers > 0) " · ${plan.leftovers} leftover" else ""),
          style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        Text(if (countedSupplyPlan || (result.ebay.sellerDetail.individuallyBoxedClaim &&
            result.ebay.sellerDetail.statedLotCount == plan.ebayUnits && plan.amazonUnits == 1))
          "Seller claims sealed retail packages · verify before resale" else
          "Retail packaging not verified · may require repackaging",
          color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelSmall)
        if (result.hasEstimate) DetailLine("Cash after full lot cost", money(result.cashSurplus),
          color = if (result.cashSurplus < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
      }

      HorizontalDivider()
      CompactHeader("Listing comparison", expanded, onExpand)
      if (expanded) {
        // Full titles get the full available width instead of being squeezed into table cells.
        Text("eBay listing", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        Text(result.ebay.title, style = MaterialTheme.typography.bodyMedium)
        Text("Seller: ${result.ebay.sellerName.ifBlank { "Unavailable" }}",
          style = MaterialTheme.typography.bodySmall)
        CopyIdentifierLine("eBay item number", ebayItemNumber(result.ebay.listingId))
        val variation = ebayBrowseId.matchEntire(result.ebay.listingId)?.groupValues?.get(2)
        if (variation != null && variation != "0") CopyIdentifierLine("eBay variation", variation)
        Text("Shipping quote ZIP: ${result.ebay.deliveryZip}", style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(2.dp))
        Text("Amazon match", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        Text(result.amazon.title, style = MaterialTheme.typography.bodyMedium)
        VerifiedEbayLink(result.ebay, result.amazon.url) { liveListingWarning = it }
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest,
          MaterialTheme.shapes.small).padding(8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          ComparisonRow("", "eBay lot", "Amazon pack", heading = true)
          HorizontalDivider()
          ComparisonRow("Condition", result.ebay.condition, if (lowest != null) "New offer" else "No offer returned")
          ComparisonRow("Brand", result.ebay.brand, result.amazon.brand)
          ComparisonRow("Units", ebayUnits, amazonUnits)
          if (result.ebay.pieceCount != null || result.amazon.pieceCount != null)
            ComparisonRow("Pieces", result.ebay.pieceCount?.toString().orEmpty(), result.amazon.pieceCount?.toString().orEmpty())
          HorizontalDivider()
          ComparisonRow("Item price", money(result.ebay.price), lowest?.let { money(it.listingPrice) }.orEmpty())
          ComparisonRow("Shipping", result.ebay.shipping?.let { money(it) } ?: "Unknown", lowest?.let { money(it.shipping) }.orEmpty())
          ComparisonRow("Import fees", result.ebay.importCost?.let { money(it) } ?: "Unknown", "—")
          ComparisonRow("Item location", result.ebay.originCountry.ifBlank { "Unknown" }, "—")
          ComparisonRow("Delivery estimate", result.ebay.deliveryWindow.ifBlank { "Unavailable" }, "—")
          ComparisonRow("Seller feedback", result.ebay.sellerFeedback.ifBlank { "Unavailable" }, "—")
          ComparisonRow("Live total", money(result.buyingTotal), lowest?.let { money(it.totalPrice) } ?: "Unavailable")
          if (result.basis == EstimateBasis.HISTORICAL)
            ComparisonRow("Historical / pack", "—", money(result.sellingPrice / result.sales))
        }
        Text("Search category: ${result.category}", style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!result.ebay.detailed) Text("eBay detail lookup unavailable.", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24))
        if (result.amazon.quantityPlanTitleCount() != null && result.amazon.quantityEvidence.count == result.amazon.quantityPlanTitleCount())
          Text("Amazon pack size is inferred from title wording.", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24))

        CompactHeader("Identifiers & variants", identifiersExpanded, { identifiersExpanded = !identifiersExpanded })
        if (identifiersExpanded) {
          ComparisonRow("", "eBay lot", "Amazon pack", heading = true)
          ComparisonRow("GTIN", result.ebay.identifiers.joinToString("\n"), result.amazon.identifiers.joinToString("\n"))
          ComparisonRow("Model / MPN", result.ebay.model, result.amazon.model)
          val ebayModelRefs = otherModelReferences(result.ebay.model, result.ebay.models)
          val modelRefs = otherModelReferences(result.amazon.model, result.amazon.models)
          if (ebayModelRefs.isNotEmpty() || modelRefs.isNotEmpty())
            ComparisonRow("Other models", ebayModelRefs.joinToString("\n"), modelRefs.joinToString("\n"))
          if (result.ebay.color.isNotBlank() || result.amazon.color.isNotBlank())
            ComparisonRow("Color", result.ebay.color, result.amazon.color)
          if (result.ebay.size.isNotBlank() || result.amazon.size.isNotBlank())
            ComparisonRow("Size", result.ebay.size, result.amazon.size)
        }
        CompactHeader("Amazon sales ranks", ranksExpanded, { ranksExpanded = !ranksExpanded })
        if (ranksExpanded) AmazonRankLines(result.amazon)
        CompactHeader("Amazon offer details", offerExpanded, { offerExpanded = !offerExpanded },
          "${result.pricing.offerCount} returned")
        if (offerExpanded) {
          if (result.pricing.noCurrentOffer)
            Text("No current offer returned. This is not proof that all sellers are absent.", style = MaterialTheme.typography.bodySmall)
          if (lowest != null) DetailLine("Lowest competing new offer · ${lowest.fulfillment}", money(lowest.totalPrice))
          val fba = result.pricing.lowestFba
          val fbm = result.pricing.lowestFbm
          if (fba != null || fbm != null) {
            val fbaScenario = fba?.let { result.atPrice(it.totalPrice, EstimateBasis.CURRENT, "FBA") }
            val fbmScenario = fbm?.let { result.atPrice(it.totalPrice, EstimateBasis.CURRENT, "FBM") }
            ComparisonRow("", "FBA offer", "FBM offer", heading = true)
            ComparisonRow("Price / pack", fba?.let { money(it.totalPrice) }.orEmpty(), fbm?.let { money(it.totalPrice) }.orEmpty())
            ComparisonRow("Your FBA profit / pack", fbaScenario?.takeIf { it.hasEstimate }?.let { money(it.profitPerSale) } ?: "Unavailable",
              fbmScenario?.takeIf { it.hasEstimate }?.let { money(it.profitPerSale) } ?: "Unavailable")
            Text("Both profit scenarios assume you sell via FBA. A higher competing offer is a price scenario, not a guaranteed resale price.",
              style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (fbaScenario?.fulfillmentCostMissing == true || fbmScenario?.fulfillmentCostMissing == true)
              Text("A matching FBA fee estimate is not available for every competing price.", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24))
          }
          result.pricing.featuredPrice?.let { DetailLine("Featured offer reference", money(it)) }
          if (result.basis == EstimateBasis.HISTORICAL && lowest != null)
            DetailLine("Current profit / pack", result.atPrice(lowest.totalPrice, EstimateBasis.CURRENT, lowest.fulfillment).takeIf { it.hasEstimate }?.let { money(it.profitPerSale) } ?: "Unavailable")
        }
      }

      HorizontalDivider()
      CompactHeader("Profit breakdown", breakdownExpanded, { breakdownExpanded = !breakdownExpanded })
      if (breakdownExpanded && !result.hasEstimate) {
        Text("A selling price and matching ASIN-specific FBA fee estimate are required to calculate profit.", style = MaterialTheme.typography.bodySmall)
      }
      if (breakdownExpanded && result.hasEstimate) {
        Text(if (result.basis == EstimateBasis.HISTORICAL)
          "Historical scenario · ${result.historyPeriod.label}" else "Current price scenario",
          style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DetailLine("Revenue · ${result.sales} pack(s)", money(result.sellingPrice))
        DetailLine(if (plan != null) "Cost allocated to complete packs" else "eBay cost incl. shipping", "−${money(result.allocatedBuyingTotal)}")
        DetailLine("Amazon FBA total · ${percent(result.feePercent)} effective", "−${money(result.estimatedFee)}")
        result.activeFeeQuote?.let { quote ->
          quote.referral?.let { DetailLine("  Referral fee", money(it * result.sales)) }
          quote.fulfillment?.let { DetailLine("  FBA fulfillment fee", money(it * result.sales)) }
        }
        Text(result.referralDescription, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DetailLine("Other estimated costs", "−${money(result.baseExtraPerSale * result.sales)}")
        DetailLine("Inbound shipping / prep (additional)", "−${money((result.otherCosts - result.baseExtraPerSale * result.sales).coerceAtLeast(0.0))}")
        HorizontalDivider()
        DetailLine("Estimated net profit", money(result.profit), true, profitColor)
        if (plan != null) {
          DetailLine("Net profit / Amazon pack", money(result.profitPerSale), color = profitColor)
          DetailLine("Cost / eBay unit", money(result.buyingTotal / plan.ebayUnits))
          DetailLine("Allocated cost / Amazon pack", money(result.allocatedBuyingTotal / plan.sellablePacks))
          DetailLine("Full eBay lot cost", money(result.buyingTotal))
          if (plan.leftovers > 0) DetailLine("Leftover inventory cost", money(result.leftoverInventoryCost))
          DetailLine("Cash after full lot cost", money(result.cashSurplus),
            color = if (result.cashSurplus < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
          Text("Leftover units retain allocated cost; no future sale is assumed.", style = MaterialTheme.typography.labelSmall)
        }
        val maxItem = result.maximumItemPrice(targetPerPack)
        DetailLine("Max eBay item price at ${money(targetPerPack)} / pack target",
          if (maxItem >= 0.0) money(maxItem) else "Target unattainable")
        if (targetLotProfit != null) {
          val maxLotItem = result.sellingPrice - result.estimatedFee - result.otherCosts - targetLotProfit -
            (result.ebay.shipping ?: 0.0) - (result.ebay.importCost ?: 0.0)
          DetailLine("Max eBay item price at ${money(targetLotProfit)} lot-profit target",
            if (maxLotItem >= 0.0) money(maxLotItem) else "Target unattainable")
        }
        val lower = result.atPrice((result.sellingPrice / result.sales) * 0.9, result.basis,
          if (result.basis == EstimateBasis.CURRENT) lowest?.fulfillment.orEmpty() else "Unknown")
        DetailLine("Profit / pack if price drops 10%", if (lower.hasEstimate) money(lower.profitPerSale) else "New fee quote required")
        DetailLine("Review score", "${result.reviewScore}/100")
        Text("Amazon fees are estimates, not final charges. Verify import costs, prep, inbound shipping and other expenses. The score is not a sale probability; low-confidence identity caps the score at 49 and medium at 79.",
          style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      HorizontalDivider()
      CompactHeader("Historical Data", priceHistoryExpanded, { priceHistoryExpanded = !priceHistoryExpanded })
      if (priceHistoryExpanded) PriceHistoryPanel(result.amazon.asin, defaultPeriod, result.pricing)
      if (decision == "reject") Text("Comparison rejected. Clear feedback in match details to use or save it.",
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
      else SaveDealAction(saved, onSave)
      if (decision != "reject" && result.hasEstimate && (expanded || breakdownExpanded)) Button(onClick = onUse, modifier = Modifier.fillMaxWidth()) {
        Text(if (result.basis == EstimateBasis.HISTORICAL) "Use historical estimate in calculator" else if (plan != null)
          "Use per-pack estimate in calculator" else "Use in calculator")
      }
    }
  }
  if (feedbackConfirm.isNotBlank() && feedbackId != null) AlertDialog(
    onDismissRequest = { feedbackConfirm = "" },
    title = { Text("Comparison feedback") },
    text = { Text(when (feedbackConfirm) {
      "approve" -> "Confirm that you reviewed the exact Amazon product and eBay listing variation. This does not certify profitability or override matching safeguards."
      "reject" -> "Reject this ASIN and eBay listing variation only? Other listings and ASINs remain eligible."
      else -> "Remove your decision and allow the usual automatic checks?"
    }) },
    confirmButton = { TextButton(onClick = {
      CloudIntelligence.submitFeedback(result.amazon.asin, feedbackId, feedbackConfirm)
      feedbackConfirm = ""
    }, enabled = !ScanRuntime.scanning && !CloudIntelligence.busy) { Text("Confirm") } },
    dismissButton = { TextButton(onClick = { feedbackConfirm = "" }) { Text("Cancel") } }
  )
}

private data class ResultCriteria(
  val useBuyingPriceRange: Boolean,
  val ebayPriceRange: ClosedFloatingPointRange<Float>,
  val useMinimumProfit: Boolean,
  val minimumScannerProfit: String,
  val useMinimumMargin: Boolean,
  val minimumScannerMargin: String,
  val requireBothFilters: Boolean,
  val matchPriorityFilter: String,
  val includeQuantityMatches: Boolean,
  val showCurrentOpportunity: Boolean,
  val showHistoricalOpportunity: Boolean,
  val showNoOffer: Boolean,
  val historyPeriod: HistoryPeriod,
  val useRankFilter: Boolean,
  val maxRank: String,
  val quantityOnly: Boolean = false,
  val useMinimumLotProfit: Boolean = false,
  val minimumLotProfit: String = "25",
  val scarcityResearch: Boolean = false
)
private fun readResultCriteria(context: Context): ResultCriteria {
  val p = context.getSharedPreferences("FlipFinderSettings", Context.MODE_PRIVATE)
  val low = p.getFloat("buyingPriceLow",0f).coerceIn(0f,500f)
  val high = p.getFloat("buyingPriceHigh",500f).coerceIn(low,500f)
  return ResultCriteria(
    p.getBoolean("useBuyingPriceRange", false),
    low..high,
    p.getBoolean("useMinimumProfit", false),
    p.getString("minimumScannerProfit", "10") ?: "10",
    p.getBoolean("useMinimumMargin", false),
    p.getString("minimumScannerMargin", "20") ?: "20",
    p.getBoolean("requireBothFilters", true),
    p.getString("matchPriorityFilter", "Medium and High") ?: "Medium and High",
    p.getBoolean("includeQuantityMatches", true),
    p.getBoolean("showCurrentOpportunity", true),
    p.getBoolean("showHistoricalOpportunity", true),
    p.getBoolean("showNoOffer", true),
    HistoryPeriod.values().firstOrNull { it.name == p.getString("historyPeriod", "D90") } ?: HistoryPeriod.D90,
    p.getBoolean("useRankFilter", false),
    p.getString("maxRank", "100000") ?: "100000",
    p.getBoolean("quantityOnly", false),
    p.getBoolean("useMinimumLotProfit", false),
    p.getString("minimumLotProfit", "25") ?: "25",
    p.getBoolean("scarcityDiscovery", true)
  )
}
// Full-lot cash surplus includes all purchase costs, including unsold leftovers.
private fun ResultCriteria?.lotProfitThreshold(): Double =
  if (this != null && this.useMinimumLotProfit) (finiteNumber(this.minimumLotProfit) ?: 0.0).coerceAtLeast(0.0) else 0.0

private fun selectResults(scannerResults: List<ScannerDeal>, criteria: ResultCriteria): List<ScannerDeal> = with(criteria) {
  fun passesProfit(result: ScannerDeal): Boolean {
    if (!result.hasEstimate || result.profitPerSale <= 0.0 || result.cashSurplus <= 0.0) return false
    if (result.cashSurplus + 0.000001 < criteria.lotProfitThreshold()) return false
    val profitPass = result.profitPerSale >= (finiteNumber(minimumScannerProfit) ?: 0.0)
    val marginPass = result.margin >= (finiteNumber(minimumScannerMargin) ?: 0.0)
    return when {
      useMinimumProfit && useMinimumMargin -> if (requireBothFilters) profitPass && marginPass else profitPass || marginPass
      useMinimumProfit -> profitPass
      useMinimumMargin -> marginPass
      else -> true
    }
  }
  scannerResults.mapNotNull { raw ->
    if (raw.sellerEligibility.blocked) return@mapNotNull null
    if (raw.ebay.retailDisqualification != null) return@mapNotNull null
    if (accessoryHostConflict(raw.ebay, raw.amazon) || manufacturerIdentityConflict(raw.ebay, raw.amazon) ||
        explicitProductVariantReason(raw.ebay, raw.amazon) != null ||
        (primaryModelConflict(raw.ebay, raw.amazon) &&
          !(raw.quantityPlan != null && (verifiedPackUnitIdentity(raw.ebay, raw.amazon) ||
            (raw.matchConfidence == MatchConfidence.LOW && possiblePackSizeSku(raw.ebay, raw.amazon))))) ||
        (raw.quantityPlan != null && (componentPackageRisk(raw.ebay.title) || componentPackageRisk(raw.amazon.title) ||
          retailPlanConflict(raw.ebay.title, raw.amazon.title, raw.quantityPlan.ebayUnits, raw.quantityPlan.amazonUnits, raw.ebay.size, raw.amazon.size))) ||
        explicitSaleCountConflict(raw.ebay, raw.quantityPlan?.ebayUnits ?: raw.ebay.quantityEvidence.count) ||
        (raw.quantityPlan != null && !raw.ebay.quantityEvidence.textConfirmed)) return@mapNotNull null
    if (quantityOnly && raw.quantityPlan == null) return@mapNotNull null
    val pricePass = !useBuyingPriceRange || (raw.ebay.price >= ebayPriceRange.start && raw.ebay.price <= ebayPriceRange.endInclusive)
    val confidencePass = when (matchPriorityFilter) {
      "High only" -> raw.matchConfidence == MatchConfidence.HIGH
      "Medium and High" -> raw.matchConfidence != MatchConfidence.LOW
      else -> true
    }
    val rankPass = !useRankFilter || ((raw.amazon.rank ?: Int.MAX_VALUE) <= (positiveInteger(maxRank) ?: 100000) && raw.amazon.rank != null)
    if (!pricePass || !rankPass || !confidencePass || (raw.quantityPlan != null && !includeQuantityMatches)) return@mapNotNull null

    val stats = historyStats(raw.historicalPrices, historyPeriod)
    val hypothetical = stats?.takeIf { it.sufficientlySampled }?.let {
      raw.atPrice(it.median, EstimateBasis.HISTORICAL, period = historyPeriod)
    }
    val live = raw.pricing.lowestOffer?.let { raw.atPrice(it.totalPrice, EstimateBasis.CURRENT, it.fulfillment, historyPeriod) }
    when {
      live != null && showCurrentOpportunity && passesProfit(live) -> live
      raw.pricing.noCurrentOffer && showNoOffer && hypothetical != null && passesProfit(hypothetical) -> hypothetical
      // Scarcity leads are explicitly unpriced and separate from qualifying deals.
      raw.pricing.noCurrentOffer && showNoOffer && scarcityResearch && raw.matchConfidence != MatchConfidence.LOW ->
        raw.copy(basis = EstimateBasis.UNPRICED, sellingPrice = 0.0, estimatedFee = 0.0, otherCosts = 0.0,
          profit = 0.0, margin = 0.0, roi = 0.0, historyPeriod = historyPeriod)
      // Ordinary unpriced candidates are hidden by active numerical filters.
      (raw.pricing.noCurrentOffer || live?.hasEstimate == false) && showNoOffer && !useMinimumProfit && !useMinimumMargin && !useMinimumLotProfit -> raw.copy(basis = EstimateBasis.UNPRICED, historyPeriod = historyPeriod)
      live != null && showHistoricalOpportunity && hypothetical != null && passesProfit(hypothetical) &&
        hypothetical.profitPerSale > live.profitPerSale -> hypothetical
      else -> null
    }
  }
}

private fun qualifyingTargetCount(results: List<ScannerDeal>, criteria: ResultCriteria): Int =
  selectResults(results, criteria).asSequence()
    .filter { it.eligibleConfidence && it.basis == EstimateBasis.CURRENT && it.hasEstimate && it.profitPerSale > 0.0 && it.cashSurplus > 0.0 }
    .map { listingKey(it.ebay) }.distinct().count()

private const val PRODUCT_HISTORY_LIMIT = 50
private data class ScanHistoryEntry(
  val key: String, val timestamp: Long, val title: String, val asin: String,
  val image: String, val ebayTitle: String, val ebayUrl: String, val amazonUrl: String,
  val buyingTotal: Double, val sellingPerPack: Double?, val profitPerPack: Double?,
  val margin: Double?, val roi: Double?, val confidence: String, val basis: String,
  val rank: Int?, val category: String, val quantity: String, val cash: Double?, val reason: String,
  val dealSnapshot: Deal? = null
)
private fun ScanHistoryEntry.toJson(): JSONObject = JSONObject().put("key",key).put("timestamp",timestamp)
  .put("title",title).put("asin",asin).put("image",image).put("ebayTitle",ebayTitle)
  .put("ebayUrl",ebayUrl).put("amazonUrl",amazonUrl).put("buyingTotal",buyingTotal)
  .put("sellingPerPack",sellingPerPack ?: JSONObject.NULL).put("profitPerPack",profitPerPack ?: JSONObject.NULL)
  .put("margin",margin ?: JSONObject.NULL).put("roi",roi ?: JSONObject.NULL)
  .put("confidence",confidence).put("basis",basis).put("rank",rank ?: JSONObject.NULL)
  .put("category",category).put("quantity",quantity).put("cash",cash ?: JSONObject.NULL).put("reason",reason)
  .put("dealSnapshot", dealSnapshot?.toSavedJson() ?: JSONObject.NULL)
private fun scanHistoryPrefs(context: Context) =
  context.getSharedPreferences("FlipFinderScanHistory", Context.MODE_PRIVATE)
private fun loadScanHistory(context: Context): List<ScanHistoryEntry> {
  val array = runCatching { JSONArray(scanHistoryPrefs(context).getString("productEntriesV2", "[]")) }.getOrDefault(JSONArray())
  return (0 until minOf(array.length(), PRODUCT_HISTORY_LIMIT)).mapNotNull { i ->
    val row = array.optJSONObject(i) ?: return@mapNotNull null
    val buying = row.optDouble("buyingTotal").takeIf { it.isFinite() && it >= 0 } ?: return@mapNotNull null
    val values = listOf("sellingPerPack","profitPerPack","margin","roi","cash")
      .map { field -> row.optDouble(field).takeIf { it.isFinite() } }
    val basis = row.optString("basis")
    if (row.optString("key").isBlank()) return@mapNotNull null
    val unpriced = basis in listOf("No current offer", "Price or fee unavailable")
    if ((!unpriced && values.any { it == null }) || (unpriced && values.any { it != null })) return@mapNotNull null
    ScanHistoryEntry(row.optString("key"), row.optLong("timestamp"), row.optString("title"),
      row.optString("asin"),row.optString("image"),row.optString("ebayTitle"),row.optString("ebayUrl"),
      row.optString("amazonUrl"),buying,values[0],values[1],values[2],values[3],
      row.optString("confidence"),basis,row.optInt("rank",0).takeIf { it > 0 },
      row.optString("category"),row.optString("quantity"),values[4],row.optString("reason"),
      row.optJSONObject("dealSnapshot")?.let { savedDealFromJson(it) })
  }
}
private fun persistScanHistory(context: Context, entries: List<ScanHistoryEntry>) {
  val array = JSONArray()
  entries.take(PRODUCT_HISTORY_LIMIT).forEach { array.put(it.toJson()) }
  scanHistoryPrefs(context).edit().putString("productEntriesV2", array.toString()).apply()
}
private fun archiveEntry(row: ScannerDeal, timestamp: Long): ScanHistoryEntry? {
  if (!row.buyingTotal.isFinite() || row.buyingTotal < 0 ||
      productFormConflict(row.ebay.identityFacts, row.amazon.identityFacts) != null ||
      refrigeratorModelConflict(row.ebay.title, row.amazon.title) ||
      retailContentsConflict(row.ebay.title, row.amazon.title, row.ebay.size, row.amazon.size) ||
      (row.quantityPlan != null && retailPlanConflict(row.ebay.title, row.amazon.title, row.quantityPlan.ebayUnits, row.quantityPlan.amazonUnits, row.ebay.size, row.amazon.size))) return null
  val priced = row.hasEstimate
  if (priced && listOf(row.sellingPrice,row.profitPerSale,row.margin,row.roi,row.cashSurplus)
      .any { !it.isFinite() }) return null
  return ScanHistoryEntry(listingKey(row.ebay) + "|" + row.amazon.asin, timestamp, row.amazon.title,
    row.amazon.asin, row.amazon.imageUrl, row.ebay.title, row.ebay.url, row.amazon.url, row.buyingTotal,
    if (priced) row.sellingPrice / row.sales else null, row.profitPerSale.takeIf { priced },
    row.margin.takeIf { priced }, row.roi.takeIf { priced }, row.matchConfidence.label,
    if (!priced) "Price or fee unavailable" else if (row.basis == EstimateBasis.HISTORICAL) "Historical estimate" else "Price at scan",
    row.amazon.rank, row.category, row.quantityPlan?.let { "${it.ebayUnits} units → ${it.sellablePacks} × ${it.amazonUnits}-pack · ${it.leftovers} leftover" }.orEmpty(),
    row.cashSurplus.takeIf { priced }, listOf(row.sourceAtScan, row.matchReason, "Selling eligibility at scan: ${row.sellerEligibility.label}").filter { it.isNotBlank() }.joinToString(" · "), row.toSavedDeal())
}
// Keep bounded source identities independently of the 50 visible archive rows.
private const val KNOWN_LISTING_KEY = "knownListingHistoryV1"
private const val KNOWN_LISTING_DAYS = 90L
private const val KNOWN_LISTING_LIMIT = 30_000
private fun loadKnownListingHistory(context: Context, now: Long): Map<String, Long> {
  val known = mutableMapOf<String, Long>()
  fun keep(key: String, url: String, at: Long) {
    if (at !in (now - KNOWN_LISTING_DAYS * DAY_MS)..now) return
    val identity = discoveryListingIdentity(key, url) ?: return
    known[identity] = maxOf(known[identity] ?: 0L, at)
  }
  for (memory in listOf(KNOWN_LISTING_KEY, "reverseRecentListings", "recent")) {
    val raw = discoveryPrefs(context).getString(memory, "{}") ?: "{}"
    val data = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    val keys = data.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      keep(key, "", data.optLong(key, 0))
    }
  }
  // Retained archives can predate the freshness feature. A saved deal has
  // no reliable creation date; its presence is evidence of previous discovery,
  // not evidence that it was checked within the last 24 hours.
  runCatching { loadScanHistory(context) }.getOrDefault(emptyList()).forEach {
    keep(it.key, it.ebayUrl, it.timestamp)
  }
  runCatching { loadDeals(context) }.getOrDefault(mutableListOf()).forEach {
    val identity = discoveryListingIdentity(it.sourceKey, it.ebayUrl)
    if (identity != null && identity !in known) known[identity] = now - 2 * DAY_MS
  }
  return known.entries.sortedByDescending { it.value }.take(KNOWN_LISTING_LIMIT)
    .associate { it.key to it.value }
}
private fun persistKnownListingHistory(context: Context, checked: Collection<String>) {
  val now = System.currentTimeMillis()
  val history = loadKnownListingHistory(context, now).toMutableMap()
  for (key in checked) discoveryListingIdentity(key)?.let { history[it] = now }
  val json = JSONObject()
  history.entries.sortedByDescending { it.value }.take(KNOWN_LISTING_LIMIT)
    .forEach { json.put(it.key, it.value) }
  discoveryPrefs(context).edit().putString(KNOWN_LISTING_KEY, json.toString()).apply()
}

// Older history records contain landed cost, per-pack profit and the quantity label,
// but not the original shipping/fee split. Preserve the archived arithmetic without
// fabricating a referral percentage. New history records keep the exact deal snapshot.
private fun ScanHistoryEntry.toSavedDeal(): Deal {
  dealSnapshot?.let { return it.copy(sourceKey = key, status = "Watching") }
  val quantityMatch = Regex("([0-9]+) units → ([0-9]+) × ([0-9]+)-pack · ([0-9]+) leftover").matchEntire(quantity)
  val lotUnits = quantityMatch?.groupValues?.get(1)?.toIntOrNull()
  val packUnits = quantityMatch?.groupValues?.get(3)?.toIntOrNull()
  val quantityKnown = quantity.isBlank() || (lotUnits != null && packUnits != null && packUnits in 1..lotUnits)
  val share = if (lotUnits != null && packUnits != null && quantityKnown) packUnits.toDouble() / lotUnits else 1.0
  val allocated = buyingTotal * share
  val sale = sellingPerPack
  val net = profitPerPack
  val combinedCosts = if (sale != null && net != null) sale - allocated - net else null
  val priced = quantityKnown && sale != null && sale.isFinite() && sale >= 0.0 &&
    combinedCosts != null && combinedCosts.isFinite() && combinedCosts >= -0.000001
  val name = title + (if (quantityMatch != null && quantityKnown) " — per ${packUnits}-pack (allocated cost)" else "")
  val notes = listOfNotNull("Archived ${timeLabel(timestamp)} · $basis · $confidence priority. Verify current prices and match.",
    reason, "eBay title at scan: $ebayTitle", quantity.takeIf { it.isNotBlank() }?.let { "$it. Full eBay lot cost ${money(buyingTotal)}." },
    cash?.let { "Archived cash surplus after full lot cost: ${money(it)}." },
    "Older archive: eBay cost already includes shipping; original shipping split and fee breakdown were not stored.",
    if (priced) "Other costs combine archived fees and expenses to reproduce the original per-pack profit. Referral percentage is not separately known."
    else "Unpriced watch only: complete missing selling price and fee information before calculating profit.").joinToString("\n")
  return Deal(name, allocated, if (priced) sale ?: 0.0 else 0.0, 0.0, 0.0,
    if (priced) (combinedCosts ?: 0.0).coerceAtLeast(0.0) else 0.0, category, ebayUrl, amazonUrl,
    notes, "Watching", key, priced)
}

@Composable
private fun SaveDealAction(saved: Boolean, onSave: () -> Unit) {
  OutlinedButton(onClick = onSave, enabled = !saved, modifier = Modifier.fillMaxWidth()) {
    Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(if (saved) "Saved" else "Save Deal")
  }
}

@Composable
private fun ArchivedProductCard(entry: ScanHistoryEntry, expanded: Boolean, toggle: () -> Unit,
  saved: Boolean, onSave: () -> Unit, defaultPeriod: HistoryPeriod) {
  val archiveAsin = remember(entry.asin, entry.amazonUrl, entry.key) {
    resolvedHistoryAsin(entry.asin, entry.amazonUrl, entry.key)
  }
  val invalidCompositeEstimate = (entry.quantity.isNotBlank() &&
    (componentPackageRisk(entry.title) || componentPackageRisk(entry.ebayTitle))) ||
    functionalComponentConflict(entry.ebayTitle, entry.title) != null ||
    productFormConflict(entry.ebayTitle, entry.title) != null ||
    refrigeratorModelConflict(entry.ebayTitle, entry.title) ||
    retailContentsConflict(entry.ebayTitle, entry.title) ||
    retainedRetailPlanConflict(entry.ebayTitle, entry.title, entry.quantity)
  FinderCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(Modifier.fillMaxWidth().clickable(onClick = toggle), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (entry.image.isNotBlank()) AsyncImage(model = entry.image, contentDescription = null, modifier = Modifier.size(48.dp))
        Column(Modifier.weight(1f)) {
          Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = if (expanded) 5 else 2, overflow = TextOverflow.Ellipsis)
          Text("${entry.confidence} · ${entry.basis}", style = MaterialTheme.typography.labelSmall)
          val profit = entry.profitPerPack.takeUnless { invalidCompositeEstimate }
          Text(if (invalidCompositeEstimate) "Match estimate needs recheck"
            else profit?.let { "${money(it)} / pack" } ?: "Unpriced · no current offer",
            color = when { profit == null -> Color(0xFFFBBF24); profit >= 0 -> Color(0xFF4ADE80); else -> MaterialTheme.colorScheme.error },
            style = MaterialTheme.typography.titleMedium)
        }
        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (expanded) "Collapse product" else "Expand product")
      }
      CopyIdentifierLine("ASIN", archiveAsin.orEmpty())
      Text("${timeLabel(entry.timestamp)} · ${entry.category}", style = MaterialTheme.typography.labelSmall)
      if (expanded) {
        HorizontalDivider()
        MetricLine("eBay with shipping", money(entry.buyingTotal))
        MetricLine("Amazon per pack", entry.sellingPerPack?.let { money(it) } ?: "Unavailable")
        MetricLine("Margin / ROI", if (!invalidCompositeEstimate && entry.margin != null && entry.roi != null) "${percent(entry.margin)} / ${percent(entry.roi)}" else "Unavailable")
        MetricLine("Main rank", entry.rank?.let { "#$it" } ?: "Unavailable")
        Text(entry.ebayTitle, style = MaterialTheme.typography.bodySmall)
        if (entry.quantity.isNotBlank()) {
          Text(entry.quantity, style = MaterialTheme.typography.bodySmall)
          MetricLine("Cash after lot", entry.cash?.takeUnless { invalidCompositeEstimate }?.let { money(it) } ?: "Unavailable")
        }
        Text(entry.reason, style = MaterialTheme.typography.bodySmall)
        Text(if (entry.profitPerPack == null) "Archived match; no reliable price was available at scan."
          else "Archived estimate; verify current pricing and exact match.", style = MaterialTheme.typography.labelSmall)
        ProductLink("Open eBay listing", entry.ebayUrl)
        ProductLink("Open Amazon product", entry.amazonUrl)
        StoredHistoricalDataSection(
          archiveAsin, defaultPeriod,
          "The archived Amazon ASIN is missing or inconsistent. Open the exact Amazon product separately to verify its identity.")
      }
      if (invalidCompositeEstimate) Text("Archived identity or package estimate may be incorrect. Rescan the exact listing before using or saving this estimate.",
        style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24))
      else SaveDealAction(saved, onSave)
    }
  }
}

private data class ReverseCatalogCandidate(val product: AmazonProduct, val source: DiscoveryQuery)
private data class ReverseEconomics(val beforePurchasePerPack: Double, val requiredProfitPerPack: Double,
  val requiredLotProfit: Double) {
  val ceilingPerPack: Double get() = beforePurchasePerPack - requiredProfitPerPack
  // Allocated per-pack profit and full-lot cash surplus both have to pass.
  fun fullLotCeiling(sales: Int, allocatedFraction: Double): Double =
    if (sales <= 0 || allocatedFraction <= 0.0) 0.0 else
      minOf(beforePurchasePerPack * sales - requiredLotProfit, ceilingPerPack * sales / allocatedFraction)
}
private data class ReverseTarget(val candidate: ReverseCatalogCandidate, val pricing: AmazonPriceResult,
  val economics: ReverseEconomics) {
  val product: AmazonProduct get() = candidate.product
}

// Already verified eBay listing and identity matches, not raw search summaries.
// Keep the original listing and match evidence; only its Amazon price is missing.
private data class ReverseUnpricedCheck(val listing: EbayListing, val source: DiscoveryQuery,
  val key: String, val matches: List<Match>, val regularReason: String,
  val previousOutcome: ReverseListingEvaluation? = null)

private data class ReverseListingEvaluation(val outcome: String, val priority: Int) {
  val qualifies: Boolean get() = priority == 3
}

private fun reverseFollowUpProducts(checks: List<ReverseUnpricedCheck>, cap: Int = 20): List<AmazonProduct> =
  checks.flatMap { check -> check.matches.map { it to check.key } }
    .groupBy { it.first.product.asin }.entries.sortedWith(
      compareByDescending<Map.Entry<String, List<Pair<Match, String>>>> { entry ->
        entry.value.maxOf { it.first.confidence.priority }
      }.thenByDescending { entry -> entry.value.map { it.second }.distinct().size }
        .thenByDescending { entry -> entry.value.any { it.first.quantityPlan != null } }
        .thenBy { it.key })
    .take(cap.coerceIn(0, 120)).map { it.value.first().first.product }

private fun reverseRequiredProfit(criteria: ResultCriteria?, packPrice: Double): Double {
  if (criteria == null) return 0.0
  val profit = (finiteNumber(criteria.minimumScannerProfit) ?: 0.0).coerceAtLeast(0.0)
  val marginProfit = (finiteNumber(criteria.minimumScannerMargin) ?: 0.0).coerceAtLeast(0.0) * packPrice / 100.0
  return when {
    criteria.useMinimumProfit && criteria.useMinimumMargin ->
      if (criteria.requireBothFilters) maxOf(profit, marginProfit) else minOf(profit, marginProfit)
    criteria.useMinimumProfit -> profit
    criteria.useMinimumMargin -> marginProfit
    else -> 0.0
  }
}
private fun reverseEconomics(product: AmazonProduct, pricing: AmazonPriceResult,
  config: ScanConfig): ReverseEconomics? = reverseQuoteEconomics(pricing, config)

private fun reverseQuoteEconomics(pricing: AmazonPriceResult, config: ScanConfig): ReverseEconomics? {
  val offer = pricing.lowestOffer ?: return null
  if (offer.currency != "USD" || offer.totalPrice <= 0.0) return null
  val fee = pricing.fbaFeeAt(offer.totalPrice)?.total ?: return null
  val extra = config.extraCosts + config.fbaExtra
  val economics = ReverseEconomics(offer.totalPrice - fee - extra,
    reverseRequiredProfit(config.targetCriteria, offer.totalPrice), config.targetCriteria.lotProfitThreshold())
  // A lot minimum need not be attainable on one pack if bulk discovery is on.
  return economics.takeIf { it.ceilingPerPack >= 0.01 &&
    (config.quantityMode || it.fullLotCeiling(1, 1.0) >= 0.01) }
}
// Search caps are acquisition ceilings, not an assertion of the seller's
// lot count. Shipping/imports and actual package count are checked later.
private fun valueFirstCeiling(economics: ReverseEconomics, packs: Int, userMax: Double?): Double =
  minOf(economics.fullLotCeiling(packs, 1.0), userMax ?: 1000000.0, 1000000.0)
private fun valueFirstAffordable(ceiling: Double, userMin: Double?): Boolean =
  ceiling.isFinite() && kotlin.math.floor(ceiling * 100.0) / 100.0 >= maxOf(0.01, userMin ?: 0.01)
private fun valueFirstPriceCap(limit: Int): Int = when {
  limit <= 100 -> 60
  limit <= 200 -> 100
  else -> 120
}
private const val VALUE_FIRST_BULK_PROBE_PACKS = 5

private fun reverseBarcode(product: AmazonProduct): String? {
  val gtin = product.identifiers.distinct().singleOrNull() ?: return null
  if (!gtin.matches(Regex("[0-9]{14}"))) return null
  return when {
    gtin.startsWith("000000") -> gtin.takeLast(8)
    gtin.startsWith("00") -> gtin.takeLast(12)
    gtin.startsWith("0") -> gtin.takeLast(13)
    else -> gtin
  }
}
private fun reverseModelQuery(product: AmazonProduct): String? {
  val brand = product.brand.trim()
  if (knownValue(brand).isBlank() || brand.length > 60 || excludedResearchTitle(brand)) return null
  val models = (listOf(product.model) + product.models).map { it.trim() }
    .filter { it.matches(Regex("""[A-Za-z0-9][A-Za-z0-9._-]{2,23}""")) &&
      it.any { c -> c.isDigit() } && !it.matches(Regex("""B0[A-Z0-9]{8}""", RegexOption.IGNORE_CASE)) &&
      !it.matches(modelYearPattern) && !it.lowercase(Locale.US).matches(modelMeasurePattern) &&
      !excludedResearchTitle(it) }
    .distinctBy { modelValue(it) }
  val model = models.firstOrNull { containsPhrase(product.title, it) } ?: models.singleOrNull() ?: return null
  return "$brand $model"
}

private fun reverseKeyword(product: AmazonProduct, shorter: Boolean = false): String {
  // Catalog titles commonly repeat brand and quantity. Search by the product
  // itself, not the Amazon packaging; identity checks still use the raw data.
  val cleaned = stripQuantity(cleanCatalogTitle(product.title))
    .replace(Regex("""\b(?:lots?|bulk|wholesale|multipack|pack|count)\b""", RegexOption.IGNORE_CASE), " ")
  val words = Regex("""[A-Za-z0-9]+(?:[.\-][A-Za-z0-9]+)*""").findAll(cleaned)
    .map { it.value }.filter { it.lowercase(Locale.US) !in titleNoise }.toList()
  val brand = if (product.identityFacts.brandKey.isNotBlank() && !containsPhrase(cleaned, product.brand))
    listOf(product.brand) else emptyList()
  return (brand + words).distinctBy { it.lowercase(Locale.US) }
    .take(if (shorter) 6 else 9).joinToString(" ")
}
private val reverseColorWords = setOf("black", "white", "red", "blue", "green", "pink",
  "purple", "yellow", "orange", "gray", "grey", "brown", "silver", "gold")
private val reverseVariantWords = setOf("bold", "fine", "medium", "extra-fine", "ultra-fine",
  "unscented", "scented", "refill", "refills", "left", "right", "large", "small")
private val reverseQueryFiller = setOf("premium", "professional", "quality", "ultimate", "deluxe",
  "best", "improved", "value", "exclusive")
private fun reverseHasPhysicalPack(product: AmazonProduct): Boolean =
  product.explicitPhysicalPackCount()?.let { it == product.quantityEvidence.count } == true

// Multi-pack discovery is intentionally stricter than ordinary catalog
// matching. Count/ct alone can describe contents of ONE package, not a
// seller's retail inventory. Keepa packageQuantity is only a seed signal.
private const val RETAIL_DISCOVERY_MAX_PACK = 24
private val retailOuterPackAfter = Regex(
  """\b(?:pack)\s+of\s+($QUANTITY_TOKEN)\b""", RegexOption.IGNORE_CASE)
private val retailOuterPackBefore = Regex(
  """\b($QUANTITY_TOKEN|$PACK_ALIAS)\s*[-‐‑– ]?\s*(?:packs?|pks?)\b(?!\s+of\s+)""",
  RegexOption.IGNORE_CASE)
private val retailNamedUnitCount = Regex(
  """(?<![A-Za-z0-9./-])($QUANTITY_TOKEN|single)\s+(?:$PHYSICAL_UNIT_NOUN)\b""",
  RegexOption.IGNORE_CASE)
private val retailContainerCount = Regex(
  """(?<![A-Za-z0-9./-])($QUANTITY_TOKEN|single)\s+(?:bottles?|jars?|tubs?|tins?|cans?|cartons?|boxes?|tubes?|rolls?)\b""",
  RegexOption.IGNORE_CASE)
private val contentsOnlyClues = Regex(
  """\b(?:softgels?|capsules?|tablets?|pills?|gummies|servings?|wipes?|diapers?|tissues?|breast\s*milk\s+storage\s+bags?|sachets?|tea\s+bags?|coffee\s+pods?|k[- ]?cups?|sheets?|labels?|pieces?|stickers?|disposable\s+gloves?)\b""",
  RegexOption.IGNORE_CASE)
private fun retailSignalCounts(pattern: Regex, text: String): Set<Int> =
  pattern.findAll(text).mapNotNull { countToken(it.groupValues[1]) }.toSet()
private fun retailDiscoveryRejection(product: AmazonProduct, allowSingle: Boolean = false): String? {
  val pack = product.quantityEvidence.count ?: return "retail pack not confirmed"
  if (!reverseHasPhysicalPack(product)) return "retail pack not confirmed"
  if (componentPackageRisk(product.title)) return "retail contents/composite"
  if (pack > RETAIL_DISCOVERY_MAX_PACK) return "large count, outside retail-pack lane"
  if (pack < 2 && !allowSingle) return "single package, not a multipack seed"
  // Only the validated measured multipack rule may discard the explicitly
  // single outer package marker. All other products retain raw count wording.
  val text = product.title + " " + (product.measuredPackUnitSize ?: product.size)
  // Check the RAW wording; normalizedAmazonCountText deliberately collapses
  // some one-factor nests for regular comparison, which is not sufficient
  // to establish an outer retail pack.
  val outer = retailSignalCounts(retailOuterPackAfter, text) + retailSignalCounts(retailOuterPackBefore, text)
  val named = retailSignalCounts(retailNamedUnitCount, text)
  val containers = retailSignalCounts(retailContainerCount, text)
  if (outer.any { it != pack }) return "outer package count differs"
  if (contentsOnlyClues.containsMatchIn(text) && pack > 1 && pack !in containers)
    return "package contents, outer retail units not corroborated"
  if (pack in outer || pack in named || pack in containers) return null
  // A one-unit sibling is eligible only with an explicit single count,
  // never a structured-only 1. Its own live quote and matching still apply.
  if (allowSingle && pack == 1 && !contentsOnlyClues.containsMatchIn(text)) return null
  return "count/ct without retail pack wording"
}

private val retailSupplyDuration = Regex(
  """\b[0-9]{1,3}\s*[- ]?\s*(?:days?|weeks?|months?)\s+supply\b""", RegexOption.IGNORE_CASE)
private fun retailFamilyText(product: AmazonProduct): String {
  var clean = stripQuantity(normalizedAmazonCountText(cleanCatalogTitle(product.title)))
  clean = retailSupplyDuration.replace(clean, " ")
  // For discovery only, omit an explicit model token so a pack-specific
  // SKU does not hide independently listed sibling packs. Never mutate
  // the original catalog row or identifiers used by final matching.
  for (model in (product.models + product.model).distinct()) {
    val code = model.trim()
    if (code.length in 4..30 && code.any { it.isLetter() } && code.any { it.isDigit() }) {
      clean = Regex("""(?<![A-Za-z0-9])${Regex.escape(code)}(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE).replace(clean, " ")
    }
  }
  return clean.replace(Regex("""\s+"""), " ").trim()
}
private fun retailFamilyKeyword(product: AmazonProduct): String {
  val clean = retailFamilyText(product)
  if (meaningfulTitle(clean).size < 3 || product.identityFacts.brandKey.isBlank()) return ""
  return reverseBulkKeyword(product.copy(title = clean)).takeIf { titleWords(it).size >= 3 }.orEmpty()
}
private fun retailFamilyWords(product: AmazonProduct): Set<String> =
  meaningfulTitle(retailFamilyText(product)).filterNot { it in quantityNoise || it in reverseQueryFiller }.toSet()

// Candidate relationship, not unit identity: each resulting ASIN is priced
// separately and must pass the existing strict eBay-to-ASIN checks.
private fun retailFamilyRelated(seed: AmazonProduct, other: AmazonProduct): Boolean {
  if (seed.asin == other.asin || seed.quantityEvidence.count == other.quantityEvidence.count ||
      retailDiscoveryRejection(other, allowSingle = true) != null) return false
  val a = seed.identityFacts
  val b = other.identityFacts
  if (productFormConflict(a, b) != null) return false
  if (refrigeratorModelConflict(seed.title, other.title) || retailContentsConflict(seed.title, other.title, seed.size, other.size)) return false
  if (a.brandKey.isBlank() || a.brandKey != b.brandKey ||
      a.brandKey !in a.brandPhrases || b.brandKey !in b.brandPhrases) return false
  val left = retailFamilyWords(seed)
  val right = retailFamilyWords(other)
  val shared = left.intersect(right).size
  if (shared < 3 || shared.toDouble() / minOf(left.size, right.size).coerceAtLeast(1) < 0.80 ||
      2.0 * shared / (left.size + right.size).coerceAtLeast(1) < 0.70) return false
  if (measurementConflictReason(a.titleMeasures, b.titleMeasures) != null ||
      measurementConflictReason(a.sizeMeasures, b.sizeMeasures) != null ||
      measurementConflictReason(a.combinedMeasures, b.combinedMeasures) != null) return false
  val colorsA = a.words.intersect(reverseColorWords)
  val colorsB = b.words.intersect(reverseColorWords)
  if (colorsA.isNotEmpty() && colorsB.isNotEmpty() && colorsA != colorsB) return false
  if (seed.color.isNotBlank() && other.color.isNotBlank() &&
      knownValue(seed.color) != knownValue(other.color)) return false
  val variantsA = a.words.intersect(reverseVariantWords)
  val variantsB = b.words.intersect(reverseVariantWords)
  if (variantsA.isNotEmpty() && variantsB.isNotEmpty() && variantsA != variantsB) return false
  val rolesA = a.offered.roles
  val rolesB = b.offered.roles
  if (rolesA != rolesB) return false
  if (materialConflict(seed.title, other.title, seed.material, other.material)) return false
  return true
}

// Search wording only: do not require the Amazon retail SKU for a bulk lot.
// Preserve title variants and meaningful product words; identity checks still
// use the unmodified catalog titles, identifiers and structured attributes.
private fun reverseBulkKeyword(product: AmazonProduct): String {
  val cleaned = stripQuantity(cleanCatalogTitle(product.title)).replace(
    Regex("""\b([0-9]+(?:\.[0-9]+)?)\s+(mm|cm|oz|ml|g|kg|mg|lb|gb|tb)\b""", RegexOption.IGNORE_CASE)) {
      it.groupValues[1] + it.groupValues[2]
    }
  // Pen titles often repeat point/ink as descriptors. If the exact width
  // and color are already explicit, requiring these extra words can miss
  // a genuine listing ("Pilot G2 Black Bold Gel Pens 1.0mm").
  val penTitle = titleWords(cleaned).any { it == "pen" || it == "pens" }
  val redundantPenWords = if (penTitle && measurementTokens(cleaned).any { it.endsWith("mm") })
    setOf("point", "ink") else emptySet()
  val words = Regex("""[A-Za-z0-9]+(?:[.\-][A-Za-z0-9]+)*""").findAll(cleaned)
    .map { it.value }.filter {
      val lower = it.lowercase(Locale.US)
      lower !in titleNoise && lower !in reverseQueryFiller && lower !in redundantPenWords &&
        lower !in setOf("lots", "lot", "bulk", "wholesale", "multipack", "pack", "packs", "count")
    }.toList()
  val brand = if (product.identityFacts.brandKey.isNotBlank() && !containsPhrase(cleaned, product.brand))
    listOf(product.brand) else emptyList()
  val explicitVariants = words.filter { word ->
    val lower = word.lowercase(Locale.US)
    lower in reverseColorWords || lower in reverseVariantWords || measurementTokens(word).isNotEmpty()
  }.distinctBy { it.lowercase(Locale.US) }
  val titleModels = words.filter { word -> word.any { it.isLetter() } && word.any { it.isDigit() } &&
    measurementTokens(word).isEmpty() }.distinctBy { it.lowercase(Locale.US) }.take(2)
  val titleVariants = (explicitVariants.take(5) + titleModels).distinctBy { it.lowercase(Locale.US) }
  // Include a simple structured color if it isn't already in the title; avoid
  // adding complex multi-color descriptions or packaging-specific model IDs.
  val color = product.color.trim().lowercase(Locale.US).takeIf { it in reverseColorWords }
  val supplyVariants = if (countedSupplyKind(product.title) != null)
    supplyThickness.findAll(product.title + " " + product.size)
      .map { it.groupValues[1] + " " + it.groupValues[2] }.distinct().take(1).toList() else emptyList()
  val variants = (supplyVariants + titleVariants + listOfNotNull(color)).distinctBy { it.lowercase(Locale.US) }
  val variantKeys = variants.map { it.lowercase(Locale.US) }.toSet()
  val baseBudget = (12 - brand.size - variants.size).coerceIn(2, 5)
  val base = words.filterNot { it.lowercase(Locale.US) in variantKeys }.take(baseBudget)
  return (brand + base + variants).distinctBy { it.lowercase(Locale.US) }
    .take(12).joinToString(" ").ifBlank { reverseKeyword(product) }
}

// A summary with clearly different color or unit measurements is not a
// promising match for that ASIN. Keep it in bounded exploration if needed;
// other priced ASINs may be compatible. Never relax final identity matching.
private fun reverseSummaryVariantMismatch(listing: EbayListing, product: AmazonProduct): Boolean {
  if (explicitProductVariantReason(listing, product) != null) return true
  val colorsA = listing.identityFacts.words.intersect(reverseColorWords)
  val colorsB = product.identityFacts.words.intersect(reverseColorWords)
  return colorsA.isNotEmpty() && colorsB.isNotEmpty() && colorsA.intersect(colorsB).isEmpty()
}

// Process-local identity cache. No persistent catalog, no seller data,
// no price/offer/fee reuse. Bypass on explicit keyword and rank-filter scans.
private object ReverseCatalogCache {
  private data class Entry(val at: Long, val products: List<AmazonProduct>)
  private val entries = linkedMapOf<String, Entry>()
  private const val TTL_MS = 10 * 60 * 1000L
  private const val MAX_ENTRIES = 48
  @Synchronized fun get(path: String): List<AmazonProduct>? {
    val entry = entries[path] ?: return null
    if (SystemClock.elapsedRealtime() - entry.at >= TTL_MS) {
      entries.remove(path)
      return null
    }
    return entry.products
  }
  @Synchronized fun put(path: String, products: List<AmazonProduct>) {
    if (products.isEmpty()) return
    entries.remove(path)
    entries[path] = Entry(SystemClock.elapsedRealtime(), products.toList())
    while (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
  }
  @Synchronized fun clear() { entries.clear() }
}

private fun reverseCatalogRejection(product: AmazonProduct, criteria: ResultCriteria?): String? {
  if (!product.asin.matches(Regex("[A-Z0-9]{10}"))) return "invalid ASIN"
  if (product.isParent) return "parent variation"
  if (product.quantityEvidence.conflict) return "conflicting Amazon physical count"
  if (alternativeListing(product.title, product.brand)) return "alternative product"
  if (choiceListing(product.title)) return "ambiguous variation"
  if (excludedResearchTitle(product.title)) return "excluded product"
  val rank = product.rank
  if (criteria != null && criteria.useRankFilter && (rank == null || rank >
      (positiveInteger(criteria.maxRank) ?: 100000))) return "rank filter"
  if (reverseBarcode(product) != null || (product.identityFacts.brandKey.isNotBlank() &&
      (product.identityFacts.normalizedModel.isNotBlank() || product.identityFacts.meaningful.size >= 3))) return null
  return "insufficient catalog identity"
}
private fun reverseCatalogEvidence(product: AmazonProduct): Int =
  (if (reverseBarcode(product) != null) 8 else 0) +
    (if (product.identityFacts.brandKey.isNotBlank()) 3 else 0) +
    (if (product.identityFacts.normalizedModel.isNotBlank()) 2 else 0) +
    (if (product.quantityEvidence.count != null) 2 else 0) +
    (if (product.rank != null) 1 else 0)

// Rank is only a coarse demand clue within a discovery family, not a sales
// estimate or a hard cross-category exclusion.
private fun reverseCatalogPriority(product: AmazonProduct): Double {
  val rankBoost = product.rank?.takeIf { it > 0 }?.let {
    (6.0 - kotlin.math.log10(it.toDouble())).coerceIn(0.0, 6.0)
  } ?: 0.0
  val packBoost = when (product.quantityEvidence.count) {
    1 -> 2.0
    2, 3, 4 -> 1.0
    else -> 0.0
  }
  return reverseCatalogEvidence(product) + rankBoost + packBoost
}

private fun reverseRecentAsins(context: Context, now: Long, memoryKey: String = "reverseRecentAsins",
  windowMs: Long = DAY_MS): MutableMap<String, Long> {
  val raw = discoveryPrefs(context).getString(memoryKey, "{}") ?: "{}"
  val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
  val result = mutableMapOf<String, Long>()
  val keys = json.keys()
  while (keys.hasNext()) {
    val key = keys.next()
    val timestamp = json.optLong(key, 0)
    if (timestamp in (now - windowMs)..now) result[key] = timestamp
  }
  return result
}
private fun saveReverseRecentAsins(context: Context, recent: Map<String, Long>, processed: Set<String>,
  memoryKey: String = "reverseRecentAsins") {
  val now = System.currentTimeMillis()
  val updated = recent.toMutableMap()
  processed.forEach { updated[it] = now }
  val json = JSONObject()
  updated.entries.sortedByDescending { it.value }.take(6000).forEach { json.put(it.key, it.value) }
  discoveryPrefs(context).edit().putString(memoryKey, json.toString()).apply()
}

// Preserve family-level round-robin coverage, but don't use the first two
// or three slots on nearly identical pack sizes when distinct verified sizes
// are available. Fresh ASINs stay ahead of previously researched ones.
// This reorders only eligible products, never changes a quantity or match.
private fun diversifyReversePackSizes(ordered: List<AmazonProduct>,
  recentAsins: Map<String, Long>): List<AmazonProduct> {
  val (confirmed, unconfirmed) = ordered.partition { reverseHasPhysicalPack(it) }
  val (fresh, recent) = confirmed.partition { it.asin !in recentAsins }
  fun distinctPacksFirst(rows: List<AmazonProduct>): List<AmazonProduct> {
    val seen = mutableSetOf<Int>()
    val first = mutableListOf<AmazonProduct>()
    val remainder = mutableListOf<AmazonProduct>()
    for (product in rows) {
      val count = product.quantityEvidence.count
      if (count != null && seen.add(count)) first.add(product)
      else remainder.add(product)
    }
    return first + remainder
  }
  return distinctPacksFirst(fresh) + distinctPacksFirst(recent) + unconfirmed
}

private fun balancedReverseCatalog(groups: List<List<ReverseCatalogCandidate>>, cap: Int): List<ReverseCatalogCandidate> {
  val seen = mutableSetOf<String>()
  val result = mutableListOf<ReverseCatalogCandidate>()
  for (i in 0 until (groups.maxOfOrNull { it.size } ?: 0)) {
    for (group in groups) {
      val item = group.getOrNull(i) ?: continue
      if (seen.add(item.product.asin)) result.add(item)
      if (result.size >= cap) return result
    }
  }
  return result
}

// Estimate a single listing, never assume that multiple eBay lots are available.
// Unknown shipping and quantity are handled as uncertainty, not as verified zero
// shipping or a fabricated pack count.
private data class ReverseSummaryEconomics(val sales: Int, val allocation: Double,
  val ceiling: Double, val net: Double, val cash: Double, val certainQuantity: Boolean) {
  val room: Double get() = minOf(net, cash)
}
private fun reverseSummaryEconomics(listing: EbayListing, target: ReverseTarget,
  quantityMode: Boolean): ReverseSummaryEconomics {
  val available = listing.quantityEvidence.count
  val amazonCount = target.product.quantityEvidence.count
  val quantityKnown = !listing.quantityEvidence.conflict && !target.product.quantityEvidence.conflict &&
    available != null && amazonCount != null &&
    target.product.explicitPhysicalPackCount() == amazonCount
  val plan = if (quantityMode && quantityKnown && available != null && amazonCount != null &&
      available > amazonCount && amazonCount > 0) QuantityPlan(available, amazonCount) else null
  // Known mismatched quantities with no valid conversion cannot produce a
  // sellable pack. Keep unknown quantities in the normal exploration path.
  if (quantityKnown && available != amazonCount && plan == null)
    return ReverseSummaryEconomics(0, 0.0, 0.0, -listing.price, -listing.price, true)
  val sales = plan?.sellablePacks ?: 1
  val allocation = plan?.let { (it.sellablePacks * it.amazonUnits).toDouble() / it.ebayUnits } ?: 1.0
  val landed = listing.price + (listing.shipping ?: 0.0) + (listing.importCost ?: 0.0)
  val economics = target.economics
  return ReverseSummaryEconomics(sales, allocation, economics.fullLotCeiling(sales, allocation),
    economics.beforePurchasePerPack - landed * allocation / sales,
    economics.beforePurchasePerPack * sales - landed, quantityKnown)
}
private data class ReverseIdentity(val brand: String, val words: Set<String>,
  val identifiers: Set<String>, val models: Set<String>)
private fun reverseIdentity(listing: EbayListing): ReverseIdentity =
  ReverseIdentity(listing.identityFacts.brandKey, listing.identityFacts.quantityWords, listing.identityFacts.idKeys,
    listing.identityFacts.modelKeys)
private fun reverseIdentity(product: AmazonProduct): ReverseIdentity =
  ReverseIdentity(product.identityFacts.brandKey, product.identityFacts.quantityWords, product.identityFacts.idKeys,
    product.identityFacts.modelKeys)
private fun reverseSummaryOverlap(a: ReverseIdentity, b: ReverseIdentity): Double =
  a.words.intersect(b.words).size.toDouble() / minOf(a.words.size, b.words.size).coerceAtLeast(1)
private fun reverseRelatedSummary(a: ReverseIdentity, b: ReverseIdentity): Boolean {
  if (a.brand.isNotBlank() && b.brand.isNotBlank() && a.brand != b.brand) return false
  return a.identifiers.intersect(b.identifiers).isNotEmpty() || reverseSummaryOverlap(a, b) >= 0.50
}
private fun reverseClearlyImpossible(listing: EbayListing, target: ReverseTarget,
  quantityMode: Boolean, estimate: ReverseSummaryEconomics = reverseSummaryEconomics(listing, target, quantityMode)): Boolean {
  // Do not eliminate an unknown-quantity lot just because it costs more than
  // one Amazon pack. Summary shipping can change, so prune using item price alone.
  // Require the known pack count to be explicit in the title for early exclusion.
  val explicitCount = listing.quantityEvidence.count
  val titleConfirmsCount = explicitCount != null && (explicitCount in listing.titleCounts ||
    supplyContentsEvidence(listing.title, listing.size)?.packages == explicitCount)
  val reliableForPruning = !quantityMode || (estimate.certainQuantity && titleConfirmsCount)
  return reliableForPruning && (estimate.sales == 0 || listing.price > estimate.ceiling + 0.005)
}
private fun reverseSummaryScore(listing: EbayListing, target: ReverseTarget, quantityMode: Boolean,
  a: ReverseIdentity, b: ReverseIdentity,
  estimate: ReverseSummaryEconomics = reverseSummaryEconomics(listing, target, quantityMode)): Double {
  val evidence = listingEvidence(listing, quantityMode)
  if (evidence < 0) return -1000.0
  val barcode = a.identifiers.intersect(b.identifiers).isNotEmpty()
  val brand = a.brand.isNotBlank() && a.brand == b.brand
  val model = a.models.intersect(b.models).isNotEmpty()
  val surplus = minOf(estimate.net - target.economics.requiredProfitPerPack,
    (estimate.cash - target.economics.requiredLotProfit) / estimate.sales.coerceAtLeast(1))
  // Economics is the primary ranking signal. Identity evidence and shipping
  // certainty prevent generic cheap items from dominating the verification queue.
  return evidence * 0.6 + (if (barcode) 28.0 else 0.0) + (if (brand) 10.0 else 0.0) +
    (if (model) 15.0 else 0.0) + reverseSummaryOverlap(a, b) * 24.0 +
    (if (surplus >= 0.0) 22.0 else -20.0) +
    (surplus / maxOf(1.0, target.economics.ceilingPerPack)).coerceIn(-2.0, 1.0) * 16.0 +
    (estimate.cash / 20.0).coerceIn(-4.0, 6.0) * 3.0 +
    (if (listing.shipping != null) 5.0 else -5.0) -
    (if (reverseSummaryVariantMismatch(listing, target.product)) 45.0 else 0.0) +
    (if (quantityMode && estimate.room > 0.0 && estimate.certainQuantity &&
      (estimate.sales > 1 || estimate.allocation < 1.0)) 15.0 else 0.0)
}
private enum class ReverseBulkFocus { LOT, PACK, VARIANT }
private fun reverseInitialBulkFocus(index: Int, automaticAdaptive: Boolean): ReverseBulkFocus =
  if (!automaticAdaptive) ReverseBulkFocus.VARIANT else when (index % 3) {
    0 -> ReverseBulkFocus.LOT
    1 -> ReverseBulkFocus.PACK
    else -> ReverseBulkFocus.VARIANT
  }

private val reverseBulkHint = Regex("""\b(?:bulk|lots?|wholesale|cases?|cartons?|dozens?|multi[- ]?packs?|bundles?)\b""", RegexOption.IGNORE_CASE)
private val reverseQtyHint = Regex("""\b(?:qty|quantity)\s*[:=]?\s*(?:[2-9]|[1-9][0-9]{1,2})\b""", RegexOption.IGNORE_CASE)
private val reverseLeadingNumberHint = Regex("""^\s*(?:new\s+)?(?:[2-9]|[1-9][0-9])\s+(?=[a-z])""", RegexOption.IGNORE_CASE)

private fun reverseUnconfirmedCount(listing: EbayListing): Boolean =
  listing.quantityEvidence.count == null ||
    (listing.quantityEvidence.count == 1 && !listing.quantityEvidence.textConfirmed)

private fun reversePossibleBulkHint(listing: EbayListing): Boolean =
  !(listing.identityFacts.kind != null) && !listing.quantityEvidence.conflict &&
    (listing.reportedPackHints.any { it > 1 } || reverseBulkHint.containsMatchIn(listing.title) ||
      reverseQtyHint.containsMatchIn(listing.title) || reverseLeadingNumberHint.containsMatchIn(listing.title))

// Additional detail slots require independent identity evidence. Neither
// brand alone nor an attractive price justifies an exploratory request.
private fun reverseCredibleIdentity(listing: EbayListing, product: AmazonProduct,
  a: ReverseIdentity, b: ReverseIdentity): Boolean {
  if (a.brand.isNotBlank() && b.brand.isNotBlank() && a.brand != b.brand) return false
  val barcode = a.identifiers.intersect(b.identifiers).isNotEmpty()
  val sameModel = a.models.intersect(b.models).isNotEmpty()
  val brandVerified = b.brand.isNotBlank() &&
    (a.brand == b.brand || (a.brand.isBlank() && (product.identityFacts.brandKey.isNotBlank() && product.identityFacts.brandKey in listing.identityFacts.brandPhrases)))
  val barcodePlausible = barcode && barcodeTitlePlausible(listing, product)
  if (!barcodePlausible && (!brandVerified || !titleCorroboratesIdentity(listing, product))) return false
  if (manufacturerIdentityConflict(listing, product) || accessoryHostConflict(listing, product) ||
      (primaryModelConflict(listing, product) && !verifiedPackUnitIdentity(listing, product)) ||
      reverseSummaryVariantMismatch(listing, product)) return false
  if (barcodePlausible || verifiedPackUnitIdentity(listing, product)) return true
  val shared = a.words.intersect(b.words).size
  val similarity = 2.0 * shared / (a.words.size + b.words.size).coerceAtLeast(1)
  return (sameModel && shared >= 2) ||
    (shared >= 3 && similarity >= 0.52 && reverseSummaryOverlap(a, b) >= 0.70)
}

// This is permission to spend a detail request, NOT a quantity estimate.
// A count must still be confirmed by full listing data and final matching.
private fun reversePromisingIdentity(listing: EbayListing, target: ReverseTarget,
  quantityMode: Boolean, estimate: ReverseSummaryEconomics, a: ReverseIdentity, b: ReverseIdentity): Boolean {
  val product = target.product
  val bulkPlan = quantityMode && reverseIsBulkPlan(estimate)
  val knownPackIdentity = bulkPlan && verifiedPackUnitIdentity(listing, product)
  val sharedBarcode = a.identifiers.intersect(b.identifiers).isNotEmpty()
  val sharedModel = a.models.intersect(b.models).isNotEmpty()
  if (!bulkPlan && a.identifiers.isNotEmpty() && b.identifiers.isNotEmpty() && !sharedBarcode) return false
  if (a.models.isNotEmpty() && b.models.isNotEmpty() && !sharedModel && !knownPackIdentity) return false
  if (!reverseCredibleIdentity(listing, product, a, b)) return false
  if (knownPackIdentity || sharedBarcode || sharedModel) return true
  // Bare brand/category overlap is not a reason to spend an automatic detail
  // request. Match the same identity threshold used by the final quantity path.
  val titleA = listing.identityFacts.neutralCodes
  val titleB = product.identityFacts.neutralCodes
  if (titleA.isNotEmpty() && titleB.isNotEmpty() && titleA.intersect(titleB).isEmpty()) return false
  val shared = a.words.intersect(b.words).size
  val similarity = 2.0 * shared / (a.words.size + b.words.size).coerceAtLeast(1)
  return shared >= 3 && reverseSummaryOverlap(a, b) >= 0.70 && similarity >= 0.55
}

private fun reverseNeedsBulkDetail(listing: EbayListing, target: ReverseTarget,
  a: ReverseIdentity, b: ReverseIdentity): Boolean {
  if (!reverseUnconfirmedCount(listing) || listing.quantityEvidence.conflict ||
      knownMixedOrUncertainLot(listing) || mixedLot.containsMatchIn(listing.title) ||
      !reversePossibleBulkHint(listing) || !reverseHasPhysicalPack(target.product) ||
      !reverseCredibleIdentity(listing, target.product, a, b)) return false
  if (b.brand.isBlank() || (a.brand != b.brand &&
      !(a.brand.isBlank() && (target.product.identityFacts.brandKey.isNotBlank() && target.product.identityFacts.brandKey in listing.identityFacts.brandPhrases)))) return false
  // Bound speculative reviews to listings that could plausibly reach the
  // configured minimum within 48 retail packs. Never assume those packs exist.
  val ceiling = target.economics.ceilingPerPack
  val beforePurchase = target.economics.beforePurchasePerPack
  val knownCost = listing.price + (listing.shipping ?: 0.0) + (listing.importCost ?: 0.0)
  if (ceiling <= 0.0 || beforePurchase <= 0.0 || !knownCost.isFinite()) return false
  return maxOf(knownCost / ceiling,
    (knownCost + target.economics.requiredLotProfit) / beforePurchase) <= 48.0
}

private fun reverseIsBulkPlan(estimate: ReverseSummaryEconomics): Boolean =
  estimate.certainQuantity && estimate.sales > 0 && (estimate.sales > 1 || estimate.allocation < 1.0)

// Candidate-only recovery: known item price must fit the purchase ceiling,
// and a fresh shipping/quantity quote or a small shortfall must plausibly
// change the outcome. No negative estimate is turned into a profitable deal.
private fun reverseRecoverableDetail(listing: EbayListing, target: ReverseTarget,
  quantityMode: Boolean, quantityOnly: Boolean, a: ReverseIdentity, b: ReverseIdentity,
  estimate: ReverseSummaryEconomics = reverseSummaryEconomics(listing, target, quantityMode)): Boolean {
  val suffixReview = quantityMode && possiblePackSizeSku(listing, target.product)
  if (!suffixReview && !reverseCredibleIdentity(listing, target.product, a, b)) return false
  if (!suffixReview && !reversePromisingIdentity(listing, target, quantityMode, estimate, a, b)) return false
  if (suffixReview && !reverseIsBulkPlan(estimate)) return false
  if (estimate.sales <= 0 || listing.price > estimate.ceiling + 0.005) return false
  if (quantityOnly && !reverseIsBulkPlan(estimate)) return false
  if (listing.shipping == null || listing.importCost == null) return true
  val shortfall = maxOf(0.0, target.economics.requiredProfitPerPack - estimate.net,
    target.economics.requiredLotProfit - estimate.cash)
  val allowance = minOf(5.0, maxOf(0.50, estimate.ceiling * 0.10))
  return shortfall <= allowance
}

// A different, still-unpriced pack ASIN may fit a confirmed lot that cannot
// make money on any already-priced related ASIN. This is strictly a bounded
// exploration candidate: full details, identity, offer and fees are required.
private fun reverseUnpricedBulkAlternative(listing: EbayListing, candidates: List<AmazonProduct>,
  a: ReverseIdentity): AmazonProduct? {
  val units = listing.quantityEvidence.count ?: return null
  if (units < 2 || !listing.quantityEvidence.textConfirmed || listing.quantityEvidence.conflict ||
      (listing.identityFacts.kind != null) || knownMixedOrUncertainLot(listing)) return null
  return candidates.asSequence().filter { product ->
    if (CloudIntelligence.rejects(product.asin, listing)) return@filter false
    val pack = product.quantityEvidence.count
    if (pack == null || pack < 1 || pack >= units || !reverseHasPhysicalPack(product)) return@filter false
    val b = reverseIdentity(product)
    if (!reverseCredibleIdentity(listing, product, a, b) ||
        variantConflict(listing, product, allowQuantityDifference = true)) return@filter false
    // Strong evidence only: a model/barcode or an equivalent product name.
    val sameModel = a.models.intersect(b.models).isNotEmpty()
    val sameBarcode = a.identifiers.intersect(b.identifiers).isNotEmpty()
    sameModel || sameBarcode || verifiedPackUnitIdentity(listing, product) ||
      (a.words.size >= 4 && a.words == b.words)
  }.sortedWith(compareByDescending<AmazonProduct> {
    val b = reverseIdentity(it)
    a.models.intersect(b.models).isNotEmpty() || a.identifiers.intersect(b.identifiers).isNotEmpty()
  }.thenBy { units % (it.quantityEvidence.count ?: units) }
    .thenBy { it.asin }).firstOrNull()
}

// Bounded spare-capacity recovery: candidate must already meet the
// configured economics with confirmed quantity and known landed costs.
private fun reverseSecondaryIdentityRecovery(listing: EbayListing, target: ReverseTarget,
  a: ReverseIdentity, b: ReverseIdentity, estimate: ReverseSummaryEconomics): Boolean {
  val product = target.product
  if (!estimate.certainQuantity || !listing.quantityEvidence.textConfirmed || listing.shipping == null ||
      listing.importCost == null || estimate.sales <= 0 || estimate.net + 0.000001 < target.economics.requiredProfitPerPack ||
      estimate.cash + 0.000001 < target.economics.requiredLotProfit || explicitSaleCountConflict(listing) ||
      listing.choiceListing || knownMixedOrUncertainLot(listing)) return false
  val brandVerified = b.brand.isNotBlank() && (a.brand == b.brand ||
    (a.brand.isBlank() && b.brand in listing.identityFacts.brandPhrases))
  if (!brandVerified || !titleCorroboratesIdentity(listing, product) ||
      manufacturerIdentityConflict(listing, product) || accessoryHostConflict(listing, product) ||
      functionalComponentConflict(listing.componentEvidence, product.title) != null ||
      reverseSummaryVariantMismatch(listing, product) ||
      primaryModelConflict(listing, product) || variantConflict(listing, product, allowQuantityDifference = reverseIsBulkPlan(estimate))) return false
  if (a.identifiers.isNotEmpty() && b.identifiers.isNotEmpty() && a.identifiers.intersect(b.identifiers).isEmpty()) return false
  if (a.models.isNotEmpty() && b.models.isNotEmpty() && a.models.intersect(b.models).isEmpty()) return false
  if (reverseIsBulkPlan(estimate) && retailPlanConflict(listing.title, product.title,
      listing.quantityEvidence.count ?: return false, product.quantityEvidence.count ?: return false, listing.size, product.size)) return false
  val shared = a.words.intersect(b.words).size
  val similarity = 2.0 * shared / (a.words.size + b.words.size).coerceAtLeast(1)
  return shared >= 3 && reverseSummaryOverlap(a, b) >= 0.70 && similarity >= 0.45
}

private data class ReverseCheck(val listing: EbayListing, val target: ReverseTarget,
  val score: Double, val promising: Boolean, val quantityCandidate: Boolean,
  val needsBulkDetail: Boolean = false, val recoveryEligible: Boolean = false,
  val unpricedAlternative: AmazonProduct? = null, val exactIdentityRecovery: Boolean = false,
  val secondaryIdentityRecovery: Boolean = false) {
  val comparisonTarget: AmazonProduct get() = unpricedAlternative ?: target.product
  val selectionPriority: Int get() = when {
    promising && quantityCandidate -> 5
    promising -> 4
    needsBulkDetail -> 3
    recoveryEligible || exactIdentityRecovery -> 2
    secondaryIdentityRecovery || unpricedAlternative != null -> 1
    else -> 0
  }
}

private class ReverseDiagnostics {
  val manualFeedbackSkipped = mutableSetOf<String>()
  val summaryLargerLots = mutableSetOf<String>()
  val summaryUnknownCounts = mutableSetOf<String>()
  val summaryCountHints = mutableSetOf<String>()
  val recoveredDetailCounts = mutableSetOf<String>()
  val sellerDescriptionDetails = mutableSetOf<String>()
  val sellerCorroboratedLots = mutableSetOf<String>()
  val summaryCountConflicts = mutableSetOf<String>()
  val weakPromisingIdentity = mutableSetOf<String>()
  val incompatiblePackSkipped = mutableSetOf<String>()
  val accessoryHostSkipped = mutableSetOf<String>()
  val manufacturerSkipped = mutableSetOf<String>()
  val formConflictSkipped = mutableSetOf<String>()
  val formCompatibleSeen = mutableSetOf<String>()
  val quantityConflictSkipped = mutableSetOf<String>()
  val checkedTargetAsins = mutableSetOf<String>()
  val terminal = linkedMapOf<String, Int>()
  val regularReasons = linkedMapOf<String, Int>()
  val quantityReasons = linkedMapOf<String, Int>()
  val examples = mutableListOf<String>()
  val modelExamples = linkedMapOf<String, String>()
  val evidenceExamples = linkedMapOf<String, String>()
  fun detailExample(listing: EbayListing, target: AmazonProduct, reason: String) {
    if (reason.isBlank() || evidenceExamples.size >= 4) return
    val group = when {
      reason.contains("product form") -> "product form"
      reason.contains("measurement") -> "measurement"
      reason.contains("brand") -> "brand"
      reason.contains("model") -> "model"
      reason.contains("barcode") -> "barcode"
      reason.contains("quantity") || reason.contains("pack") -> "pack"
      else -> return
    }
    if (group in evidenceExamples) return
    evidenceExamples[group] = "$reason · eBay ${listingKey(listing)}: ${listing.title.take(115)} " +
      "[brand=${listing.brand.ifBlank { "?" }}, size=${listing.size.ifBlank { "?" }}, count=${listing.quantityEvidence.count ?: "?"}] " +
      "vs ${target.asin}: ${target.title.take(115)} [brand=${target.brand.ifBlank { "?" }}, size=${target.size.ifBlank { "?" }}, count=${target.quantityEvidence.count ?: "?"}]"
  }

  fun count(map: MutableMap<String, Int>, reason: String) {
    map[reason] = (map[reason] ?: 0) + 1
  }

  fun example(listing: EbayListing, target: AmazonProduct, reason: String) {
    if (examples.size >= 3) return
    examples.add("${listing.title.take(75)} [eBay ${listing.quantityEvidence.count ?: "?"}, " +
      "Amazon ${target.quantityEvidence.count ?: "?"}, ${target.asin}]: $reason")
  }

  fun modelExample(listing: EbayListing, target: AmazonProduct, reason: String) {
    if (modelExamples.size >= 3 || !reason.contains("model conflict")) return
    fun modelText(primary: String, references: List<String>, title: String): String {
      val values = (listOf(primary) + references).filter { modelValue(it).isNotBlank() }.distinct()
      return values.ifEmpty { modelCodes(stripQuantity(title)).toList() }.joinToString("/").take(60)
    }
    val a = modelText(listing.model, listing.models, listing.title)
    val b = modelText(target.model, target.models, target.title)
    val key = listingKey(listing)
    if (key !in modelExamples) modelExamples[key] =
      "${listing.title.take(60)} [eBay ${a.ifBlank { "?" }} / Amazon ${b.ifBlank { "?" }}, ${target.asin}; $reason]"
  }

  fun summary(): String {
    fun counts(map: Map<String, Int>): String = if (map.isEmpty()) "none" else
      map.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key}: ${it.value}" }
    return "Diagnostics (assigned Amazon target; counts are per listing within each stage): " +
      "summary count unconfirmed ${summaryUnknownCounts.size} (${summaryCountHints.size} with bulk clues), " +
      "${recoveredDetailCounts.size} previously unknown multi-unit counts recovered, ${sellerDescriptionDetails.size} full seller descriptions read, " +
      "${sellerCorroboratedLots.size} seller-described multi-unit lots corroborated; conflicting count ${summaryCountConflicts.size}, " +
      "${summaryLargerLots.size} explicitly larger-lot summaries; ${weakPromisingIdentity.size} economically plausible summaries demoted by identity screen; ${checkedTargetAsins.size} distinct target ASINs checked. " +
      "Detail outcomes: ${counts(terminal)}. " +
      "Regular identity rejections when no priced match: ${counts(regularReasons)}. " +
      "Quantity evaluation: ${counts(quantityReasons)}." +
      (if (examples.isNotEmpty()) " Bulk review examples: ${examples.joinToString(" | ")}." else "") +
      (if (modelExamples.isNotEmpty()) " Model conflict examples: ${modelExamples.values.joinToString(" | ")}." else "") +
      (if (evidenceExamples.isNotEmpty()) " Rejection evidence: ${evidenceExamples.values.joinToString(" | ")}." else "")
  }
}

private fun prioritizedReverseChecks(candidates: Collection<ReverseCheck>, limit: Int,
  automatic: Boolean, quantityMode: Boolean, recent: Set<String> = emptySet(), databaseRecovery: Boolean = false): List<ReverseCheck> {
  if (limit <= 0) return emptyList()
  val ranked = candidates.sortedWith(compareBy<ReverseCheck> { listingKey(it.listing) in recent }
    .thenByDescending { it.score })
  val selected = linkedMapOf<String, ReverseCheck>()
  val normalCounts = mutableMapOf<String, Int>()
  val quantityCounts = mutableMapOf<String, Int>()
  val explorationCounts = mutableMapOf<String, Int>()
  val promising = ranked.filter { it.promising }
  val exploration = ranked.filterNot { it.promising || it.unpricedAlternative != null }
  // Last two broad scans: 29 missing-count lookups, zero confirmed quantities.
  // Retain a bounded learning sample instead of exhausting every spare slot.
  val bulkReview = if (automatic && quantityMode) exploration.filter { it.needsBulkDetail }
    else emptyList()
  val bulkProbeCap = minOf(8, maxOf(1, limit / 10))
  fun spareBulkProbes(): Int = (bulkProbeCap - selected.values.count {
    !it.promising && it.needsBulkDetail
  }).coerceAtLeast(0)
  val recovery = if (automatic) exploration.filter { it.recoveryEligible && !it.needsBulkDetail }
    else emptyList()
  val unpricedBulk = if (automatic && quantityMode) ranked.filter { it.unpricedAlternative != null }
    else emptyList()

  // An initial per-ASIN soft cap in an automatic scan prevents six near-identical
  // regular listings crowding out other ASINs. Quantity plans get a separate
  // allowance. Manual searches retain the full user-selected cap.
  fun addDiverse(rows: List<ReverseCheck>, count: Int, exploratory: Boolean = false,
    relax: Boolean = false) {
    if (count <= 0) return
    val groups = rows.groupBy { it.comparisonTarget.asin }.values.toList()
    var added = 0
    for (depth in 0 until (groups.maxOfOrNull { it.size } ?: 0)) {
      for (group in groups) {
        if (selected.size >= limit || added >= count) return
        val row = group.getOrNull(depth) ?: continue
        val key = listingKey(row.listing)
        if (key in selected) continue
        val asin = row.comparisonTarget.asin
        val counts = if (exploratory) explorationCounts
          else if (row.quantityCandidate) quantityCounts else normalCounts
        val used = counts[asin] ?: 0
        val perAsinCap = if (!automatic || relax) limit else if (exploratory) 2 else 3
        if (used >= perAsinCap) continue
        counts[asin] = used + 1
        selected[key] = row
        added++
      }
    }
  }

  if (quantityMode) addDiverse(promising.filter { it.quantityCandidate },
    maxOf(1, limit / 2))
  // Reserve a small budget for uncertain summaries that may reveal a real
  // pack size, clearer title or a better shipping quote in full details.
  val explorationReserve = minOf(limit - selected.size, maxOf(1, limit / (if (automatic) 5 else 3)))
  addDiverse(promising, (limit - selected.size - explorationReserve).coerceAtLeast(0))
  // Credible unknown counts and near-ceiling candidates come first.
  // Generic weak exploration still has the original small reserve.
  val beforeExploration = selected.size
  addDiverse(bulkReview, minOf(explorationReserve, spareBulkProbes()), exploratory = true)
  addDiverse(recovery, explorationReserve - (selected.size - beforeExploration), exploratory = true)
  val unusedExplorationReserve = (explorationReserve - (selected.size - beforeExploration)).coerceAtLeast(0)
  if (!automatic) addDiverse(exploration, unusedExplorationReserve, exploratory = true)
  addDiverse(promising, limit - selected.size)
  // After diverse coverage, use remaining capacity on promising rows rather
  // than ending early solely due to a per-ASIN soft cap. Keep strong bulk
  // opportunities first, then other promising rows; no blind exploration fill.
  if (quantityMode) addDiverse(promising.filter { it.quantityCandidate }, limit - selected.size, relax = true)
  addDiverse(promising, limit - selected.size, relax = true)
  // Spare capacity: use credible unresolved rows, first with diversity and
  // then with soft caps relaxed. No arbitrary weak rows beyond the reserve.
  if (automatic) {
    addDiverse(bulkReview, minOf(limit - selected.size, spareBulkProbes()), exploratory = true)
    addDiverse(recovery, limit - selected.size, exploratory = true)
    addDiverse(bulkReview, minOf(limit - selected.size, spareBulkProbes()), exploratory = true, relax = true)
    addDiverse(recovery, limit - selected.size, exploratory = true, relax = true)
    // Missing summary text may be recovered when a barcode already agrees.
    val exactRecovery = ranked.filter { it.exactIdentityRecovery }
    val exactCap = minOf(limit - selected.size, maxOf(1, if (databaseRecovery) minOf(12, limit / 5) else minOf(60, limit / 10)))
    addDiverse(exactRecovery, exactCap, exploratory = true)
    // An unpriced alternative cannot claim profit before pricing; keep this
    // experimental class below 10% of the original request budget.
    val beforeAlternatives = selected.size
    val alternativeCap = minOf(limit - selected.size, maxOf(1, limit / 10))
    addDiverse(unpricedBulk, alternativeCap, exploratory = true)
    addDiverse(unpricedBulk, alternativeCap - (selected.size - beforeAlternatives),
      exploratory = true, relax = true)
    // Spend only genuinely spare slots, after stronger evidence and unpriced
    // alternatives; at most 12 additional conflict-free detail requests.
    if (!databaseRecovery) addDiverse(ranked.filter { it.secondaryIdentityRecovery },
      minOf(limit - selected.size, maxOf(1, minOf(12, limit / 8))), exploratory = true)
    // Weak exploratory rows are a last resort, and never receive more than
    // the unused portion of the original exploration reserve.
    addDiverse(exploration.filterNot { it.needsBulkDetail || it.recoveryEligible || it.exactIdentityRecovery || it.secondaryIdentityRecovery },
      minOf(limit - selected.size, unusedExplorationReserve, maxOf(1, minOf(5, limit / 20))), exploratory = true)
  }
  return selected.values.toList()
}

private val scarcityWording = Regex("""\b(?:discontinued|obsolete|new old stock|old stock|old packaging|old formula|out of production|retired|NOS)\b""", RegexOption.IGNORE_CASE)
private val scarcityTerms = listOf("new old stock", "discontinued", "old packaging", "retired", "old formula", "obsolete")
private fun scarcitySignal(deal: ScannerDeal): String {
  val signals = mutableListOf<String>()
  if (deal.pricing.noCurrentOffer) signals.add("No current New offer returned")
  else if (deal.pricing.offerCount in 1..2) signals.add("${deal.pricing.offerCount} returned offer(s)")
  if (scarcityWording.containsMatchIn(deal.ebay.title)) signals.add("Old-stock / scarcity wording")
  val recent = historyStats(deal.historicalPrices, HistoryPeriod.D90)
  val live = deal.pricing.lowestOffer?.totalPrice
  if (live != null && recent != null && recent.sufficientlySampled && recent.median > 0.0 &&
      live >= recent.median * 1.25) signals.add("Current ask ≥25% above observed median")
  return signals.joinToString(" · ")
}

private fun scarcityQueries(sources: List<DiscoveryQuery>): List<DiscoveryQuery> =
  sources.mapIndexed { index, source ->
    source.copy(keyword = (source.keyword + " " + scarcityTerms[index % scarcityTerms.size]).take(100))
  }

private data class EbayQuotaWindow(val resource: String, val limit: Int, var remaining: Int,
  val resetAt: Long, val windowSeconds: Long) {
  fun includes(kind: String): Boolean {
    val name = resource.trim().lowercase(Locale.US).replace("-", "_")
    val route = name.removePrefix("buy.browse.")
    return when {
      // Production Analytics returns the fully qualified shared Browse quota.
      // Search and single-item detail consume the SAME window.
      name == "buy.browse" || name == "browse" || name == "all" || name == "*" -> true
      // The separate bulk allowance does not authorize regular Search/GetItem.
      "bulk" in route || route == "getitems" || route == "get_items" -> false
      "summary" in route || "search" in route -> kind == "eBay search"
      route == "item" || route.contains("getitem") || route.contains("get_item") -> kind == "eBay detail"
      else -> false
    }
  }
  fun shared(): Boolean = includes("eBay search") && includes("eBay detail")
}
private class EbayQuotaMonitor(private val context: Context) {
  private val prefs = context.getSharedPreferences("FlipFinderEbayAllowance", Context.MODE_PRIVATE)
  private var supported = false
  private var windows = emptyList<EbayQuotaWindow>()
  private var observedAt = 0L
  private var lastRefresh = 0L
  private val lock = Mutex()
  private fun timeLabel(ms: Long): String = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))
  private fun relevant(kind: String): List<EbayQuotaWindow> =
    windows.filter { it.includes(kind) && it.resetAt > System.currentTimeMillis() }
  private fun writeStatus() {
    val observed = windows.filter { it.resetAt > System.currentTimeMillis() && it.windowSeconds >= 3600L }
    val kinds = listOf("eBay search", "eBay detail")
    val summary = kinds.mapNotNull { kind ->
      val w = observed.filter { it.includes(kind) }.minByOrNull { it.remaining } ?: return@mapNotNull null
      val label = if (w.shared()) "Browse (shared)" else kind.removePrefix("eBay ")
      "$label ${w.remaining}/${w.limit} left · reset ${timeLabel(w.resetAt)}"
    }
    ScanRuntime.quotaStatus = if (summary.isNotEmpty()) "eBay allowance (estimated after requests): " + summary.distinct().joinToString(" · ")
      else if (supported) "eBay allowance not reported · provider limits still enforced"
      else "eBay allowance unavailable · optional Worker quota update needed"
  }
  suspend fun initialize(capabilities: JSONObject) {
    supported = capabilities.optInt("ebayQuotaVersion", 0) >= 1
    refresh()
  }
  private suspend fun refresh() {
    if (!supported) { writeStatus(); return }
    val now = System.currentTimeMillis()
    if (now - lastRefresh < 30000L) return
    lastRefresh = now
    try {
      val root = workerGet("ebay-quota")
      val snapshot = root.optLong("observedAt", 0L)
      val array = root.optJSONArray("windows") ?: return
      if (snapshot <= observedAt) return
      val parsed = (0 until array.length()).mapNotNull { i ->
        val w = array.optJSONObject(i) ?: return@mapNotNull null
        val limit = w.optInt("limit", 0)
        val remaining = w.optInt("remaining", -1)
        val reset = w.optLong("resetAt", 0L)
        if (limit <= 0 || remaining !in 0..limit || reset <= now) return@mapNotNull null
        EbayQuotaWindow(w.optString("resource"), limit, remaining, reset, w.optLong("timeWindow", 0L))
      }
      for (window in parsed) {
        val previous = windows.firstOrNull { it.resource == window.resource && it.resetAt == window.resetAt && it.windowSeconds == window.windowSeconds }
        if (previous != null) window.remaining = minOf(window.remaining, previous.remaining)
      }
      windows = parsed
      observedAt = snapshot
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { /* optional analytics may be unavailable; never fabricate quota */ }
    finally { writeStatus() }
  }
  // Keep enough shared Browse requests for verification when a wide scan is near its allowance.
  fun searchBudget(requested: Int, detailReserve: Int): Int {
    val daily = relevant("eBay search").filter { it.windowSeconds >= 3600L }
    if (daily.isEmpty()) return requested
    val max = daily.minOf { if (it.shared()) (it.remaining - detailReserve.coerceAtMost(it.remaining / 2)).coerceAtLeast(0)
      else it.remaining }
    return minOf(requested, max)
  }
  suspend fun planSearchBudget(requested: Int, detailReserve: Int): Int {
    while (true) {
      val cap = searchBudget(requested, detailReserve)
      if (cap >= minOf(requested, 8)) return cap
      val daily = relevant("eBay search").filter { it.windowSeconds >= 3600L }
      val reset = daily.minOfOrNull { it.resetAt } ?: return requested
      // If the entire granted allowance is unusually small, don't wait forever.
      if (daily.any { it.limit < 16 }) return cap.coerceAtLeast(1)
      waitForAllowance("eBay search", reset + 3000L, true, "eBay allowance too low for a useful scan")
    }
  }
  private suspend fun waitForAllowance(kind: String, reset: Long, automatic: Boolean, reason: String) {
    ScanRuntime.archive(context, complete = false)
    ScanRuntime.quotaResumeAt = reset
    ScanRuntime.quotaCanResume = false
    ScanRuntime.networkPaused = true
    try {
      while (!ScanRuntime.stopRequested) {
        val left = (reset - System.currentTimeMillis()).coerceAtLeast(0L)
        ScanRuntime.quotaCanResume = left == 0L
        val remainingMinutes = (left + 59999L) / 60000L
        ScanRuntime.searchMessage = if (left > 0L)
          "$reason · ${if (automatic) "Automatic retry" else "Resume available"} ${timeLabel(reset)} (about ${remainingMinutes} min). Completed results saved to Search History."
          else if (automatic) "Checking eBay allowance again…" else "$reason · tap Resume to check again. Completed results saved to Search History."
        if ((left == 0L && automatic) || !ScanRuntime.networkPaused) break
        delay(1000L)
      }
      if (ScanRuntime.stopRequested) throw ScanStoppedException()
    } finally {
      ScanRuntime.quotaResumeAt = 0L; ScanRuntime.quotaCanResume = true
      ScanRuntime.networkPaused = false
    }
    refresh()
  }
  suspend fun beforeRequest(kind: String) = lock.withLock {
    if (ScanRuntime.stopRequested) throw ScanStoppedException()
    val blocked = prefs.getLong("blocked:$kind", 0L)
    if (blocked > System.currentTimeMillis()) {
      val auto = prefs.getBoolean("auto:$kind", false)
      waitForAllowance(kind, blocked, auto, "eBay request allowance paused")
    }
    // Refresh expired windows instead of guessing new balances.
    if (windows.any { it.includes(kind) && it.resetAt <= System.currentTimeMillis() } ||
      System.currentTimeMillis() - lastRefresh >= 180000L) refresh()
    while (true) {
      val exhausted = relevant(kind).filter { it.remaining <= 0 }
      if (exhausted.isEmpty()) break
      val reset = exhausted.maxOf { it.resetAt } + 3000L
      waitForAllowance(kind, reset, true, "eBay reports no remaining $kind allowance")
      if (ScanRuntime.stopRequested) throw ScanStoppedException()
    }
    relevant(kind).forEach { it.remaining = (it.remaining - 1).coerceAtLeast(0) }
    prefs.edit().remove("blocked:$kind").remove("auto:$kind").apply()
    writeStatus()
  }
  suspend fun onThrottle(kind: String, error: WorkerRequestException, allowAutomaticRetry: Boolean) = lock.withLock {
    // Refresh through Analytics; if no authoritative reset is returned,
    // honor explicit Retry-After, otherwise require manual resume after a cooldown.
    refresh()
    val now = System.currentTimeMillis()
    val reset = relevant(kind).filter { it.remaining == 0 }.maxOfOrNull { it.resetAt }
    val retry = error.retryAfterSeconds?.coerceIn(2L, 172800L)
    val until = maxOf(reset?.plus(3000L) ?: 0L, retry?.let { now + it * 1000L } ?: 0L,
      now + if (reset == null && retry == null) 300000L else 2000L)
    val automatic = reset != null || (retry != null && allowAutomaticRetry)
    val safeUntil = if (!automatic) maxOf(until, now + 300000L) else until
    prefs.edit().putLong("blocked:$kind", safeUntil).putBoolean("auto:$kind", automatic).apply()
    waitForAllowance(kind, safeUntil, automatic, if (automatic) "eBay request limit" else "eBay returned a request limit · reset unknown")
  }
}

private suspend fun <T> quotaEbayRequest(quota: EbayQuotaMonitor, kind: String,
  request: suspend () -> T): T {
  var autoRetryAvailable = true
  while (true) {
    quota.beforeRequest(kind)
    try { return request() }
    catch (e: WorkerRequestException) {
      if (!e.throttled) throw e
      quota.onThrottle(kind, e, autoRetryAvailable)
      autoRetryAvailable = false
    }
  }
}

private data class ScanConfig(
  val queries: List<DiscoveryQuery>, val limit: Int, val quantityMode: Boolean,
  val feeRate: Double, val extraCosts: Double,
  val automatic: Boolean, val recordHistory: Boolean, val retainHistoryDays: Int?,
  val fbaExtra: Double, val fbmExtra: Double,
  val autoReferralFees: Boolean = true, val adaptiveDiscovery: Boolean = true,
  val dealTarget: Int = 0, val targetCriteria: ResultCriteria? = null, val amazonFirst: Boolean = false,
  val deliveryZip: String = DEFAULT_DELIVERY_ZIP, val usOriginOnly: Boolean = false,
  val hybridDiscovery: Boolean = false,
  val scarcityDiscovery: Boolean = false,
  val cloudCandidates: Boolean = false,
  val cloudDiscovery: Boolean = false,
  val cloudOnly: Boolean = false,
  val cloudReplenishment: Boolean = false,
  val cloudProfile: String? = null,
  val marketSweep: Boolean = false,
  val valueFirst: Boolean = false
)

// One scan per process. UI can be recreated without restarting the scan.
// Only the foreground service owns and cancels the active scan coroutine.
private object ScanRuntime {
  var scanning by mutableStateOf(false)
  var stopRequested by mutableStateOf(false)
  var networkPaused by mutableStateOf(false)
  var searchMessage by mutableStateOf("")
  var compactReverseSummary by mutableStateOf("")
  var quotaStatus by mutableStateOf("")
  var quotaResumeAt by mutableStateOf(0L)
  var quotaCanResume by mutableStateOf(true)
  var scannerResults by mutableStateOf(listOf<ScannerDeal>())
  var scannedCount by mutableStateOf(0)
  var candidateCount by mutableStateOf(0)
  var activeDealTarget by mutableStateOf(0)
  var targetQualified by mutableStateOf(0)
  var activeScanLimit by mutableStateOf(0)
  var activeScanRound by mutableStateOf(0)
  var pricingStage by mutableStateOf(false)
  var generation by mutableStateOf(0)
  var pending: ScanConfig? = null
  var history by mutableStateOf(listOf<ScanHistoryEntry>())
    private set
  private var historyLoaded = false
  var knownAtScanStart by mutableStateOf(emptyMap<String, Long>())
    private set
  fun previouslySeen(key: String): Boolean =
    discoveryListingIdentity(key)?.let { it in knownAtScanStart } == true
  private var rejectionMemory: RejectedListingMemory? = null
  fun rejectionReason(listing: EbayListing): String? =
    rejectionMemory?.reason(listing) ?: hardComponentReason(listing.componentEvidence)
  private var cloudConclusiveChecks = linkedMapOf<String, String>()
  private var cloudDeferredChecks = linkedMapOf<String, String>()
  private var cloudEconomics = linkedMapOf<String, Long?>()
  private var cloudCheckedDeals = listOf<ScannerDeal>()
  private var cloudSearchedWithoutMatch = emptySet<String>()
  private var activeHistoryStarted = 0L
  private var archiveCriteria: ResultCriteria? = null
  private var lastCheckpointAt = 0L
  fun checkpoint(context: Context) {
    if (SystemClock.elapsedRealtime() - lastCheckpointAt >= 30000L && scannerResults.isNotEmpty()) {
      lastCheckpointAt = SystemClock.elapsedRealtime()
      archive(context, complete = false)
    }
  }

  fun ensureHistory(context: Context) {
    if (!historyLoaded) {
      history = loadScanHistory(context)
      scanHistoryPrefs(context).edit().remove("entries").apply()
      historyLoaded = true
    }
  }
  fun clearHistory(context: Context) {
    if (scanning) return
    ensureHistory(context)
    history = emptyList()
    persistScanHistory(context, history)
    scanHistoryPrefs(context).edit().remove("entries").apply()
  }
  fun clearResults() {
    if (scanning) return
    scannerResults = emptyList()
    searchMessage = ""
    compactReverseSummary = ""
    quotaStatus = ""
    scannedCount = 0
    candidateCount = 0
    activeDealTarget = 0
    targetQualified = 0
    activeScanLimit = 0
    activeScanRound = 0
  }
  fun archive(context: Context, complete: Boolean = true) {
    if (activeHistoryStarted == 0L) return
    ensureHistory(context)
    if (complete) {
      val started = activeHistoryStarted
      activeHistoryStarted = 0L
      // A normal stop, successful finish or service timeout can preserve
      // completed evidence without claiming unsearched products failed.
      runCatching {
        CloudIntelligence.record(context, (scannerResults + cloudCheckedDeals).distinctBy {
          Triple(it.amazon.asin, listingKey(it.ebay), it.quantityPlan)
        }, archiveCriteria ?: readResultCriteria(context), cloudEconomics, cloudSearchedWithoutMatch, started, cloudConclusiveChecks, cloudDeferredChecks)
      }.onFailure { CloudIntelligence.noteRecordingFailure() }
      cloudEconomics.clear()
      cloudConclusiveChecks.clear()
      cloudDeferredChecks.clear()
      rejectionMemory?.let { memory ->
        runCatching { memory.save() }
        val note = memory.summary()
        searchMessage += " Missing-component safeguards: $note."
        if (compactReverseSummary.isNotBlank()) compactReverseSummary += "\nMissing components: $note"
      }
      rejectionMemory = null
      cloudCheckedDeals = emptyList()
      cloudSearchedWithoutMatch = emptySet()
    }
    val at = System.currentTimeMillis()
    val entries = selectResults(scannerResults, archiveCriteria ?: readResultCriteria(context))
      .asReversed().mapNotNull { archiveEntry(it, at) }
    if (entries.isNotEmpty()) {
      history = (entries + history).distinctBy { it.key }.take(PRODUCT_HISTORY_LIMIT)
      runCatching { persistScanHistory(context, history) }.onFailure {
        searchMessage += " Product history could not be saved."
      }
      runCatching { persistKnownListingHistory(context, entries.map { it.key }) }
    }
    MarketUi.revision++
  }

  fun start(context: Context, config: ScanConfig): Boolean {
    if (scanning) return false
    scanning = true
    stopRequested = false
    networkPaused = false
    pricingStage = false
    scannerResults = emptyList()
    scannedCount = 0
    candidateCount = 0
    activeDealTarget = config.dealTarget
    targetQualified = 0
    activeScanLimit = config.limit
    activeScanRound = if (config.dealTarget > 0) 1 else 0
    generation++
    pending = config
    ensureHistory(context)
    rejectionMemory = RejectedListingMemory(context.applicationContext)
    cloudEconomics = linkedMapOf()
    cloudConclusiveChecks = linkedMapOf()
    cloudDeferredChecks = linkedMapOf()
    cloudCheckedDeals = emptyList()
    cloudSearchedWithoutMatch = emptySet()
    activeHistoryStarted = System.currentTimeMillis()
    knownAtScanStart = runCatching { loadKnownListingHistory(context, activeHistoryStarted) }
      .getOrDefault(emptyMap())
    archiveCriteria = config.targetCriteria
    lastCheckpointAt = 0L
    compactReverseSummary = ""
    quotaStatus = ""
    quotaResumeAt = 0L
    quotaCanResume = true
    searchMessage = "Starting scan..."
    return try {
      context.startForegroundService(Intent(context, ScanForegroundService::class.java)
        .setAction(ScanForegroundService.ACTION_START))
      true
    } catch (e: Exception) {
      pending = null
      searchMessage = "Could not start background scan: ${e.message ?: e.javaClass.simpleName}"
      archive(context)
      end()
      false
    }
  }

  fun requestStop() {
    if (scanning) {
      stopRequested = true
      searchMessage = "Stopping after the current request..."
    }
  }

  fun resume() {
    if (scanning && networkPaused && !stopRequested && quotaCanResume && System.currentTimeMillis() >= quotaResumeAt) {
      networkPaused = false
      searchMessage = "Resuming the interrupted request..."
    }
  }

  fun end() {
    pending = null
    scanning = false
    stopRequested = false
    networkPaused = false
    quotaResumeAt = 0L
    quotaCanResume = true
    pricingStage = false
  }

  // Profit-first Amazon discovery stays bounded by the user-selected detail cap,
  // a pricing sample budget, and a separate eBay search budget.
  private suspend fun runAmazonFirst(context: Context, config: ScanConfig) {
    AmazonFirstRun(context, config).execute()
  }

  // One state object per Amazon-first scan. Separate suspend methods avoid
  // the JVM's method-size limit without splitting the scan into new jobs.
  // The foreground service still owns exactly one coroutine and one queue.
  private class AmazonFirstRun(private val context: Context, private val config: ScanConfig) {
    private val stopRequested: Boolean get() = ScanRuntime.stopRequested
    private val generation: Int get() = ScanRuntime.generation
    private var searchMessage: String
      get() = ScanRuntime.searchMessage
      set(value) { if (!ScanRuntime.networkPaused) ScanRuntime.searchMessage = value }
    private var networkPaused: Boolean
      get() = ScanRuntime.networkPaused
      set(value) { ScanRuntime.networkPaused = value }
    private var pricingStage: Boolean
      get() = ScanRuntime.pricingStage
      set(value) { ScanRuntime.pricingStage = value }
    private var scannerResults: List<ScannerDeal>
      get() = ScanRuntime.scannerResults
      set(value) { ScanRuntime.scannerResults = value }
    private var candidateCount: Int
      get() = ScanRuntime.candidateCount
      set(value) { ScanRuntime.candidateCount = value }
    private var scannedCount: Int
      get() = ScanRuntime.scannedCount
      set(value) { ScanRuntime.scannedCount = value }

    private val quota = EbayQuotaMonitor(context)
    private val eligibility = SellerEligibilitySession()
    private val benchmarkAsin = "B002FYCICW" // Diagnostic only; no special search or ranking.
    private val limit = config.limit
    private val criteria = config.targetCriteria
    private val valueEnabled = config.valueFirst && !config.cloudOnly && config.automatic &&
      config.amazonFirst && config.adaptiveDiscovery
    private val hybridEnabled = !config.valueFirst && !config.cloudOnly && config.hybridDiscovery && config.automatic &&
      config.quantityMode && config.adaptiveDiscovery
    private val wide = if (hybridEnabled) wideHybridBudget(limit) else null
    private val marketEnabled = config.marketSweep && hybridEnabled && wide != null
    private val laneSignature = if (hybridEnabled) hybridLaneSignature(config) else ""
    private val laneEvidence = if (hybridEnabled && !marketEnabled) loadHybridLaneEvidence(context, laneSignature) else HybridLaneEvidence()
    private val supplyPercent = if (marketEnabled) 60 else laneEvidence.supplyPercent()
    private var plannedSupplyPages = 0
    private var supplyRequestAttempts = 0
    private var supplyLaneActive = false
    private var learnedLaneRun = false
    private val identityTierByListing = linkedMapOf<String, MatchConfidence>()
    private val detailedIdentityAsins = linkedSetOf<String>()
    private val unpricedReviewAsins = linkedSetOf<String>()
    private val directSupplyKeys = mutableSetOf<String>()
    private val supplyTermsUsed = linkedMapOf<String, Int>()
    private val retailFamilyMode = config.cloudOnly && config.cloudProfile == "multipack" && config.quantityMode
    private val retailFamilyDerived = linkedMapOf<String, String>() // sibling ASIN -> due seed ASIN
    private val retailFamilyScreened = linkedMapOf<String, Int>()
    private val retailFamilyFormRejected = mutableSetOf<String>()
    private val retailFamilyExamples = mutableListOf<String>()
    private var retailFamilyLookups = 0
    private var retailFamilyPriced = 0
    private var retailFamilyWholesaleSearches = 0
    private var retailFamilyClearanceSearches = 0
    private val scanDirection = if (valueEnabled) "Value-First" else if (config.cloudProfile != null) "Strategy · ${cloudDiscoveryLabels[config.cloudProfile]}" else if (config.cloudOnly && config.cloudReplenishment) "Replenishment" else if (config.cloudOnly) "Database-only" else if (marketEnabled) "Market Sweep" else if (wide != null) "Hybrid wide" else if (hybridEnabled) "Hybrid" else "Amazon-first"
    private val hybridDetailCap = if (marketEnabled) marketSupplyDetails(limit) else wide?.supplyDetails ?: minOf(16, maxOf(1, limit / 5))
    private val hybridLookupCap = if (marketEnabled) marketSupplyLookups(limit) else wide?.supplyLookups ?: minOf(8, maxOf(1, limit / 10))
    private var deeperSearches = 0
    private var deeperPromising = 0
    private var identityLaneSearches = 0
    private var identityLanePromising = 0
    private var identityLaneBarcodeSearches = 0
    private var identityLaneModelSearches = 0
    private var identityLaneRecoveryHits = 0
    private var identityLaneReallocated = 0
    private var directValueSearches = 0
    private var directValueHits = 0
    private var guidedDueSelected = 0
    private var directSupplyPages = 0
    private fun valueSummary(): String =
      "Value-First: $valueSeeds distinct due seeds · $initialRequested priced requests · $pricedAsins live offers · $valueEligibleQuotes economically plausible quotes · $cloudLookupCount exact catalog lookups · $usablePricedTargets searchable targets. " +
      "Identity skips: $valueNoIdentifier without exact ID · $valueNoPack without confirmed bulk pack. " +
      "Price-capped pages: $valueBarcodePages barcode · $valueModelPages model · $valueBulkPages lot · $valuePromising promising summary hits. " +
      "Profile pools: ${valueProfileSummary.ifBlank { "none" }} ($valueProfileFailures unavailable). Refill: $valueRefill."
    private var valueSeeds = 0
    private var valueProfileSummary = ""
    private var valueRefill = "not attempted"
    private var valueProfileFailures = 0
    private var valueEligibleQuotes = 0
    private var valueNoIdentifier = 0
    private var valueNoPack = 0
    private var valueBarcodePages = 0
    private var valueModelPages = 0
    private var valueBulkPages = 0
    private var valuePromising = 0
    private var marketOpenPages = 0
    private var marketIntentPages = 0
    private var marketCategoryBlocks = 0
    private var marketKeywordSubstitutions = 0
    private var marketFallbackSuccess = 0
    private var marketReserveUsed = 0
    private var marketReserveSize = 0
    private var marketPrimarySize = 0
    private var marketBarcodeLookups = 0
    private var marketModelLookups = 0
    private var marketRecoveryLookups = 0
    private var marketDetailedProbes = 0
    private var marketValuePromotions = 0
    private val marketReadyTargets = java.util.concurrent.ConcurrentHashMap<String, ReverseTarget>()
    private val marketBlockedIds = linkedSetOf<String>()
    private val marketProbeKeys = mutableSetOf<String>()
    private var learnedPriceSlots = 0
    private var prefetchedSearches = 0
    private var prefetchedReused = 0
    private var prefetchMs = 0L
    // Only first pages from priced batches, bounded independently of scan size.
    private val prefetchedPages = linkedMapOf<String, EbaySearchPage>()
    private val wideFocusRotation = (discoveryPrefs(context).getInt("reverseWideBulkRotation", 0) and Int.MAX_VALUE) % 3
    private var initialRequested = 0
    private var supplySearches = 0
    private val supplySummaryKeys = mutableSetOf<String>()
    private val supplyEligibleKeys = mutableSetOf<String>()
    private val supplyCheckedKeys = mutableSetOf<String>()
    private var supplySelected = 0
    private var supplyCatalogLookups = 0
    private var initialCacheHits = 0
    private var supplyCacheHits = 0
    private var supplyCatalogReuse = 0
    private var supplyInformedAsins = 0
    private var supplyRelatedSelected = 0
    private var supplyIndependentSelected = 0
    private var supplyIdentityHits = 0
    private var optionalFeeMs = 0L
    private val supplyExamples = mutableListOf<String>()
    private val supplyIdentityObservations = mutableListOf<Pair<DiscoveryQuery, Boolean>>()
    private val supplyCatalogCache = mutableMapOf<String, List<AmazonProduct>>()
    private val runGeneration = generation
    private val scanStartedAt = SystemClock.elapsedRealtime()
    private var catalogStageMs = 0L
    private var supplyStageMs = 0L
    private var reverseSearchMs = 0L
    private var reverseVerifyMs = 0L
    private var followUpMs = 0L
    private var ebayAttempts = 0
    private var connectionRetries = 0
    private var connectionPauses = 0
    private var catalogErrors = 0
    private var pricingErrors = 0
    private var feeBatchErrors = 0
    private var ebaySearchErrors = 0
    private var ebayDetailErrors = 0
    private var staleListings = 0
    private var amazonCatalogSearches = 0
    private var priceBatches = 0
    private var pricedAsins = 0
    private var withoutOffer = 0
    private var noBuyingRoom = 0
    private var ebayQueries = 0
    private var exactSearches = 0
    private var lotSearches = 0
    private var skippedSummary = 0
    private var reusedSearches = 0
    private var queuedSummaryCount = 0
    private var promisingQuantitySummaries = 0
    private var checkedQuantityCandidates = 0
    private var uncertainBulkQueued = 0
    private var uncertainBulkChecked = 0
    private var exploratoryUnknownChecked = 0
    private var confirmedPackSampled = 0
    private var freshSampledAsins = 0
    private var diversePackFamilies = 0
    private var packSampleMix = ""
    private var promisingQueued = 0
    private var promisingSelected = 0
    private var exploratorySelected = 0
    private var confirmedPackTargets = 0
    private var searchedTargetCount = 0
    private var bulkFocusedSearches = 0
    private var packFirstSearches = 0
    private var recoverySelected = 0
    private var exactRecoverySelected = 0
    private var secondaryRecoverySelected = 0
    private var alternateSelected = 0
    private var largerLotFunnel = ""
    private var pilotBenchmark = ""
    private val researchedTargets = mutableSetOf<String>()
    private val cloudChosen = linkedSetOf<String>()
    private val cloudProductSources = linkedMapOf<String, DueCloudProduct>()
    private val cloudAttempts = linkedSetOf<String>()
    private val cloudAttemptReasons = linkedMapOf<String, String>()
    private var databaseOnlyDue: List<DueCloudProduct> = emptyList()
    private fun sourceFor(asin: String, listing: EbayListing): String {
      val due = cloudProductSources[asin]
      if (listingKey(listing) in supplyCheckedKeys) return if (due?.originalSource == "keepa") "Hybrid supply · Keepa-origin target" else "Hybrid supply"
      if (asin in cloudChosen && due != null) {
        val origin = when (due.originalSource) {
          "keepa" -> "Keepa database"
          "scanner" -> "Scanner database"
          else -> "Personal database"
        }
        return (if (valueEnabled) "Value-First · " else "") + "$origin · ${if (due.previouslyChecked) "refresh" else "first check"}" +
          (config.cloudProfile?.let { " · ${cloudDiscoveryLabels[it]}" } ?: "")
      }
      val seed = retailFamilyDerived[asin]
      if (seed != null) return "Multi-pack family · related ASIN from $seed"
      return "Category discovery"
    }
    private var cloudLookupCount = 0
    private var cloudPricedCount = 0
    private var rateRetries = 0
    private var ratePauses = 0
    private var unknownShipping = 0
    private var unknownImports = 0
    private var originSkipped = 0
    private var unavailableFees = 0
    private var pickupOnly = 0
    private var recoveredShipping = 0
    private var identityRejected = 0
    private var checked = 0
    private var sampled = 0
    private var eligibleCatalog = 0
    private var usablePricedTargets = 0
    private val deferredUnpriced = mutableListOf<ReverseUnpricedCheck>()
    private val followUpCap = if (marketEnabled) minOf(120,maxOf(40,limit / 2)) else wide?.followUpPrices ?: minOf(20, maxOf(5, limit / 5))
    private var followUpAsins = 0
    private var followUpUsable = 0
    private var followUpRecovered = 0
    private var followUpQualified = 0
    private var followUpWithoutOffer = 0
    private var followUpWithoutRoom = 0
    private val decodedCatalogAsins = mutableSetOf<String>()
    private val rejectedCatalog = linkedMapOf<String, MutableSet<String>>()
    private val catalogRejectionExamples = linkedMapOf<String, String>()
    private var adaptiveFollowUpsSkipped = 0
    private fun catalogExample(product: AmazonProduct, reason: String) {
      if (catalogRejectionExamples.size >= 4 || product.asin in catalogRejectionExamples) return
      if (reason != "conflicting Amazon physical count" && config.automatic) return
      catalogRejectionExamples[product.asin] = "${product.asin}: $reason; ${product.title.take(110)}; " +
        "size=${product.size.take(80).ifBlank { "?" }}; ${product.countAttributes.take(100)}; " +
        "title/size counts=${explicitCounts(normalizedAmazonCountText(product.title))}/" +
        "${explicitCounts(normalizedAmazonCountText(product.size), includeLeading = false)}"
    }
    private val searchBlockedTargets = linkedMapOf<String, String>()
    private var lastError = ""
    private var haltReason = ""
    private var pricingNotice = ""
    private var historyWarning = ""
    private val diagnostics = ReverseDiagnostics()
    private val summaryKeys = mutableSetOf<String>()
    private val checkedKeys = mutableSetOf<String>()
    private val verifiedListingKeys = mutableSetOf<String>()
    private val skippedKeys = mutableSetOf<String>()
    private val economicSkippedKeys = mutableSetOf<String>()
    private val processedAsins = mutableSetOf<String>()
    private val freshDiscovery = config.automatic && !config.cloudOnly && !valueEnabled
    private val recentAsins = if (freshDiscovery && config.adaptiveDiscovery)
      reverseRecentAsins(context, System.currentTimeMillis(), windowMs = DISCOVERY_COOLDOWN_MS)
      else mutableMapOf<String, Long>()
    private val recentReverseListings = if (freshDiscovery)
      readDiscoveryCooldown(context, System.currentTimeMillis()) else emptyMap<String, Long>()
    private val pageRotation = FreshPageRotation(context, freshDiscovery)
    private val coolingSkipped = mutableSetOf<String>()
    private val retailRejected = mutableSetOf<String>()
    private val rotatedPages = mutableSetOf<String>()
    private val newlyVisitedFamilies = mutableSetOf<String>()
    private fun skipReturning(listing: EbayListing): Boolean {
      if (!freshDiscovery || !coolingDiscoveryListing(listing, recentReverseListings)) return false
      coolingSkipped.add(listingKey(listing))
      return true
    }
    private fun rejectRetailSupply(listing: EbayListing): Boolean {
      if (listing.retailDisqualification == null) return false
      retailRejected.add(listingKey(listing))
      return true
    }
    private val matchedKeys = mutableSetOf<String>()
    private val matchedRows = mutableListOf<ScannerDeal>()
    private val learned = mutableListOf<ScanCandidate>()
    private val historyCache = mutableMapOf<String, List<PriceObservation>>()
    private val scarcityNoOffers = linkedMapOf<String, Pair<ReverseCatalogCandidate, AmazonPriceResult>>()
    private var scarcityPages = 0
    private val scarcityKeys = mutableSetOf<String>()
    private val searchedFamilies = mutableListOf<String>()
    private val visitedCatalogQueries = mutableListOf<DiscoveryQuery>()
    private val priceStore = PriceObservationStore(context)
    private data class ApiTiming(var calls: Int = 0, var ms: Long = 0L)
    private val apiTimings = linkedMapOf<String, ApiTiming>()
    private val localTimings = linkedMapOf<String, Long>()
    private var indexedFullRows = 0L
    private var indexedCandidateRows = 0L
    private var indexedListings = 0
    private suspend fun <T> localWork(kind: String, block: () -> T): T {
      val start = SystemClock.elapsedRealtime()
      try { return withContext(Dispatchers.Default) { block() } }
      finally { localTimings[kind] = (localTimings[kind] ?: 0L) + SystemClock.elapsedRealtime() - start }
    }
    private fun recordIndexSearch(index: CatalogMatchIndex, candidates: Int) {
      indexedListings++
      indexedFullRows += index.size.toLong()
      indexedCandidateRows += candidates.toLong()
    }
    private fun recordApiTime(kind: String, elapsed: Long) {
      val timing = apiTimings.getOrPut(kind) { ApiTiming() }
      timing.calls++
      timing.ms += elapsed
    }
    private suspend fun <T> measured(kind: String, block: suspend () -> T): T {
      val start = SystemClock.elapsedRealtime()
      try { return block() }
      finally { recordApiTime(kind, SystemClock.elapsedRealtime() - start) }
    }
    private val pauseLock = Mutex()
    private suspend fun awaitRunning() {
      while (networkPaused && !stopRequested) delay(250L)
      if (stopRequested) throw ScanStoppedException()
    }
    private suspend fun awaitSharedResume(reason: String) {
      val alreadyPaused = networkPaused
      pauseLock.withLock {
        if (stopRequested) throw ScanStoppedException()
        // A concurrently paused lane shares the existing Resume action.
        if (alreadyPaused && !networkPaused) return@withLock
        ScanRuntime.searchMessage = reason
        networkPaused = true
        try { awaitRunning() }
        finally { if (generation == runGeneration) networkPaused = false }
      }
    }
    private val recovery = ScanConnectionRecovery(
      stop = { stopRequested }, onStatus = { searchMessage = it },
      onRetry = { connectionRetries++ }, awaitResume = { reason ->
        connectionPauses++
        awaitSharedResume(reason)
      }
    )
    private suspend fun catalogLookup(path: String, label: String, supply: Boolean): List<AmazonProduct> {
      awaitRunning()
      val cacheEnabled = hybridEnabled && criteria?.useRankFilter != true
      if (cacheEnabled) ReverseCatalogCache.get(path)?.let {
        if (supply) supplyCacheHits++ else initialCacheHits++
        return it
      }
      val products = recovery.request(label) {
        awaitRunning()
        measured("Amazon catalog") {
          searchAmazonPath(path, { stopRequested }, beforeRequest = { awaitRunning() }) { searchMessage = "$label — $it" }
        }
      }
      if (cacheEnabled) ReverseCatalogCache.put(path, products)
      return products
    }
    private suspend fun quotePrices(asins: List<String>, label: String): BatchPriceResult =
      recovery.request(label) {
        awaitRunning()
        measured("Amazon price") {
          fetchAmazonPriceBatch(asins, { stopRequested }, beforeRequest = { awaitRunning() }) { searchMessage = "$label — $it" }
        }
      }
    private suspend fun quoteFees(prices: Map<String, AmazonPriceResult>, label: String,
      primaryOnly: Boolean): Map<String, AmazonPriceResult> {
      awaitRunning()
      return attachFbaFees(prices, { stopRequested }, recovery, label,
        { searchMessage = it }, { feeBatchErrors++; lastError = it }, primaryOnly = primaryOnly,
        beforeRequest = { awaitRunning() }, onFeeRequest = { recordApiTime("Amazon fee", it) })
    }

    // Respect provider throttling rather than discarding all queued work.
    // A short explicit Retry-After permits one automatic retry. Otherwise pause
    // and let the user resume after the allowance resets. The foreground
    // service owns the in-memory queue; process death still ends the scan.
    private var nextEbayAt = 0L
    private suspend fun <T> ebayRequest(label: String, kind: String, request: suspend () -> T): T {
      var autoRetryAvailable = true
      while (true) {
        if (stopRequested) throw ScanStoppedException()
        while (SystemClock.elapsedRealtime() < nextEbayAt) {
          if (stopRequested) throw ScanStoppedException()
          delay(150L)
        }
        try {
          return recovery.request(label) {
            awaitRunning()
            quota.beforeRequest(kind)
            nextEbayAt = SystemClock.elapsedRealtime() + 450L
            ebayAttempts++
            if (supplyLaneActive) supplyRequestAttempts++
            measured(kind) { request() }
          }
        } catch (e: WorkerRequestException) {
          if (!e.throttled) throw e
          ratePauses++
          quota.onThrottle(kind, e, autoRetryAvailable)
          autoRetryAvailable = false
        }
      }
    }

    private data class PreparedReverseScan(
      val searchBudget: Int, val sampledAsins: Set<String>,
      val targets: List<ReverseTarget>, val products: List<AmazonProduct>
    )

    private data class ReversePageProbe(val target: ReverseTarget, val label: String,
      val term: String, val code: String?, val max: Double?, val bulk: Boolean,
      val pageSize: Int, val hits: Int, val nextOffset: Int)

    private class SummaryTargetIndex(private val targets: List<ReverseTarget>,
      identities: Map<String, ReverseIdentity>) {
      private val byAsin = targets.mapIndexed { i, target -> target.product.asin to i }.toMap()
      private val byWord = targets.flatMapIndexed { i, target ->
        identities.getValue(target.product.asin).words.map { it to i }
      }.groupBy({ it.first }, { it.second })
      private val byId = targets.flatMapIndexed { i, target ->
        identities.getValue(target.product.asin).identifiers.map { it to i }
      }.groupBy({ it.first }, { it.second })
      fun candidates(identity: ReverseIdentity, assigned: String): List<ReverseTarget> {
        val selected = mutableSetOf<Int>()
        for (word in identity.words) selected.addAll(byWord[word].orEmpty())
        for (id in identity.identifiers) selected.addAll(byId[id].orEmpty())
        byAsin[assigned]?.let { selected.add(it) }
        return selected.sorted().map { targets[it] }
      }
    }

    private data class ReverseSearchPool(
      val searchBudget: Int, val targets: List<ReverseTarget>,
      val unsampledPacksByBrand: Map<String, List<AmazonProduct>>,
      val userMin: Double?, val userMax: Double?,
      val searchCache: MutableMap<String, EbaySearchPage>,
      val identities: Map<String, ReverseIdentity>,
      val queued: MutableMap<String, ReverseCheck>,
      val quantityOnly: Boolean,
      val quantityHitsByAsin: MutableMap<String, Int>,
      val quantityHitKeys: MutableSet<String> = mutableSetOf(),
      val directHitsByAsin: MutableMap<String, Int> = mutableMapOf(),
      val directHitKeys: MutableSet<String> = mutableSetOf(),
      val targetIndex: SummaryTargetIndex = SummaryTargetIndex(targets, identities),
      val deeperPages: MutableMap<String, ReversePageProbe> = linkedMapOf()
    )

    suspend fun execute() {
      var completedFlow = false
      try {
        if (config.cloudProfile != null && (!config.cloudOnly || config.cloudReplenishment))
          throw IllegalStateException("Strategy-only scan requires database-only mode.")
        if (config.marketSweep && !marketEnabled) throw IllegalStateException("Market Sweep requires automatic Hybrid with 100+ listings.")
        if (config.valueFirst && (!valueEnabled || !CloudIntelligence.connected || criteria?.showCurrentOpportunity != true))
          throw IllegalStateException("Value-First requires a connected database, Automatic, Profit-focused discovery and current offers.")
        checkCapabilities()
        if (config.cloudOnly && !stopRequested) {
          databaseOnlyDue = CloudIntelligence.candidates(context, minOf(30, maxOf(1, limit / 2)), false, config.cloudReplenishment, config.cloudProfile)
            ?: throw IllegalStateException("Could not load due database products. No broad search started.")
          if (databaseOnlyDue.isEmpty()) {
            finishSummary()
            searchMessage += if (config.cloudProfile != null)
              " No ${cloudDiscoveryLabels[config.cloudProfile]} products are due. No eBay searches were made. Discover candidates manually or try again later."
            else if (config.cloudReplenishment)
              " No replenishment products are due. No eBay searches were made. Try again later."
            else " No database products are due. No eBay searches were made. Discover candidates manually or try again later."
            return
          }
        }
        val requestedBudget = reverseSearchBudget()
        val budget = quota.planSearchBudget(requestedBudget, limit)
        plannedSupplyPages = supplySearchBudget(budget)
        val prepared = if (valueEnabled) {
          val started = SystemClock.elapsedRealtime()
          prepareValueFirst(budget).also { catalogStageMs = SystemClock.elapsedRealtime() - started }
        } else if (hybridEnabled) prepareHybrid(budget) else {
          val started = SystemClock.elapsedRealtime()
          priceCatalog(collectCatalog(budget), budget, emptyList()).also {
            catalogStageMs = SystemClock.elapsedRealtime() - started
          }
        }
        var started = SystemClock.elapsedRealtime()
        if (!valueEnabled && config.scarcityDiscovery && criteria?.showNoOffer == true) researchNoOffers(prepared)
        val rows = discoverCandidates(prepared)
        reverseSearchMs = SystemClock.elapsedRealtime() - started
        started = SystemClock.elapsedRealtime()
        verifyListings(prepared, rows)
        reverseVerifyMs = SystemClock.elapsedRealtime() - started
        started = SystemClock.elapsedRealtime()
        followUpPricing()
        followUpMs = SystemClock.elapsedRealtime() - started
        if (hybridEnabled || valueEnabled) {
          started = SystemClock.elapsedRealtime()
          enrichResultFees()
          optionalFeeMs = SystemClock.elapsedRealtime() - started
        }
        completedFlow = true
      } catch (e: ScanStoppedException) { /* summarize completed work below */ }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { haltReason = e.message.orEmpty().ifBlank { e.javaClass.simpleName }.take(200) }
      finally {
        if (wide != null && visitedCatalogQueries.isNotEmpty())
          runCatching { advanceReverseDiscovery(context, visitedCatalogQueries, config.adaptiveDiscovery,
            config.quantityMode, wide = true) }
        if (config.automatic && config.adaptiveDiscovery && !valueEnabled) {
          if (learned.isNotEmpty() && !eligibility.hasUnresolved && !eligibility.unavailable) runCatching { updateProfitYield(context, learned, scannerResults) }
          if (hybridEnabled && !marketEnabled && supplyIdentityObservations.isNotEmpty())
            runCatching { saveSupplyIdentityYield() }
          if (processedAsins.isNotEmpty()) runCatching { saveReverseRecentAsins(context, recentAsins, processedAsins) }
          if (freshDiscovery && verifiedListingKeys.isNotEmpty()) runCatching {
            saveReverseRecentAsins(context, recentReverseListings, verifiedListingKeys, "reverseRecentListings")
          }
        }
        if (!valueEnabled) runCatching { recordDiscoveryCooldown(context, verifiedListingKeys) }
        runCatching { pageRotation.save() }
        runCatching { persistKnownListingHistory(context, verifiedListingKeys) }
        runCatching { priceStore.close() }
        if (generation == runGeneration && config.cloudProfile != null) {
          val saved = runCatching { recordProfilePerformance(completedFlow) }.getOrDefault(false)
          if (!saved) historyWarning = listOf(historyWarning, "Discovery performance could not be saved").filter { it.isNotBlank() }.joinToString(" · ")
        }
        if (generation == runGeneration) { networkPaused = false; pricingStage = false }
      }
      if (CloudIntelligence.connected && generation == runGeneration) {
        cloudCheckedDeals = matchedRows.toList()
        // A fully checked identity without a usable price is still useful as
        // a review ASIN, never a verified or profitable match. Do not overwrite
        // known no-profit/rejected outcomes, nor supersede priced evidence.
        val pricedEvidence = (matchedRows + scannerResults).map { it.amazon.asin }.toSet()
        for (asin in detailedIdentityAsins - pricedEvidence) {
          if (asin !in cloudConclusiveChecks) {
            cloudConclusiveChecks[asin] = "review"
            unpricedReviewAsins.add(asin)
          }
        }
        // Only a due database target with successful search coverage can be
        // cooled down. A stopped or errored scan never marks missed supply.
        if (!stopRequested && haltReason.isBlank() && pricingNotice.isBlank() &&
            catalogErrors == 0 && pricingErrors == 0 && ebaySearchErrors == 0 && ebayDetailErrors == 0) {
          val hadEvidence = (matchedRows + scannerResults).map { it.amazon.asin }.toSet()
          // A price-capped search cannot establish that there is no supply
          // at all. Temporarily defer these rows instead of poisoning the
          // general database's no-supply learning.
          cloudSearchedWithoutMatch = if (valueEnabled) emptySet() else cloudChosen.intersect(researchedTargets) - hadEvidence
          // Only successfully attempted, unresolved due targets are deferred.
          // Interrupted, throttled or errored scans cannot defer untested work.
          if (CloudIntelligence.databaseVersion >= 3) {
            for (asin in cloudAttempts) {
              if (asin in cloudConclusiveChecks || asin in cloudSearchedWithoutMatch || asin in hadEvidence ||
                  eligibility.cached(asin).blocked) continue
              val reason = cloudAttemptReasons[asin] ?: if (searchBlockedTargets[asin]?.contains("pack unknown") == true)
                "pack_unknown" else "unsearched"
              cloudDeferredChecks[asin] = reason
            }
          }
        }
      }
      if (hybridEnabled && !marketEnabled && completedFlow && !stopRequested && haltReason.isBlank() &&
          !eligibility.hasUnresolved && !eligibility.unavailable && pricingNotice.isBlank() && ratePauses == 0 &&
          catalogErrors + pricingErrors + feeBatchErrors + ebaySearchErrors + ebayDetailErrors == 0 &&
          supplyRequestAttempts > 0 && ebayAttempts > supplyRequestAttempts) {
        val keys = currentProfitCandidates().filter {
          it.eligibleConfidence && it.hasEstimate && it.basis == EstimateBasis.CURRENT
        }.map { listingKey(it.ebay) }.filterNot { ScanRuntime.previouslySeen(it) }.toSet()
        val supplyHits = keys.count { it in supplyCheckedKeys }
        runCatching {
          saveHybridLaneEvidence(context, laneSignature, laneEvidence.next(supplyRequestAttempts,
            ebayAttempts - supplyRequestAttempts, supplyHits, keys.size - supplyHits))
          learnedLaneRun = true
        }
      }
      finishSummary()
      if (cloudLookupCount > 0 || config.cloudOnly)
        searchMessage += " Personal database: $cloudLookupCount due ASIN lookups, $cloudPricedCount in price sample, ${cloudChosen.intersect(researchedTargets).size} searched. " +
          "Keepa-origin due products: ${cloudChosen.count { cloudProductSources[it]?.originalSource == "keepa" }}. " +
          "Incomplete due attempts deferred: ${cloudDeferredChecks.size}."
    }

    private fun reverseSearchBudget(): Int = if (valueEnabled) minOf(160, maxOf(20, limit)) else if (config.cloudOnly) minOf(60, maxOf(8, limit * 2)) else wide?.ebaySearches ?: minOf(160, maxOf(8,
      if (config.quantityMode && config.automatic) (limit * 3 + 4) / 5 else (limit + 1) / 2))

    private suspend fun checkCapabilities() {
      searchMessage = "$scanDirection · checking Worker capabilities..."
      val capabilities = try { recovery.request("Checking reverse-search Worker") { workerGet("capabilities") } }
      catch (e: ScanStoppedException) { throw e }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) { throw IllegalStateException("Deploy the reverse-search Worker before using Amazon-first.", e) }
      if (valueEnabled && (capabilities.optInt("personalDatabaseVersion", 0) < 5 ||
          !capabilities.optBoolean("databaseReady", false)))
        throw IllegalStateException("Value-First requires the existing guided-discovery database. No eBay search started.")
      if (config.cloudProfile != null && capabilities.optInt("personalDatabaseVersion", 0) < 5)
        throw IllegalStateException("Deploy the strategy-scan Worker before scanning. No broad search started.")
      if (marketEnabled && capabilities.optInt("marketSweepVersion",0) < 1)
        throw IllegalStateException("Deploy the Market Sweep Worker before using this engine.")
      if (capabilities.optInt("reverseSearchVersion", 0) < 1)
        throw IllegalStateException("Deploy the reverse-search Worker before using Amazon-first.")
      if (capabilities.optInt("shippingContextVersion", 0) < 1)
        throw IllegalStateException("Deploy the shipping-context Worker before scanning.")
      if (capabilities.optInt("feeEstimationVersion", 0) < 1) throw IllegalStateException("Deploy the FBA fees Worker before scanning.")
      quota.initialize(capabilities)
      if (config.automatic && wide == null && !config.cloudOnly && !valueEnabled)
        advanceReverseDiscovery(context, config.queries, config.adaptiveDiscovery, config.quantityMode)
    }

    private data class CatalogDiscovery(val groups: List<List<ReverseCatalogCandidate>>) {
      val products: List<AmazonProduct> = groups.flatten().map { it.product }.distinctBy { it.asin }
    }

    private suspend fun collectCatalog(databaseSearchBudget: Int = 60): CatalogDiscovery {
      val groups = mutableListOf<List<ReverseCatalogCandidate>>()
      // Distinct product families are sampled first; do not assume a product's
      // search rank or high list price is evidence of demand or profit.
      val allCatalogAsins = mutableSetOf<String>()
      // Trade at most one quarter of existing catalog lookup slots for
      // exact due ASINs. Keep ordinary family discovery and all user filters.
      if ((config.cloudOnly || (config.cloudCandidates && config.queries.size > 1)) &&
          CloudIntelligence.connected && !stopRequested && haltReason.isBlank()) {
        val slots = if (config.cloudOnly) minOf(30, maxOf(1, limit / 2), databaseSearchBudget)
          else if (hybridEnabled) minOf(32, maxOf(1, (config.queries.size * 15 + 50) / 100), config.queries.size - 1)
          else minOf(32, maxOf(1, config.queries.size / 4), config.queries.size - 1)
        searchMessage = "Personal database · loading due products..."
        val generalDue = if (config.cloudOnly) databaseOnlyDue.take(slots)
          else CloudIntelligence.candidates(context, slots, config.cloudDiscovery).orEmpty()
        val guidedDue = if (wide != null && config.scarcityDiscovery && !config.cloudOnly &&
            CloudIntelligence.databaseVersion >= 5 && slots >= 3 && !stopRequested && haltReason.isBlank()) {
          // Reuse existing Finder profile membership; never start another Finder
          // page. Up to two of the existing due catalog slots, not extra ASINs.
          val profile = if (wideFocusRotation == 0) "scarcity" else "low_competition"
          CloudIntelligence.candidates(context, minOf(2, slots / 2), false, strategy = profile).orEmpty()
        } else emptyList()
        val due = (guidedDue + generalDue).distinctBy { it.asin }.take(slots)
        val guidedKeys = guidedDue.map { it.asin }.toSet()
        // Trade at most six exact catalog lookups for related-family lookups.
        // If the first seeds are unusable, keep spending slots on exact due
        // ASINs until there is at least one eligible seed.
        val familyReserve = if (retailFamilyMode && slots >= 2) minOf(6, maxOf(1, slots / 5)) else 0
        for ((dueIndex, candidate) in due.withIndex()) {
          if (familyReserve > 0 && dueIndex >= slots - familyReserve &&
              groups.any { group -> group.firstOrNull()?.let { retailFamilyKeyword(it.product).isNotBlank() } == true }) break
          val asin = candidate.asin
          if (stopRequested || haltReason.isNotBlank()) break
          val label = "Personal database · exact ASIN $asin"
          searchMessage = label
          try {
            amazonCatalogSearches++
            cloudLookupCount++
            val products = catalogLookup("amazon-search?identifier=$asin&identifierType=ASIN&details=1&limit=20", label, supply = false)
            cloudAttempts.add(asin)
            decodedCatalogAsins.addAll(products.map { it.asin })
            val product = products.firstOrNull { it.asin == asin }
            if (product == null) {
              rejectedCatalog.getOrPut("no exact catalog record") { mutableSetOf() }.add(asin)
              cloudConclusiveChecks[asin] = "review"
              continue
            }
            val reason = reverseCatalogRejection(product, criteria)
            if (reason != null) {
              rejectedCatalog.getOrPut(reason) { mutableSetOf() }.add(asin)
              catalogExample(product, reason)
              if (reason != "rank filter") cloudConclusiveChecks[asin] = "rejected"
              else cloudAttemptReasons[asin] = "rank_filter"
              continue
            }
            if (retailFamilyMode) {
              val retailReason = retailDiscoveryRejection(product)
              if (retailReason != null) {
                retailFamilyScreened[retailReason] = (retailFamilyScreened[retailReason] ?: 0) + 1
                if (retailFamilyExamples.size < 4)
                  retailFamilyExamples.add("$asin: ${product.title.take(100)} [size=${product.size.take(65)}]: $retailReason")
                // A strategy-specific skip is NOT a conclusive rejection or
                // no-supply outcome. Use the existing temporary defer reason.
                cloudAttemptReasons[asin] = "pack_unknown"
                continue
              }
            }
            val keyword = (if (retailFamilyMode) retailFamilyKeyword(product).takeIf { it.isNotBlank() } else null)
              ?: reverseModelQuery(product) ?: reverseKeyword(product)
            if (keyword.isBlank() || excludedResearchTitle(keyword)) {
              cloudAttemptReasons[asin] = "identity_unresolved"
              continue
            }
            val category = product.mainCategoryRanks.firstOrNull()?.category.orEmpty()
            val source = DiscoveryQuery(keyword, productCategories.firstOrNull { it.equals(category, true) } ?: "Other")
            groups.add(listOf(ReverseCatalogCandidate(product, source)))
            cloudChosen.add(asin)
            if (asin in guidedKeys) guidedDueSelected++
            cloudProductSources[asin] = candidate
            allCatalogAsins.add(asin)
          } catch (e: ScanStoppedException) { throw e }
          catch (e: CancellationException) { throw e }
          catch (e: Exception) {
            catalogErrors++
            lastError = e.message.orEmpty().take(180)
            if (e is WorkerRequestException && e.throttled) haltReason = "Amazon catalog request allowance reached."
          }
        }
        if (retailFamilyMode && familyReserve > 0 && groups.isNotEmpty() && !stopRequested && haltReason.isBlank()) {
          val familyCap = minOf(6, (slots - cloudLookupCount).coerceAtLeast(0))
          val seeds = groups.mapNotNull { it.firstOrNull() }
            .filter { retailFamilyKeyword(it.product).isNotBlank() }
            .distinctBy { discoveryKey(it.source) }
            .sortedWith(compareByDescending<ReverseCatalogCandidate> { reverseCatalogPriority(it.product) }
              .thenBy { it.product.quantityEvidence.count ?: Int.MAX_VALUE })
          for (seed in seeds) {
            if (stopRequested || haltReason.isNotBlank() || retailFamilyLookups >= familyCap) break
            val term = retailFamilyKeyword(seed.product)
            val label = "Multi-pack family · related sizes: ${term.take(65)}"
            searchMessage = label
            try {
              retailFamilyLookups++
              amazonCatalogSearches++
              val encoded = URLEncoder.encode(term, "UTF-8")
              val rows = catalogLookup("amazon-search?q=$encoded&details=1&limit=20", label, supply = false)
              decodedCatalogAsins.addAll(rows.map { it.asin })
              val seenSizes = groups.flatten().filter { discoveryKey(it.source) == discoveryKey(seed.source) }
                .mapNotNull { it.product.quantityEvidence.count }.toMutableSet()
              val siblings = rows.filter {
                if (!(it.asin !in allCatalogAsins && reverseCatalogRejection(it, criteria) == null)) false
                else if (productFormConflict(seed.product.identityFacts, it.identityFacts) != null) {
                  retailFamilyFormRejected.add("${seed.product.asin}|${it.asin}")
                  false
                } else retailFamilyRelated(seed.product, it)
              }.sortedWith(compareBy<AmazonProduct> { it.quantityEvidence.count ?: Int.MAX_VALUE }
                .thenByDescending { reverseCatalogPriority(it) })
                .filter { seenSizes.add(it.quantityEvidence.count ?: -1) }.take(2)
              if (siblings.isNotEmpty()) {
                val groupIndex = groups.indexOfFirst { group -> group.firstOrNull()?.product?.asin == seed.product.asin }
                if (groupIndex >= 0) {
                  val added = siblings.map { ReverseCatalogCandidate(it, seed.source) }
                  groups[groupIndex] = groups[groupIndex] + added
                  siblings.forEach {
                    retailFamilyDerived[it.asin] = seed.product.asin
                    allCatalogAsins.add(it.asin)
                  }
                }
              }
            } catch (e: ScanStoppedException) { throw e }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
              catalogErrors++
              lastError = e.message.orEmpty().take(180)
              if (e is WorkerRequestException && e.throttled) haltReason = "Amazon catalog request allowance reached."
            }
          }
        }
      }
      val exploratoryQueries = if (config.cloudOnly) emptyList() else config.queries.take(config.queries.size - cloudLookupCount)
      for ((index, query) in exploratoryQueries.withIndex()) {
        if (stopRequested || haltReason.isNotBlank()) break
        val label = "Amazon-first · catalog ${index + 1}/${config.queries.size}: ${query.keyword}"
        searchMessage = label
        searchedFamilies.add(query.keyword)
        try {
          amazonCatalogSearches++
          val encoded = URLEncoder.encode(query.keyword, "UTF-8")
          val exactAsin = query.keyword.trim().uppercase(Locale.US).takeIf {
            !config.automatic && it.matches(Regex("B0[A-Z0-9]{8}"))
          }
          val catalogPath = if (exactAsin != null)
            "amazon-search?identifier=$exactAsin&identifierType=ASIN&details=1&limit=20"
            else "amazon-search?q=$encoded&details=1&limit=20"
          val products = catalogLookup(catalogPath, label, supply = false)
          if (wide != null) visitedCatalogQueries.add(query)
          if (freshDiscovery) {
            if (familyVisitedAt(context, "catalog", query) == 0L) newlyVisitedFamilies.add(discoveryKey(query))
            noteFamilyVisit(context, "catalog", query)
          }
          decodedCatalogAsins.addAll(products.map { it.asin })
          val eligible = products.filter { product ->
            val reason = reverseCatalogRejection(product, criteria)
            if (reason != null) {
              rejectedCatalog.getOrPut(reason) { mutableSetOf() }.add(product.asin)
              catalogExample(product, reason)
            }
            reason == null
          }.sortedWith(compareBy<AmazonProduct> {
              if (config.automatic && config.adaptiveDiscovery && config.quantityMode && !reverseHasPhysicalPack(it)) 1 else 0
            }.thenBy { if (config.adaptiveDiscovery) recentAsins[it.asin] ?: 0L else 0L }
              .thenByDescending { (if (config.adaptiveDiscovery) reverseCatalogPriority(it) else reverseCatalogEvidence(it).toDouble()) +
                (if (config.quantityMode && reverseHasPhysicalPack(it)) 3.0 else 0.0) })
          eligible.forEach { allCatalogAsins.add(it.asin) }
          eligibleCatalog = allCatalogAsins.size
          val ordered = if (config.automatic && config.adaptiveDiscovery && config.quantityMode)
            diversifyReversePackSizes(eligible, recentAsins) else eligible
          groups.add(ordered.map { ReverseCatalogCandidate(it, query) })
        } catch (e: ScanStoppedException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          catalogErrors++
          lastError = e.message.orEmpty().take(180)
          if (e is WorkerRequestException && e.throttled) haltReason = "Amazon catalog request allowance reached."
        }
      }
      eligibleCatalog = allCatalogAsins.size
      return CatalogDiscovery(groups)
    }

    private suspend fun priceCatalog(catalog: CatalogDiscovery, searchBudget: Int,
      supplyRows: List<SupplyCandidate>,
      onPricedBatch: (List<ReverseTarget>) -> Unit = {}): PreparedReverseScan {
      val groups = catalog.groups
      val allCatalogAsins = catalog.products.map { it.asin }.toSet()
      val previousAmazonCap = if (config.automatic && config.adaptiveDiscovery)
        minOf(80, maxOf(10, (limit * 3 + 9) / 10))
        else minOf(40, maxOf(10, (limit + 3) / 4))
      // Use the otherwise-unused capacity in the existing 20-ASIN pricing
      // batches, but leave at least one eBay request per sampled ASIN.
      val roundedAmazonCap = ((previousAmazonCap + 19) / 20) * 20
      val broadAmazonCap = if (config.automatic && config.adaptiveDiscovery && config.quantityMode && limit >= 100)
        maxOf(60, roundedAmazonCap) else roundedAmazonCap
      // Hybrid trades part of the original pricing/search budget for actual
      // supply-led discovery; it does not start a second full scan.
      val amazonCap = if (retailFamilyMode) minOf(30, searchBudget, allCatalogAsins.size)
      else if (config.cloudOnly) minOf(30, searchBudget, groups.size)
      else if (wide != null)
        minOf(wide.initialPrices, searchBudget - supplySearchBudget(searchBudget))
      else if (hybridEnabled)
        minOf(40, broadAmazonCap, searchBudget - supplySearchBudget(searchBudget))
      else if (config.automatic) minOf(searchBudget, broadAmazonCap) else previousAmazonCap
      val baseline = if (wide != null) {
        val first = balancedReverseCatalog(groups, minOf(groups.count { it.isNotEmpty() }, amazonCap))
        val freshPacks = groups.map { group -> group.filter {
          reverseHasPhysicalPack(it.product) && it.product.asin !in recentAsins
        } }
        val otherPacks = groups.map { group -> group.filter { reverseHasPhysicalPack(it.product) } }
        val allRows = balancedReverseCatalog(groups, amazonCap)
        // Each family can get its first slot, then prioritize fresh packs.
        // Reserve direct opportunities rather than excluding unconfirmed packs.
        val direct = balancedReverseCatalog(groups.map { group ->
          group.filterNot { reverseHasPhysicalPack(it.product) }
        }, maxOf(1, amazonCap / 8))
        val firstAsins = first.map { it.product.asin }.toSet()
        val identitySlots = balancedReverseCatalog(groups.map { group ->
          group.filter { it.product.asin !in recentAsins && it.product.asin !in firstAsins &&
            (reverseBarcode(it.product) != null || reverseModelQuery(it.product) != null) }
        }, maxOf(1, amazonCap / 4))
        (first + identitySlots + direct + balancedReverseCatalog(freshPacks, amazonCap) +
          balancedReverseCatalog(otherPacks, amazonCap) + allRows)
          .distinctBy { it.product.asin }.take(amazonCap)
      } else balancedReverseCatalog(groups, amazonCap)
      val candidateByAsin = groups.flatten().associateBy { it.product.asin }
      // Only bounded slots are supply-informed; the rest retain family/pack diversity.
      val supplyPreferred = (supplyRows.mapNotNull { it.relatedAsins.firstOrNull() } +
        supplyRows.mapNotNull { it.relatedAsins.getOrNull(1) }).distinct()
        .mapNotNull { candidateByAsin[it] }.take(if (wide != null) amazonCap / 3 else minOf(10, amazonCap / 4))
      val normalSample = if (wide != null) {
        val familiesFirst = balancedReverseCatalog(groups, minOf(groups.count { it.isNotEmpty() }, amazonCap))
        val occupied = (familiesFirst + supplyPreferred).map { it.product.asin }.toSet()
        val productive = groups.filter { group ->
          group.firstOrNull()?.let { profitYield(context, "reverse|${discoveryKey(it.source)}").proven } == true
        }.sortedByDescending { profitYield(context, "reverse|${discoveryKey(it.first().source)}").score }
        val learnedSlots = balancedReverseCatalog(productive.map { group ->
          group.filter { it.product.asin !in occupied && it.product.asin !in recentAsins }
        }, maxOf(1, amazonCap / 8))
        val chosen = (familiesFirst + supplyPreferred + learnedSlots + baseline)
          .distinctBy { it.product.asin }.take(amazonCap)
        val learnedAsins = learnedSlots.map { it.product.asin }.toSet()
        learnedPriceSlots = chosen.count { it.product.asin in learnedAsins }
        chosen
      } else (supplyPreferred + baseline).distinctBy { it.product.asin }.take(amazonCap)
      val dueSample = cloudChosen.mapNotNull { candidateByAsin[it] }.take(if (config.cloudOnly) amazonCap else maxOf(1, amazonCap / 3))
      val relatedSample = if (retailFamilyMode)
        balancedReverseCatalog(groups.map { group -> group.filter { it.product.asin in retailFamilyDerived } }, amazonCap)
      else emptyList()
      val freshNormal = if (freshDiscovery) {
        val unusedFresh = balancedReverseCatalog(groups.map { group ->
          group.filter { it.product.asin !in recentAsins }
        }, amazonCap)
        normalSample.filter { it.product.asin !in recentAsins } + unusedFresh + normalSample
      } else normalSample
      val basePlanned = (dueSample + relatedSample + freshNormal).distinctBy { it.product.asin }.take(amazonCap)
      eligibility.prime(basePlanned.map { it.product.asin }) { stopRequested }
      // Wide discovery only: bounded additional cache lookups and at most
      // twelve live preflight ASINs per scan. Preserve due, supply-informed
      // and first-family slots. Never exclude a product merely for being
      // unknown and never infer permission for other products of a brand.
      val eligibilityPilot = wide != null && config.automatic && CloudIntelligence.canCheckSellerEligibility &&
        !stopRequested && !eligibility.unavailable
      val originalKeys = basePlanned.map { it.product.asin }.toSet()
      val cacheBackups = if (eligibilityPilot) balancedReverseCatalog(
        groups.map { group -> group.filter { it.product.asin !in originalKeys } }, minOf(40, maxOf(12, amazonCap / 2)))
      else emptyList()
      if (eligibilityPilot) eligibility.prime(cacheBackups.map { it.product.asin }) { stopRequested }
      val planned = basePlanned.toMutableList()
      if (eligibilityPilot && !stopRequested) {
        val familyLeaders = basePlanned.distinctBy { discoveryKey(it.source) }
        val protectedAsins = (dueSample + relatedSample + supplyPreferred + familyLeaders)
          .map { it.product.asin }.toSet()
        // Promote at most six cached-clear replacements of unknown, non-
        // reserved slots in the SAME family. The majority of the sample
        // and all family coverage remain exploration, not stale repeats.
        var promotions = 0
        for (candidate in cacheBackups.filter { eligibility.cached(it.product.asin).clear }) {
          if (promotions >= minOf(6, amazonCap / 10) || stopRequested) break
          val index = planned.indexOfLast { row ->
            discoveryKey(row.source) == discoveryKey(candidate.source) &&
              row.product.asin !in protectedAsins &&
              (!freshDiscovery || candidate.product.asin !in recentAsins || row.product.asin in recentAsins) &&
              eligibility.cached(row.product.asin).currentStatus == "unknown"
          }
          if (index < 0 || planned.any { it.product.asin == candidate.product.asin }) continue
          planned[index] = candidate
          promotions++
          eligibility.noteClearPromotion()
        }
        // Probe the highest-evidence unknowns: supply-informed targets
        // first, due targets next, then explicit pack/identifier candidates
        // across different families. Do not spend requests on cached rows.
        val present = planned.map { it.product.asin }.toSet()
        val preferred = (supplyPreferred + dueSample + planned.sortedWith(
          compareByDescending<ReverseCatalogCandidate> { reverseHasPhysicalPack(it.product) &&
            (reverseBarcode(it.product) != null || reverseModelQuery(it.product) != null) }
            .thenByDescending { reverseHasPhysicalPack(it.product) }
        )).distinctBy { it.product.asin }.filter {
          it.product.asin in present && eligibility.cached(it.product.asin).currentStatus == "unknown"
        }
        val distinctFamilies = preferred.distinctBy { discoveryKey(it.source) }
        val probes = (distinctFamilies + preferred).distinctBy { it.product.asin }.take(12)
        if (probes.isNotEmpty()) {
          searchMessage = "Checking selling eligibility before pricing · ${probes.size} ASINs"
          eligibility.preflight(probes.map { it.product.asin }) { stopRequested }
        }
      }
      val plannedSample = planned.toList()
      val initialAllowed = plannedSample.filterNot { eligibility.excludeBeforePricing(it.product.asin) }
      val excluded = plannedSample.size - initialAllowed.size
      val plannedKeys = plannedSample.map { it.product.asin }.toSet()
      val replacements = if (excluded > 0 && !stopRequested) {
        val backup = (cacheBackups + balancedReverseCatalog(groups.map { group ->
          group.filter { it.product.asin !in plannedKeys }
        }, minOf(40, maxOf(excluded, excluded * 2)))).distinctBy { it.product.asin }
          .filter { it.product.asin !in plannedKeys }
        eligibility.prime(backup.map { it.product.asin }) { stopRequested }
        val allowed = backup.filterNot { eligibility.excludeBeforePricing(it.product.asin) }
        // Prefer a replacement from the blocked product's family and
        // account-cleared candidates within that family. Fall back to a
        // different family only when necessary; never raise the price cap.
        val used = mutableSetOf<String>()
        val blockedRows = plannedSample.filter { eligibility.cached(it.product.asin).blocked }
        blockedRows.mapNotNull { row ->
          val family = discoveryKey(row.source)
          val options = allowed.filter { it.product.asin !in used }
          val next = options.firstOrNull { discoveryKey(it.source) == family && eligibility.cached(it.product.asin).clear }
            ?: options.firstOrNull { discoveryKey(it.source) == family && eligibility.cached(it.product.asin).approvalRequired }
            ?: options.firstOrNull { discoveryKey(it.source) == family }
            ?: options.firstOrNull { eligibility.cached(it.product.asin).clear }
            ?: options.firstOrNull { eligibility.cached(it.product.asin).approvalRequired }
            ?: options.firstOrNull()
          next?.also { used.add(it.product.asin) }
        }.take(excluded)
      } else emptyList()
      val sample = (initialAllowed + replacements).distinctBy { it.product.asin }.take(amazonCap)
      cloudPricedCount = sample.count { it.product.asin in cloudChosen }
      retailFamilyPriced = sample.count { it.product.asin in retailFamilyDerived }
      val sampledAsins = (sample + plannedSample).map { it.product.asin }.toSet()
      val actualSampled = sample.map { it.product.asin }.toSet()
      supplyInformedAsins = supplyPreferred.count { it.product.asin in actualSampled }
      sampled = sample.size
      confirmedPackSampled = sample.count { reverseHasPhysicalPack(it.product) }
      freshSampledAsins = sample.count { it.product.asin !in recentAsins }
      val confirmedSample = sample.filter { reverseHasPhysicalPack(it.product) }
      diversePackFamilies = confirmedSample.groupBy { discoveryKey(it.source) }.values.count { group ->
        group.mapNotNull { it.product.quantityEvidence.count }.distinct().size > 1
      }
      packSampleMix = confirmedSample.mapNotNull { it.product.quantityEvidence.count }
        .groupingBy { it }.eachCount().toSortedMap().entries.joinToString(", ") { "${it.key}-unit: ${it.value}" }
      val targets = mutableListOf<ReverseTarget>()
      // Price the bounded product sample in the existing batches of at most 20,
      // preserving the shared SP-API pacing and retry rules.
      pricingStage = true
      for ((batchIndex, rows) in sample.chunked(20).withIndex()) {
        if (stopRequested || haltReason.isNotBlank() || pricingNotice.isNotBlank()) break
        val label = "$scanDirection · pricing batch ${batchIndex + 1}/${(sample.size + 19) / 20} (${rows.size} ASINs)"
        searchMessage = label
        try {
          priceBatches++
          initialRequested += rows.size
          val result = quotePrices(rows.map { it.product.asin }, label)
          val quoted = quoteFees(result.prices, label, primaryOnly = hybridEnabled)
          val beforeBatch = targets.size
          for (row in rows) {
            val asin = row.product.asin
            val price = quoted[asin.uppercase(Locale.US)]
            if (price == null) {
              pricingErrors++
              lastError = result.errors[asin.uppercase(Locale.US)] ?: result.unassignedError.ifBlank { "No pricing response for $asin" }
              continue
            }
            val lowestOffer = price.lowestOffer
            if (lowestOffer == null) {
              withoutOffer++; processedAsins.add(asin)
              if (asin in cloudChosen && price.noCurrentOffer) cloudConclusiveChecks[asin] = "review"
              if (config.scarcityDiscovery && price.noCurrentOffer && criteria?.showNoOffer == true)
                scarcityNoOffers[asin] = row to price
              continue
            }
            pricedAsins++
            if (price.fbaFeeAt(lowestOffer.totalPrice) == null) {
              if (asin in cloudChosen) cloudAttemptReasons[asin] = "fees_unavailable"
              unavailableFees++; continue
            }
            // Valid offer and fee data were obtained even if this ASIN
            // ultimately has no eBay search slot. Avoid repeatedly pricing it
            // ahead of never-sampled candidates in the next automatic round.
            processedAsins.add(asin)
            val economics = reverseEconomics(row.product, price, config)
            if (economics == null) {
              noBuyingRoom++
              if (asin in cloudChosen && lowestOffer.currency == "USD" && lowestOffer.totalPrice > 0.0)
                cloudConclusiveChecks[asin] = "no_profit"
              continue
            }
            targets.add(ReverseTarget(row, price, economics))
            if (CloudIntelligence.connected) {
              val ceiling = economics.fullLotCeiling(1, 1.0)
              cloudEconomics[asin] = if (ceiling.isFinite() && ceiling > 0.0)
                kotlin.math.floor(ceiling * 100.0).toLong().coerceIn(0L, 100000000L) else null
            }
          }
          if (targets.size > beforeBatch) onPricedBatch(targets.subList(beforeBatch, targets.size).toList())
          if (result.throttled) pricingNotice = "Amazon pricing throttled; only already priced ASINs were searched."
        } catch (e: ScanStoppedException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          pricingErrors += rows.size
          lastError = e.message.orEmpty().take(180)
          if (e is WorkerRequestException && e.throttled) pricingNotice = "Amazon pricing allowance reached; only already priced ASINs were searched."
        }
      }
      pricingStage = false
      val targetByAsin = targets.associateBy { it.product.asin }
      usablePricedTargets = targets.size
      confirmedPackTargets = targets.count { reverseHasPhysicalPack(it.product) }
      if (config.automatic) pilotBenchmark = when {
        benchmarkAsin in targetByAsin -> "priced with buying room"
        sample.any { it.product.asin == benchmarkAsin } -> "sampled, no usable price/buying room"
        benchmarkAsin in allCatalogAsins -> "eligible, not sampled"
        else -> "not in eligible catalog results"
      }
      return PreparedReverseScan(searchBudget, sampledAsins, targets, catalog.products)
    }

    // Price FIRST: the guided profile pool is sampled without family catalog
    // searches. Only economics-qualified current quotes get exact ASIN catalog
    // lookups; only catalog IDs with buying room get eBay requests.
    private suspend fun prepareValueFirst(budget: Int): PreparedReverseScan {
      val empty = PreparedReverseScan(budget, emptySet(), emptyList(), emptyList())
      if (stopRequested || budget <= 0) return empty
      searchMessage = "Value-First · loading due Keepa profiles..."
      val seedCap = minOf(valueFirstPriceCap(limit), budget)
      val seeds = CloudIntelligence.valueFirstSeeds(context, seedCap)
      valueSeeds = seeds.rows.size
      valueProfileFailures = seeds.failedProfiles
      valueProfileSummary = seeds.profileCounts.entries.joinToString(" · ") {
        "${cloudDiscoveryLabels[it.key]} ${it.value}"
      }
      valueRefill = seeds.refill
      if (stopRequested) return empty
      if (seeds.rows.isEmpty() && seeds.failedProfiles == cloudDiscoveryRotation.size)
        throw IllegalStateException("Could not load guided due products. No broad search started.")
      if (seeds.rows.isEmpty()) return empty
      val userMax = criteria?.takeIf { it.useBuyingPriceRange }?.ebayPriceRange?.endInclusive?.toDouble()
      val userMin = criteria?.takeIf { it.useBuyingPriceRange }?.ebayPriceRange?.start?.toDouble()
      val quantityOnly = config.quantityMode && criteria?.quantityOnly == true
      fun directRoom(e: ReverseEconomics): Boolean = !quantityOnly && valueFirstAffordable(valueFirstCeiling(e, 1, userMax), userMin)
      fun bulkRoom(e: ReverseEconomics): Boolean = config.quantityMode &&
        valueFirstAffordable(valueFirstCeiling(e, VALUE_FIRST_BULK_PROBE_PACKS, userMax), userMin)
      eligibility.prime(seeds.rows.map { it.asin }) { stopRequested }
      val sample = seeds.rows.filterNot { eligibility.excludeBeforePricing(it.asin) }
      sampled = sample.size
      val requested = linkedSetOf<String>()
      val live = mutableListOf<Triple<DueCloudProduct, AmazonPriceResult, ReverseEconomics>>()
      pricingStage = true
      for ((index, rows) in sample.chunked(20).withIndex()) {
        if (stopRequested || haltReason.isNotBlank() || pricingNotice.isNotBlank()) break
        val label = "Value-First · live price/fees ${index + 1}/${(sample.size + 19) / 20}"
        searchMessage = label
        try {
          priceBatches++
          initialRequested += rows.size
          requested.addAll(rows.map { it.asin })
          val result = quotePrices(rows.map { it.asin }, label)
          val quotes = quoteFees(result.prices, label, primaryOnly = true)
          for (row in rows) {
            val asin = row.asin
            val price = quotes[asin]
            if (price == null) {
              pricingErrors++
              lastError = result.errors[asin] ?: result.unassignedError.ifBlank { "No pricing response for $asin" }
              continue
            }
            cloudAttempts.add(asin)
            cloudProductSources[asin] = row
            cloudPricedCount++
            if (price.lowestOffer == null) {
              withoutOffer++
              if (price.noCurrentOffer) cloudConclusiveChecks[asin] = "review"
              continue
            }
            pricedAsins++
            if (price.fbaFeeAt(price.lowestOffer.totalPrice) == null) {
              unavailableFees++
              cloudAttemptReasons[asin] = "fees_unavailable"
              continue
            }
            val econ = reverseQuoteEconomics(price, config)
            if (econ == null || (!directRoom(econ) && !bulkRoom(econ))) {
              noBuyingRoom++
              // Discovery criteria can change, and a bounded five-pack
              // probe is not proof of no profitable supply. Defer instead
              // of recording a conclusive failed listing comparison.
              cloudAttemptReasons[asin] = "unsearched"
              continue
            }
            live.add(Triple(row, price, econ))
          }
          if (result.throttled) pricingNotice = "Amazon pricing throttled; only already priced ASINs were searched."
        } catch (e: ScanStoppedException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          pricingErrors += rows.size
          lastError = e.message.orEmpty().take(180)
          if (e is WorkerRequestException && e.throttled)
            pricingNotice = "Amazon pricing allowance reached; only already priced ASINs were searched."
        }
      }
      pricingStage = false
      valueEligibleQuotes = live.size
      // Direct-room targets first, then low live offer competition and room.
      // Cache-only eligibility can reorder but never promotes inferred approval.
      val ranked = live.sortedWith(compareByDescending<Triple<DueCloudProduct, AmazonPriceResult, ReverseEconomics>> {
        eligibility.cached(it.first.asin).clear
      }.thenByDescending { directRoom(it.third) }
        .thenBy { if (it.second.offerCount > 0) it.second.offerCount else Int.MAX_VALUE }
        .thenByDescending { it.third.ceilingPerPack })
      if (!stopRequested) eligibility.preflight(ranked.map { it.first.asin }) { stopRequested }
      val targets = mutableListOf<ReverseTarget>()
      // Bound exact catalog requests independently of price batches.
      val catalogCap = minOf(seedCap, 60, budget)
      for ((row, price, econ) in ranked.filterNot { eligibility.excludeBeforePricing(it.first.asin) }.take(catalogCap)) {
        if (stopRequested || haltReason.isNotBlank()) break
        val asin = row.asin
        val label = "Value-First · exact catalog $asin (${cloudLookupCount + 1}/$catalogCap)"
        searchMessage = label
        try {
          amazonCatalogSearches++
          cloudLookupCount++
          val products = catalogLookup("amazon-search?identifier=$asin&identifierType=ASIN&details=1&limit=20", label, supply = false)
          decodedCatalogAsins.addAll(products.map { it.asin })
          val product = products.firstOrNull { it.asin == asin }
          if (product == null) {
            rejectedCatalog.getOrPut("no exact catalog record") { mutableSetOf() }.add(asin)
            cloudConclusiveChecks[asin] = "review"
            continue
          }
          val reason = reverseCatalogRejection(product, criteria)
          if (reason != null) {
            rejectedCatalog.getOrPut(reason) { mutableSetOf() }.add(asin)
            catalogExample(product, reason)
            cloudAttemptReasons[asin] = if (reason == "rank filter") "rank_filter" else "identity_unresolved"
            continue
          }
          eligibleCatalog++
          val barcode = reverseBarcode(product)
          val model = reverseModelQuery(product)
          if (barcode == null && model == null) {
            valueNoIdentifier++
            cloudAttemptReasons[asin] = "identity_unresolved"
            continue
          }
          if (!directRoom(econ) && (!bulkRoom(econ) || !reverseHasPhysicalPack(product))) {
            valueNoPack++
            cloudAttemptReasons[asin] = "pack_unknown"
            continue
          }
          val category = product.mainCategoryRanks.firstOrNull()?.category.orEmpty()
          val source = DiscoveryQuery(model ?: barcode!!, productCategories.firstOrNull { it.equals(category, true) } ?: "Other")
          targets.add(ReverseTarget(ReverseCatalogCandidate(product, source), price, econ))
          cloudChosen.add(asin)
          val ceiling = valueFirstCeiling(econ, 1, null)
          cloudEconomics[asin] = if (ceiling.isFinite() && ceiling > 0.0)
            kotlin.math.floor(ceiling * 100.0).toLong().coerceIn(0L, 100000000L) else null
        } catch (e: ScanStoppedException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          catalogErrors++
          lastError = e.message.orEmpty().take(180)
          if (e is WorkerRequestException && e.throttled) haltReason = "Amazon catalog request allowance reached."
        }
      }
      usablePricedTargets = targets.size
      confirmedPackSampled = targets.count { reverseHasPhysicalPack(it.product) }
      confirmedPackTargets = confirmedPackSampled
      return PreparedReverseScan(budget, requested, targets, targets.map { it.product })
    }

    private suspend fun prepareHybrid(budget: Int): PreparedReverseScan = coroutineScope {
      supplyLaneActive = true
      val catalogStarted = SystemClock.elapsedRealtime()
      var supplySearchMs = 0L
      val supplyDeferred = async {
        val started = SystemClock.elapsedRealtime()
        discoverSupplyGroups(budget).also { supplySearchMs = SystemClock.elapsedRealtime() - started }
      }
      val catalog = collectCatalog()
      val catalogCollectionMs = SystemClock.elapsedRealtime() - catalogStarted
      val groups = supplyDeferred.await()
      val rankStarted = SystemClock.elapsedRealtime()
      val rows = localWork("supply ranking") { rankSupply(catalog, groups) }
      val rankingMs = SystemClock.elapsedRealtime() - rankStarted
      supplySelected = rows.size
      candidateCount = rows.size
      // At most 32 batches (640 / 20) in the largest scan. No
      // producer waiting on the eBay lane and no unbounded channel.
      val batches = Channel<List<ReverseTarget>>(32)
      val pricesDeferred = async {
        val started = SystemClock.elapsedRealtime()
        try {
          priceCatalog(catalog, budget, rows) { batch ->
            if (marketEnabled) batch.forEach { marketReadyTargets[it.product.asin] = it }
            if (wide != null) batches.trySend(batch)
          }.also {
            catalogStageMs = catalogCollectionMs + SystemClock.elapsedRealtime() - started
          }
        } finally { batches.close() }
      }
      val detailStarted = SystemClock.elapsedRealtime()
      val verified = verifySupply(catalog.products, rows)
      // No reverse eBay prefetch has started yet. The request counter
      // attributes supply calls, including any interrupted attempts.
      supplyLaneActive = false
      supplyStageMs = supplySearchMs + rankingMs + SystemClock.elapsedRealtime() - detailStarted
      // Supply has finished its eBay calls. A single eBay lane prefetches
      // primary search pages as pricing continues, without extra requests.
      // Full matching waits for all prices, so alternate pack comparisons
      // are never lost due to their pricing batch arriving later.
      try {
        if (wide != null) prefetchReversePages(batches, budget)
      } finally { batches.cancel() }
      val prepared = pricesDeferred.await()
      evaluateSupply(prepared, verified)
      prepared
    }

    private fun wideBulkFocus(product: AmazonProduct): ReverseBulkFocus =
      reverseInitialBulkFocus(Math.floorMod(product.asin.hashCode(), 3) + wideFocusRotation, true)

    private fun reversePrimaryVariant(product: AmazonProduct): String =
      reverseBulkKeyword(product).ifBlank {
        reverseKeyword(product, shorter = true).ifBlank { reverseKeyword(product) }
      }

    private fun reversePageKey(query: DiscoveryQuery, code: String?, term: String, max: Double?,
      pageSize: Int, offset: Int): String =
      "${query.categoryId}|${code.orEmpty()}|${term.lowercase(Locale.US)}|${max?.let { kotlin.math.floor(it * 100) }}|$pageSize|$offset"

    private suspend fun prefetchReversePages(batches: Channel<List<ReverseTarget>>, budget: Int) {
      val cap = minOf(128, maxOf(16, (wide?.initialPrices ?: 0) / 2))
      val userMax = if (criteria?.useBuyingPriceRange == true) criteria.ebayPriceRange.endInclusive.toDouble() else null
      if (userMax != null && userMax < 0.01) return
      val attempted = mutableSetOf<String>()
      val started = SystemClock.elapsedRealtime()
      try {
        for (batch in batches) {
          for (target in batch) {
            if (stopRequested || haltReason.isNotBlank() || ebayQueries >= budget ||
                attempted.size >= cap) return
            val product = target.product
            if (!reverseHasPhysicalPack(product)) continue
            val variant = reversePrimaryVariant(product)
            if (variant.isBlank()) continue
            val term = when (wideBulkFocus(product)) {
              ReverseBulkFocus.LOT -> "$variant lot"
              ReverseBulkFocus.PACK -> "$variant pack"
              ReverseBulkFocus.VARIANT -> variant
            }
            if (excludedResearchTitle(term)) continue
            val source = target.candidate.source
            val query = DiscoveryQuery(term, source.category, source.categoryId)
            val offset = pageRotation.offset("reverse", query, EBAY_PAGE_MAX)
            val key = reversePageKey(query, null, term, userMax, EBAY_PAGE_MAX, offset)
            if (!attempted.add(key)) continue
            val label = "Hybrid · overlapping eBay search ${attempted.size}/$cap: ${product.title.take(65)}"
            searchMessage = label
            try {
              ebayQueries++
              lotSearches++
              val page = ebayRequest(label, "eBay search") {
                searchEbayPage(query, EBAY_PAGE_MAX, offset, reverse = true, maxPrice = userMax,
                  deliveryZip = config.deliveryZip)
              }
              prefetchedPages[key] = page
              pageRotation.observed("reverse", query, EBAY_PAGE_MAX, offset, page)
              if (offset > 0) rotatedPages.add(key)
              prefetchedSearches++
              page.listings.forEach { summaryKeys.add(listingKey(it)) }
            } catch (e: ScanStoppedException) { throw e }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
              ebaySearchErrors++
              lastError = e.message.orEmpty().take(180)
              if (e is WorkerRequestException && e.throttled) haltReason = "eBay search allowance reached."
            }
          }
        }
      } finally { prefetchMs = SystemClock.elapsedRealtime() - started }
    }

    private fun supplySearchBudget(total: Int): Int =
      if (marketEnabled) marketSupplyPages(total) else if (hybridEnabled) hybridSupplyPages(total, supplyPercent) else 0

    private data class SupplyCandidate(val listing: EbayListing, val source: DiscoveryQuery,
      val relatedAsins: List<String> = emptyList(), val evidenceScore: Int = 0)
    private data class VerifiedSupply(val listing: EbayListing, val source: DiscoveryQuery,
      val key: String, val matches: List<Match>)
    private fun confirmedSupplyLot(listing: EbayListing): Boolean =
      listingEvidence(listing, true) >= 0 &&
        listing.quantityEvidence.textConfirmed && !listing.quantityEvidence.conflict &&
        (listing.quantityEvidence.count ?: 0) in 2..999 &&
        !(listing.identityFacts.kind != null) && !knownMixedOrUncertainLot(listing) &&
        !explicitAftermarketWording.containsMatchIn(listing.title) &&
        !alternativeListing(listing.title, listing.brand)

    private fun directSupplyCandidate(listing: EbayListing, source: DiscoveryQuery? = null): Boolean =
      criteria?.quantityOnly != true && listingEvidence(listing, false) >= 0 &&
        !listing.quantityEvidence.conflict && (listing.quantityEvidence.count ?: 1) == 1 &&
        listing.identifiers.size <= 1 && !reversePossibleBulkHint(listing) &&
        !knownMixedOrUncertainLot(listing) && !explicitAftermarketWording.containsMatchIn(listing.title) &&
        !alternativeListing(listing.title, listing.brand) &&
        (listing.identifiers.size == 1 ||
          (listing.identityFacts.brandKey.isNotBlank() && listing.identityFacts.modelKeys.size == 1) ||
          (wide != null && source != null && source.keyword.isNotBlank() &&
            meaningfulTitle(source.keyword).let { it.size >= 2 && listing.identityFacts.words.containsAll(it) } &&
            listing.identityFacts.neutralCodes.count { code -> code.any { it.isLetter() } && code.any { it.isDigit() } } == 1))

    // Explore model-like title tokens only to justify a detail lookup. Actual
    // eBay details still pass eligibleSupplyCandidate, strict identity,
    // pack and variant checks; title-only hints cannot qualify a result.
    private fun marketSummaryProbe(listing: EbayListing): Boolean =
      marketEnabled && listingEvidence(listing,true) >= 0 && !listing.detailed &&
        !listing.quantityEvidence.conflict && listing.identifiers.size <= 1 &&
        (criteria?.quantityOnly != true || (listing.quantityEvidence.count ?: 0) > 1 || reversePossibleBulkHint(listing)) &&
        !knownMixedOrUncertainLot(listing) && !explicitAftermarketWording.containsMatchIn(listing.title) &&
        !alternativeListing(listing.title,listing.brand) &&
        (listing.identifiers.size == 1 ||
          listing.identityFacts.offered.offeredCodes.any { code -> code.length in 4..32 && code.any { it.isLetter() } && code.any { it.isDigit() } } ||
          (listing.identityFacts.brandKey.isNotBlank() && supplySealedPackagingClaim(listing.title) &&
              listing.identityFacts.meaningful.size >= 3))

    // Permit an independently branded, model-like offered product to reach
    // catalog lookup after detail verification. This is NOT identity proof:
    // no new path publishes a match or promotes its confidence.
    private fun marketDetailedLookupProbe(listing: EbayListing): Boolean =
      marketEnabled && criteria?.quantityOnly != true && listing.detailed &&
        listingEvidence(listing,false) >= 0 && !listing.quantityEvidence.conflict &&
        (listing.quantityEvidence.count ?: 1) == 1 && listing.identifiers.size <= 1 &&
        !reversePossibleBulkHint(listing) && !knownMixedOrUncertainLot(listing) &&
        !explicitAftermarketWording.containsMatchIn(listing.title) &&
        !alternativeListing(listing.title,listing.brand) &&
        listing.identityFacts.brandKey.isNotBlank() &&
        listing.identityFacts.brandKey in listing.identityFacts.offered.offeredBrands &&
        listing.identityFacts.offered.offeredCodes.count { code ->
          code.length in 4..32 && code.any { it.isLetter() } && code.any { it.isDigit() }
        } == 1

    private fun eligibleSupplyCandidate(listing: EbayListing, source: DiscoveryQuery? = null): Boolean =
      confirmedSupplyLot(listing) || scarcitySupplyCandidate(listing) || directSupplyCandidate(listing, source)

    private fun scarcitySupplyCandidate(listing: EbayListing): Boolean =
      config.scarcityDiscovery && scarcityWording.containsMatchIn(listing.title) &&
        listingEvidence(listing, true) >= 0 && !listing.quantityEvidence.conflict &&
        !knownMixedOrUncertainLot(listing) && !explicitAftermarketWording.containsMatchIn(listing.title) &&
        !alternativeListing(listing.title, listing.brand)

    private fun supplySearchStreams(budget: Int): List<Pair<DiscoveryQuery, String>> {
      val sources = config.queries.distinctBy { discoveryKey(it) }
      val categories = sources.map { it.category }.distinct()
      if (categories.isEmpty()) return emptyList()
      val prefs = discoveryPrefs(context)
      val cursor = prefs.getInt("hybridSupplyRotation", 0) and Int.MAX_VALUE
      val rotation = cursor % categories.size
      val orderedCategories = categories.drop(rotation) + categories.take(rotation)
      val groups = orderedCategories.map { category ->
        val seeds = reverseSeedPool(category, adaptive = true, quantityMode = true, wide = true)
        val index = (cursor / categories.size) % seeds.size
        val rotated = seeds.drop(index) + seeds.take(index)
        (rotated.map { DiscoveryQuery(it.term, category, it.categoryId) } +
          sources.filter { it.category == category }).distinctBy { discoveryKey(it) }
          .sortedBy { familyVisitedAt(context, "supply", it) }
      }
      val overlap = sources.sortedBy { familyVisitedAt(context, "supply", it) }
        .take((budget * 2 + 2) / 3)
      val rotating = (overlap + (0 until (groups.maxOfOrNull { it.size } ?: 0)).flatMap { i ->
        groups.mapNotNull { it.getOrNull(i) }
      }).distinctBy { discoveryKey(it) }.take(budget)
      prefs.edit().putInt("hybridSupplyRotation", (cursor % 100000 + 1)).apply()
      // Start with diverse families and rotate intent instead of buying the
      // same "lot" page repeatedly. Clearance/closeout can surface singles;
      // wholesale/bulk/lot can surface true multi-unit sourcing opportunities.
      val terms = listOf("lot", "wholesale", "clearance", "bulk", "closeout")
      fun intent(index: Int): String = terms[(cursor + index) % terms.size]
      val directBudget = if (wide != null && criteria?.quantityOnly != true) minOf(4, budget / 5) else 0
      val normal = rotating.mapIndexed { i, source -> source to intent(i) }
      val scarcityBudget = if (config.scarcityDiscovery) maxOf(1, budget / 3).coerceAtMost(budget) else 0
      val scarcity = rotating.take(scarcityBudget)
        .mapIndexed { i, source -> source to scarcityTerms[(cursor + i) % scarcityTerms.size] }
      // Plain family searches permit expensive single items that never use
      // lot/wholesale/clearance terminology; rotate them across fresh families.
      val direct = rotating.drop(scarcityBudget).take(directBudget).map { it to "" }
      val reservedFamilies = (scarcity + direct).map { discoveryKey(it.first) }.toSet()
      return (scarcity + direct + normal.filter { discoveryKey(it.first) !in reservedFamilies }).distinct().take(budget)
    }

    private suspend fun discoverMarketGroups(searchBudget: Int): List<List<SupplyCandidate>> {
      val prefs = discoveryPrefs(context)
      val cursor = prefs.getInt("marketSweepRotationV1",0) and Int.MAX_VALUE
      val budget = supplySearchBudget(searchBudget)
      val userMin = if (criteria?.useBuyingPriceRange == true)
        kotlin.math.ceil(criteria.ebayPriceRange.start.toDouble() * 100.0).toLong().coerceAtLeast(1L) else 1L
      val userMax = if (criteria?.useBuyingPriceRange == true)
        kotlin.math.floor(criteria.ebayPriceRange.endInclusive.toDouble() * 100.0).toLong().coerceAtMost(100000000L) else 100000000L
      val plans = marketSweepPlan(config.queries.map { it.category }.distinct(),budget,cursor,userMin,userMax)
      val groups = mutableListOf<List<SupplyCandidate>>()
      val seen = mutableSetOf<String>()
      // If a subset of categories produces fewer distinct streams than the
      // allocation, use bounded deeper pages only after the first breadth pass.
      val queue = java.util.ArrayDeque<Pair<MarketSweepRequest,Int?>>()
      val keywordRequired = marketCategories.values.flatten().map { it.id }.distinct().filter {
        prefs.getLong("marketKeywordRequiredUntilV2:$it", 0L) > System.currentTimeMillis()
      }.toMutableSet()
      val requested = mutableSetOf<Pair<MarketSweepRequest,Int>>()
      plans.forEach { queue.addLast(it to null) }
      while (queue.isNotEmpty() && supplySearches < budget) {
        if (stopRequested || haltReason.isNotBlank() || ebayQueries >= searchBudget) break
        val (planned, plannedOffset) = queue.removeFirst()
        val substituted = planned.keyword.isBlank() && planned.categoryId in keywordRequired
        val plan = if (substituted) marketKeywordFallback(planned, cursor) else planned
        val explicitOffset = if (substituted) null else plannedOffset
        val source = plan.source
        val firstOffset = pageRotation.offset("market",source,EBAY_PAGE_MAX)
        val offset = explicitOffset ?: firstOffset
        if (!requested.add(plan to offset)) continue
        if (substituted) marketKeywordSubstitutions++
        val label = "Market Sweep · ${supplySearches + 1}/$budget · ${plan.category} · ${plan.label}"
        searchMessage = label
        try {
          supplySearches++; ebayQueries++
          if (plan.keyword.isBlank()) marketOpenPages++ else marketIntentPages++
          val intent = if (plan.keyword.isBlank()) "category-only" else plan.keyword
          supplyTermsUsed[intent] = (supplyTermsUsed[intent] ?: 0) + 1
          val page = ebayRequest(label,"eBay search") {
            searchEbayPage(plan.query, EBAY_PAGE_MAX, offset, reverse = true, deliveryZip = config.deliveryZip, market = plan)
          }
          if (substituted) marketFallbackSuccess++
          if (explicitOffset == null) pageRotation.observed("market",source,EBAY_PAGE_MAX,offset,page)
          if (offset > 0) rotatedPages.add("market|${discoveryKey(source)}|$offset")
          val rows = mutableListOf<SupplyCandidate>()
          for (listing in page.listings) {
            val key = listingKey(listing)
            summaryKeys.add(key); supplySummaryKeys.add(key)
            if (!seen.add(key) || rejectRetailSupply(listing) || skipReturning(listing)) continue
            if (listing.price + 0.000001 < plan.minCents / 100.0 || listing.price - 0.000001 > plan.maxCents / 100.0) continue
            if (config.usOriginOnly && listing.originCountry.isNotBlank() && listing.originCountry != "US") continue
            val original = eligibleSupplyCandidate(listing)
            val probe = !original && marketSummaryProbe(listing)
            if (!original && !probe) continue
            if (probe) marketProbeKeys.add(key)
            if (directSupplyCandidate(listing)) directSupplyKeys.add(key)
            supplyEligibleKeys.add(key)
            rows.add(SupplyCandidate(listing,source))
          }
          groups.add(rows)
          if (page.hasMore && offset < firstOffset + 2 * EBAY_PAGE_MAX && rows.isNotEmpty())
            queue.addLast(plan to (offset + EBAY_PAGE_MAX))
        } catch (e: ScanStoppedException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          ebaySearchErrors++
          lastError = e.message.orEmpty().take(180)
          if (e is WorkerRequestException && e.throttled) haltReason = "eBay search allowance reached."
          else if (plan.keyword.isBlank() && marketKeywordRequired(e)) {
            marketCategoryBlocks++
            marketBlockedIds.add(plan.categoryId)
            keywordRequired.add(plan.categoryId)
            // Re-probe after a week; other errors never poison this cache.
            prefs.edit().putLong("marketKeywordRequiredUntilV2:${plan.categoryId}",
              System.currentTimeMillis() + 7L * DAY_MS).apply()
            // Requeue the original so it is rewritten before its next attempt.
            // One failed request still counts against the original page cap.
            queue.addFirst(plan to null)
          }
        }
      }
      if (supplySearches > 0) prefs.edit().putInt("marketSweepRotationV1",cursor % 100000 + 1).apply()
      return groups
    }

    private suspend fun discoverSupplyGroups(searchBudget: Int): List<List<SupplyCandidate>> {
      if (marketEnabled) return discoverMarketGroups(searchBudget)
      val budget = supplySearchBudget(searchBudget)
      val groups = mutableListOf<List<SupplyCandidate>>()
      val userMax = if (criteria?.useBuyingPriceRange == true) criteria.ebayPriceRange.endInclusive.toDouble() else null
      val userMin = if (criteria?.useBuyingPriceRange == true) criteria.ebayPriceRange.start.toDouble() else null
      if (userMax != null && userMax < 0.01) return emptyList()
      for ((source, suffix) in supplySearchStreams(budget)) {
        if (stopRequested || haltReason.isNotBlank() || ebayQueries >= searchBudget) break
        val keyword = "${source.keyword} $suffix".trim()
        if (excludedResearchTitle(keyword)) continue
        val label = "Hybrid · eBay-led search ${supplySearches + 1}/$budget: $keyword"
        searchMessage = label
        try {
          supplySearches++
          val intentLabel = suffix.ifBlank { "single-item" }
          supplyTermsUsed[intentLabel] = (supplyTermsUsed[intentLabel] ?: 0) + 1
          if (suffix.isBlank()) directSupplyPages++
          ebayQueries++
          if (suffix in listOf("lot", "bulk", "wholesale")) lotSearches++
          val query = source.copy(keyword = keyword)
          val pageSize = minOf(EBAY_PAGE_MAX, 50)
          val offset = pageRotation.offset("supply", query, pageSize)
          val page = ebayRequest(label, "eBay search") {
            searchEbayPage(query, pageSize, offset, reverse = true, maxPrice = userMax, deliveryZip = config.deliveryZip)
          }
          noteFamilyVisit(context, "supply", source)
          pageRotation.observed("supply", query, pageSize, offset, page)
          if (offset > 0) rotatedPages.add("supply|${discoveryKey(query)}|$offset")
          val rows = page.listings.filter { listing ->
            val key = listingKey(listing)
            summaryKeys.add(key)
            supplySummaryKeys.add(key)
            if (rejectRetailSupply(listing) || skipReturning(listing)) return@filter false
            if (userMin != null && listing.price < userMin) return@filter false
            if (userMax != null && listing.price > userMax) return@filter false
            if (!eligibleSupplyCandidate(listing, source)) return@filter false
            if (directSupplyCandidate(listing, source)) directSupplyKeys.add(key)
            supplyEligibleKeys.add(key)
            true
          }.distinctBy { listingKey(it) }
          groups.add(rows.map { SupplyCandidate(it, source) })
        } catch (e: ScanStoppedException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
          ebaySearchErrors++
          lastError = e.message.orEmpty().take(180)
          if (e is WorkerRequestException && e.throttled) haltReason = "eBay search allowance reached."
        }
      }
      return groups
    }

    private data class SupplyCatalogIndex(val bySource: Map<String, List<AmazonProduct>>,
      val byBrand: Map<String, List<AmazonProduct>>, val byBarcode: Map<String, List<AmazonProduct>>,
      val identities: Map<String, ReverseIdentity>)

    private fun supplyIndex(catalog: CatalogDiscovery): SupplyCatalogIndex {
      val products = catalog.products
      return SupplyCatalogIndex(catalog.groups.flatten().groupBy { discoveryKey(it.source) }
        .mapValues { (_, candidates) -> candidates.map { it.product }.distinctBy { it.asin } },
        products.filter { it.identityFacts.brandKey.isNotBlank() }.groupBy { it.identityFacts.brandKey },
        products.flatMap { product -> product.identifiers.map { it to product } }
          .groupBy({ it.first }, { it.second }), products.associate { it.asin to reverseIdentity(it) })
    }

    private fun rankSupplyCandidate(row: SupplyCandidate, index: SupplyCatalogIndex): SupplyCandidate? {
      val listing = row.listing
      val identity = reverseIdentity(listing)
      val units = listing.quantityEvidence.count ?:
        if (scarcitySupplyCandidate(listing) || directSupplyCandidate(listing, row.source) || marketSummaryProbe(listing)) 1 else return null
      val familyProducts = index.bySource[discoveryKey(row.source)].orEmpty()
      val inferredBrands = if (identity.brand.isBlank() && (wide != null || familyProducts.isEmpty()))
        index.byBrand.keys.filter { it in listing.identityFacts.brandPhrases }.let {
          if (wide != null) it else it.take(2)
        } else emptyList()
      val pool = (familyProducts + index.byBrand[identity.brand].orEmpty() +
        inferredBrands.flatMap { index.byBrand[it].orEmpty() } +
        listing.identifiers.flatMap { index.byBarcode[it].orEmpty() }).distinctBy { it.asin }
      val related = pool.filter { product ->
        val other = index.identities.getValue(product.asin)
        val pack = product.quantityEvidence.count ?: return@filter false
        if (pack !in 1..units || !reverseHasPhysicalPack(product) ||
            (criteria?.quantityOnly == true && pack == units)) return@filter false
        if (!reverseRelatedSummary(identity, other)) return@filter false
        if (!reverseCredibleIdentity(listing, product, identity, other)) return@filter false
        !variantConflict(listing, product, allowQuantityDifference = units > pack)
      }.sortedWith(compareByDescending<AmazonProduct> { product ->
        val other = index.identities.getValue(product.asin)
        (if (identity.identifiers.intersect(other.identifiers).isNotEmpty()) 8 else 0) +
          (if (identity.models.intersect(other.models).isNotEmpty()) 6 else 0) +
          (if (verifiedPackUnitIdentity(listing, product)) 6 else 0)
      }.thenByDescending { reverseSummaryOverlap(identity, index.identities.getValue(it.asin)) }
        .thenBy { it.quantityEvidence.count ?: Int.MAX_VALUE }).take(3)
      val titleModel = if (marketEnabled) listing.identityFacts.offered.offeredCodes.isNotEmpty()
        else listing.identityFacts.neutralCodes.isNotEmpty()
      val titleBrand = pool.any { it.identityFacts.brandKey.isNotBlank() && it.identityFacts.brandKey in listing.identityFacts.brandPhrases }
      val curatedFamily = (reverseBulkSeeds[row.source.category].orEmpty() +
        identityReverseSeeds[row.source.category].orEmpty()).any { it.term == row.source.keyword }
      val familyWords = meaningfulTitle(row.source.keyword)
      val focusedTitle = curatedFamily && familyWords.size >= 2 &&
        listing.identityFacts.words.containsAll(familyWords)
      val identified = listing.identifiers.size == 1 ||
        ((identity.brand.isNotBlank() || titleBrand || focusedTitle) &&
          (identity.models.isNotEmpty() || titleModel || listing.identityFacts.measurements.isNotEmpty()))
      // Protect a small independent-discovery lane, but don't spend detail
      // requests on a brand/category-only or generic cheap lot.
      if (related.isEmpty() && !identified && !marketSummaryProbe(listing)) return null
      return row.copy(relatedAsins = related.map { it.asin },
        evidenceScore = listingEvidence(listing, true) +
          (if (identified) 5 else 0) + (if (related.isNotEmpty()) 20 else 0) +
          (if (marketEnabled && supplySealedPackagingClaim(listing.title)) 5 else 0) +
          (if (marketEnabled && listing.identifiers.size == 1) 8 else 0) +
          (if (marketEnabled && listing.identityFacts.brandKey.isNotBlank() && listing.identityFacts.modelKeys.size == 1) 5 else 0) +
          (if (marketEnabled && titleModel && listing.identityFacts.offered.offeredCodes.size == 1) 3 else 0))
    }

    private fun rankSupply(catalog: CatalogDiscovery, groups: List<List<SupplyCandidate>>): List<SupplyCandidate> {
      val index = supplyIndex(catalog)
      val candidates = groups.map { group ->
        group.mapNotNull { if (stopRequested) null else rankSupplyCandidate(it, index) }
      }
      // Compare evidence and landed unit cost across the whole category, not
      // just the first available candidate on every price-band page.
      val rankGroups = if (marketEnabled) candidates.flatten()
        .groupBy { it.source.category }.values.toList() else candidates
      val ranked = rankGroups.map { group ->
        group.sortedWith(compareBy<SupplyCandidate> { freshDiscovery && ScanRuntime.previouslySeen(listingKey(it.listing)) }
          .thenByDescending { it.evidenceScore }
          .thenBy { discoveryUnitCost(it.listing, true) ?: Double.MAX_VALUE }
          .thenByDescending { it.listing.quantityEvidence.count ?: 0 })
      }
      val selected = linkedMapOf<String, SupplyCandidate>()
      val independentReserve = if (marketEnabled) minOf(hybridLookupCap,maxOf(1,hybridDetailCap * 2 / 3)) else maxOf(1, hybridDetailCap / 4)
      fun addDiverse(groups: List<List<SupplyCandidate>>, cap: Int) {
        for (i in 0 until (groups.maxOfOrNull { it.size } ?: 0)) {
          for (group in groups) {
            if (selected.size >= cap) return
            group.getOrNull(i)?.let { row -> selected.putIfAbsent(listingKey(row.listing), row) }
          }
        }
      }
      if (wide != null && criteria?.quantityOnly != true) addDiverse(ranked.map { group ->
        group.filter { it.relatedAsins.isNotEmpty() && directSupplyCandidate(it.listing, it.source) }
      }, minOf(3, hybridDetailCap - independentReserve))
      if (config.scarcityDiscovery) addDiverse(ranked.map { group ->
        group.filter { it.relatedAsins.isNotEmpty() && scarcitySupplyCandidate(it.listing) }
      }, minOf(hybridDetailCap - independentReserve, maxOf(1, hybridDetailCap / 5)))
      addDiverse(ranked.map { group -> group.filter { it.relatedAsins.isNotEmpty() } }, hybridDetailCap - independentReserve)
      // Independent candidates may need their own targeted catalog query.
      // Do not select more independent detail checks than the lookup allowance.
      val independentCap = minOf(hybridLookupCap, hybridDetailCap - selected.size)
      addDiverse(ranked.map { group -> group.filter { it.relatedAsins.isEmpty() } }, selected.size + independentCap)
      // Reallocate unused exploratory slots to catalog-corroborated candidates.
      addDiverse(ranked.map { group -> group.filter { it.relatedAsins.isNotEmpty() } }, hybridDetailCap)
      if (marketEnabled) {
        marketPrimarySize = selected.size
        // Keep a bounded reserve of independently supported candidates.
        // A rejected detail did not spend a catalog lookup; do not waste
        // that lookup slot. No blind fill and no increase to detail cap.
        addDiverse(ranked.map { group -> group.filter { it.relatedAsins.isEmpty() } }, hybridDetailCap)
        marketReserveSize = selected.size - marketPrimarySize
      }
      supplyRelatedSelected = selected.values.count { it.relatedAsins.isNotEmpty() }
      supplyIndependentSelected = selected.size - supplyRelatedSelected
      return selected.values.toList()
    }

    private fun saveSupplyIdentityYield() {
      val editor = discoveryPrefs(context).edit()
      for ((key, rows) in supplyIdentityObservations.groupBy { discoveryKey(it.first) }) {
        val prior = hybridFamilyEvidence(context, rows.first().first)
        editor.putFloat("hybridIdentityFreshN:$key", (prior.samples * 0.90 + rows.size).toFloat())
        editor.putFloat("hybridIdentityFreshHit:$key", (prior.reward * 0.90 + rows.count { it.second }).toFloat())
      }
      editor.apply()
    }

    private suspend fun supplyCatalog(listing: EbayListing, recoveryQuery: Boolean = false): List<AmazonProduct> {
      var neutral = stripQuantity(cleanCatalogTitle(listing.title))
        .replace(Regex("""\b(?:bulk|lots?|wholesale|multipack|packs?|counts?|new|sealed)\b""", RegexOption.IGNORE_CASE), " ")
      // A documented retail SKU (or a possible pack-count suffix) can
      // narrow a search to the wrong pack. Relax search wording only.
      val documented = verifiedCatalogPack(listing.title, listing.brand, listing.models + listing.model, listing.identifiers)
      val suffix = packSizeSuffix.matchEntire(listing.model.trim())
      if (documented != null || (suffix != null && suffix.groupValues[2].toIntOrNull() == listing.quantityEvidence.count)) {
        if (listing.model.isNotBlank())
          neutral = neutral.replace(Regex(Regex.escape(listing.model), RegexOption.IGNORE_CASE), " ")
      }
      if (documented != null) for (model in documented.models) {
        neutral = neutral.replace(Regex("""\b${Regex.escape(model)}\b""", RegexOption.IGNORE_CASE), " ")
      }
      val combined = neutral.replace(Regex("""\b([0-9]+(?:\.[0-9]+)?)\s+(mm|cm|oz|ml|g|kg|mg|lb|gb|tb)\b""",
        RegexOption.IGNORE_CASE)) { it.groupValues[1] + it.groupValues[2] }
      val words = Regex("""[A-Za-z0-9]+(?:[.\-][A-Za-z0-9]+)*""").findAll(combined)
        .map { it.value }.filter { it.lowercase(Locale.US) !in titleNoise &&
          it.lowercase(Locale.US) !in reverseQueryFiller }.toList()
      val variants = words.filter { it.lowercase(Locale.US) in reverseColorWords ||
        it.lowercase(Locale.US) in reverseVariantWords || measurementTokens(it).isNotEmpty() }
        .distinctBy { it.lowercase(Locale.US) }.take(4)
      val variantKeys = variants.map { it.lowercase(Locale.US) }.toSet()
      val brand = listing.brand.takeIf { knownValue(it).isNotBlank() && !containsPhrase(neutral, it) }
      val focusModel = listing.model.trim().takeIf { wide != null && documented == null &&
        suffix == null && listing.identityFacts.brandKey.isNotBlank() && listing.identityFacts.modelKeys.size == 1 &&
        listing.identityFacts.normalizedModel.isNotBlank() && (it.length in 3..32) &&
        !excludedResearchTitle(it) }
      // Search precise model early even when it would otherwise fall beyond
      // the first seven words. Actual matching still sees complete titles.
      val content = retailContentsEvidence(listing.title, listing.size)
        ?.takeIf { !it.conflict && it.inside != null }?.inside?.let { "$it count" }
      val keyword = (listOfNotNull(if (focusModel != null) listing.brand else brand, focusModel) +
        words.filterNot { it.lowercase(Locale.US) in variantKeys }.take(7) + variants + listOfNotNull(content))
        .distinctBy { it.lowercase(Locale.US) }.joinToString(" ").take(140)
      if (keyword.isBlank() || excludedResearchTitle(keyword)) return emptyList()
      val exactPath = listing.identifiers.singleOrNull()?.takeIf {
        !recoveryQuery && (directSupplyCandidate(listing) || (marketEnabled && confirmedSupplyLot(listing)))
      }?.let { identifierPath(it) }
      val offeredModel = if (marketEnabled && focusModel != null &&
        modelValue(focusModel) in listing.identityFacts.offered.offeredCodes.map { modelValue(it) }.toSet())
        focusModel else null
      val modelKeyword = if (marketEnabled && !recoveryQuery && exactPath == null && offeredModel != null)
        "${listing.brand} $offeredModel" else null
      val query = modelKeyword ?: keyword
      val encoded = URLEncoder.encode(query, "UTF-8")
      val path = exactPath ?: "amazon-search?q=$encoded&details=1&limit=20"
      val cacheKey = if (marketEnabled) path else exactPath ?: keyword.lowercase(Locale.US)
      supplyCatalogCache[cacheKey]?.let { supplyCacheHits++; return it }
      if (supplyCatalogLookups >= hybridLookupCap || stopRequested || haltReason.isNotBlank()) return emptyList()
      val label = "${if (marketEnabled) "Market Sweep" else "Hybrid"} · Amazon lookup ${supplyCatalogLookups + 1}/$hybridLookupCap: ${if (exactPath != null) "exact barcode" else query}"
      searchMessage = label
      return try {
        supplyCatalogLookups++
        if (marketEnabled) {
          if (exactPath != null) marketBarcodeLookups++
          if (modelKeyword != null) marketModelLookups++
          if (recoveryQuery) marketRecoveryLookups++
        }
        val products = catalogLookup(path, label, supply = true)
        products.filter { reverseCatalogRejection(it, criteria) == null }
          .distinctBy { it.asin }.also { supplyCatalogCache[cacheKey] = it }
      } catch (e: ScanStoppedException) { throw e }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        catalogErrors++
        lastError = e.message.orEmpty().take(180)
        if (e is WorkerRequestException && e.throttled) haltReason = "Amazon catalog request allowance reached."
        emptyList()
      }
    }

    private suspend fun supplyMatches(listing: EbayListing, index: CatalogMatchIndex): List<Match> {
      var compared = 0
      val matches = localWork("supply matching") {
        val candidates = index.candidates(listing)
        compared = candidates.size
        (listOfNotNull(findConfidentMatch(listing, candidates)) + findQuantityMatches(listing, candidates))
          .distinctBy { it.product.asin }
      }
      recordIndexSearch(index, compared)
      return matches
    }

    // The initial Amazon pricing lane runs concurrently. Reorder a queued
    // listing only when its identified ASIN now has a live fee/offer quote
    // and the confirmed summary quantities and landed cost support the
    // existing profit filters. Do not fabricate a value for unpriced rows.
    private fun marketSummaryProfitRoom(row: SupplyCandidate): Double? {
      val listing = row.listing
      if (listing.shipping == null || listing.importCost == null || !listing.quantityEvidence.textConfirmed)
        return null
      return row.relatedAsins.mapNotNull { asin ->
        val target = marketReadyTargets[asin] ?: return@mapNotNull null
        val estimate = reverseSummaryEconomics(listing,target,config.quantityMode)
        if (!estimate.certainQuantity || estimate.sales <= 0 ||
            (criteria?.quantityOnly == true && !reverseIsBulkPlan(estimate)) ||
            !reversePromisingIdentity(listing,target,config.quantityMode,estimate,
              reverseIdentity(listing),reverseIdentity(target.product))) return@mapNotNull null
        minOf(estimate.net - target.economics.requiredProfitPerPack,
          (estimate.cash - target.economics.requiredLotProfit) / estimate.sales).takeIf { it >= 0.0 }
      }.maxOrNull()
    }

    private suspend fun verifySupply(products: List<AmazonProduct>, rows: List<SupplyCandidate>): List<VerifiedSupply> {
      val result = mutableListOf<VerifiedSupply>()
      var known = products.distinctBy { it.asin }
      var index = localWork("index build") { CatalogMatchIndex(known) }
      val pending = rows.withIndex().toMutableList()
      while (pending.isNotEmpty()) {
        if (stopRequested || haltReason.isNotBlank() || checked >= limit ||
            (marketEnabled && supplyCheckedKeys.size >= hybridDetailCap)) break
        val priority = if (marketEnabled && marketReadyTargets.isNotEmpty())
          pending.withIndex().mapNotNull { (i, entry) ->
            marketSummaryProfitRoom(entry.value)?.let { i to it }
          }.maxByOrNull { it.second }?.first ?: 0 else 0
        if (priority > 0) marketValuePromotions++
        val (rowIndex,row) = pending.removeAt(priority)
        if (marketEnabled && row.relatedAsins.isEmpty() && supplyCatalogLookups >= hybridLookupCap) continue
        val key = listingKey(row.listing)
        if (!checkedKeys.add(key)) continue
        if (marketEnabled && rowIndex >= marketPrimarySize) marketReserveUsed++
        val sourceKey = "${if (marketEnabled) "market" else "hybrid"}|${discoveryKey(row.source)}"
        val verified = verifyEbayCandidate(row.listing, row.source, sourceKey, if (marketEnabled) "Market Sweep supply" else "Hybrid supply")
        supplyCheckedKeys.add(key)
        val detailProbe = verified != null && !eligibleSupplyCandidate(verified, row.source) &&
          marketDetailedLookupProbe(verified)
        if (detailProbe) marketDetailedProbes++
        if (verified == null || (!eligibleSupplyCandidate(verified, row.source) && !detailProbe)) {
          if (verified != null) {
            supplyIdentityObservations.add(row.source to false)
            identityRejected++
            diagnostics.count(diagnostics.terminal, "supply lot count/identity not confirmed")
            learned.add(ScanCandidate(verified, row.source.category, sourceKey))
          }
          continue
        }
        val listing = verified
        learned.add(ScanCandidate(listing, row.source.category, sourceKey))
        // Search the shared initial catalog and all already-read lookup results.
        var matches = supplyMatches(listing, index)
        // A strong unpriced match is useful: reserve follow-up pricing instead
        // of spending another catalog query to find the same product again.
        if (matches.any { it.confidence != MatchConfidence.LOW }) supplyCatalogReuse++
        else {
          val additional = supplyCatalog(listing)
          if (additional.isNotEmpty()) {
            known = (known + additional).distinctBy { it.asin }
            index = localWork("index build") { CatalogMatchIndex(known) }
            matches = supplyMatches(listing, index)
          }
          // If an exact barcode/model query did not establish the match,
          // try the complete product keyword once. Keep a reserve of at
          // least half the lookup budget for other independent listings.
          if (marketEnabled && supplyCatalogLookups < maxOf(1,hybridLookupCap / 2) &&
              matches.none { it.confidence != MatchConfidence.LOW } &&
              (listing.identifiers.size == 1 || (listing.identityFacts.brandKey.isNotBlank() &&
                listing.identityFacts.modelKeys.size == 1))) {
            val recovered = supplyCatalog(listing, recoveryQuery = true)
            if (recovered.isNotEmpty()) {
              known = (known + recovered).distinctBy { it.asin }
              index = localWork("index build") { CatalogMatchIndex(known) }
              matches = supplyMatches(listing, index)
            }
          }
        }
        val strong = matches.any { it.confidence != MatchConfidence.LOW }
        supplyIdentityObservations.add(row.source to strong)
        if (strong) supplyIdentityHits++
        if (!strong && supplyExamples.size < 3)
          supplyExamples.add("${listing.title.take(108)} [${if (matches.isEmpty()) "no catalog match" else "low confidence"}]")
        result.add(VerifiedSupply(listing, row.source, key, matches))
      }
      return result
    }

    private suspend fun publishScarcityLead(listing: EbayListing, source: DiscoveryQuery, match: Match,
      pricing: AmazonPriceResult): Boolean {
      if (!config.scarcityDiscovery || criteria?.showNoOffer != true || !pricing.noCurrentOffer ||
          match.confidence == MatchConfidence.LOW) return false
      val shipping = listing.shipping ?: return false
      val imports = listing.importCost ?: return false
      val key = listingKey(listing) + "|" + match.product.asin
      if (key in scarcityKeys || eligibility.cached(match.product.asin).blocked) return false
      val prior = historyCache[match.product.asin] ?: withContext(Dispatchers.IO) {
        runCatching { priceStore.prior(match.product.asin, config.retainHistoryDays) }.getOrDefault(emptyList())
      }.also { historyCache[match.product.asin] = it }
      val deal = ScannerDeal(listing, match.product, pricing, listing.price + shipping + imports,
        0.0, 0.0, 0.0, 0.0, config.feeRate, 0.0, 0.0, source.category,
        "Scarcity research · ${match.reason} · no current New offer returned",
        match.confidence, match.quantityPlan, prior, EstimateBasis.UNPRICED, HistoryPeriod.D90,
        config.extraCosts, config.fbaExtra, config.fbmExtra, config.autoReferralFees, config.feeRate,
        sourceAtScan = sourceFor(match.product.asin, listing), sellerEligibility = eligibility.cached(match.product.asin))
      val filters = criteria ?: return false
      if (selectResults(listOf(deal), filters).isEmpty()) return false
      scarcityKeys.add(key)
      scannerResults = scannerResults + deal
      ScanRuntime.checkpoint(context)
      return true
    }

    private suspend fun researchNoOffers(prepared: PreparedReverseScan) {
      val pageCap = minOf(20, maxOf(2, prepared.searchBudget / 12))
      val detailCap = minOf(24, maxOf(2, limit / 12))
      val userMax = if (criteria?.useBuyingPriceRange == true) criteria.ebayPriceRange.endInclusive.toDouble() else null
      val userMin = if (criteria?.useBuyingPriceRange == true) criteria.ebayPriceRange.start.toDouble() else null
      if (userMax != null && userMax < 0.01) return
      var details = 0
      val eligible = scarcityNoOffers.values.filter { (target, _) ->
        reverseBarcode(target.product) != null || reverseModelQuery(target.product) != null
      }.sortedByDescending { (target, _) -> if (reverseBarcode(target.product) != null) 1 else 0 }
      for ((target, pricing) in eligible) {
        if (stopRequested || scarcityPages >= pageCap || ebayQueries >= prepared.searchBudget ||
            details >= detailCap || checked >= limit) break
        val product = target.product
        val barcode = reverseBarcode(product)
        val keyword = reverseModelQuery(product) ?: product.title.take(100)
        try {
          val label = "Scarcity · unavailable Amazon ASIN ${product.asin}"
          searchMessage = label
          scarcityPages++; ebayQueries++
          val page = ebayRequest(label, "eBay search") {
            searchEbayPage(target.source.copy(keyword = keyword), 30, 0, reverse = true,
              gtin = barcode, maxPrice = userMax, deliveryZip = config.deliveryZip)
          }
          page.listings.forEach { summaryKeys.add(listingKey(it)) }
          val summaries = page.listings.filter { listing ->
            listingKey(listing) !in checkedKeys && !rejectRetailSupply(listing) && !skipReturning(listing) &&
              listingEvidence(listing, true) >= 0 &&
              (userMin == null || listing.price >= userMin) && (userMax == null || listing.price <= userMax) &&
              (listing.identifiers.intersect(product.identifiers.toSet()).isNotEmpty() ||
                findConfidentMatch(listing, listOf(product))?.confidence?.let { it != MatchConfidence.LOW } == true ||
                (config.quantityMode && findQuantityMatches(listing, listOf(product)).any { it.confidence != MatchConfidence.LOW }))
          }.sortedBy { it.price + (it.shipping ?: 0.0) }.take(2)
          for (summary in summaries) {
            if (details >= detailCap || checked >= limit || stopRequested) break
            val key = listingKey(summary)
            if (!checkedKeys.add(key)) continue
            details++
            val listing = verifyEbayCandidate(summary, target.source, "scarcity|${discoveryKey(target.source)}", "Scarcity") ?: continue
            val matches = (listOfNotNull(findConfidentMatch(listing, listOf(product))) +
              if (config.quantityMode) findQuantityMatches(listing, listOf(product)) else emptyList()).distinctBy { it.product.asin }
            for (match in matches) publishScarcityLead(listing, target.source, match, pricing)
          }
        } catch (e: ScanStoppedException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { ebaySearchErrors++; lastError = e.message.orEmpty().take(180) }
      }
    }

    private fun noteDetailedIdentity(listing: EbayListing, matches: List<Match>) {
      if (!listing.detailed) return
      val key = listingKey(listing)
      for (match in matches) {
        if (explicitProductVariantReason(listing, match.product) != null ||
            accessoryHostConflict(listing, match.product) ||
            manufacturerIdentityConflict(listing, match.product) ||
            CloudIntelligence.rejects(match.product.asin, listing)) continue
        detailedIdentityAsins.add(match.product.asin)
        fun strength(tier: MatchConfidence) = when (tier) {
          MatchConfidence.HIGH -> 3
          MatchConfidence.MEDIUM -> 2
          MatchConfidence.LOW -> 1
        }
        val previous = identityTierByListing[key]
        if (previous == null || strength(match.confidence) > strength(previous))
          identityTierByListing[key] = match.confidence
      }
    }

    private suspend fun evaluateSupply(prepared: PreparedReverseScan, rows: List<VerifiedSupply>) {
      val targets = prepared.targets.associateBy { it.product.asin }
      for (row in rows) {
        if (stopRequested) break
        val listing = row.listing
        val key = row.key
        val matches = row.matches
        noteDetailedIdentity(listing, matches)
        for (match in matches) {
          scarcityNoOffers[match.product.asin]?.second?.let { publishScarcityLead(listing, row.source, match, it) }
        }
        val priced = matches.filter { it.product.asin in targets }
        val unsampled = matches.filter { it.product.asin !in prepared.sampledAsins }
        if (priced.isEmpty()) {
          identityRejected++
          diagnostics.count(diagnostics.terminal, if (matches.isEmpty()) "no identity match" else "only unpriced catalog match")
          if (unsampled.isNotEmpty())
            deferredUnpriced.add(ReverseUnpricedCheck(listing, row.source, key, unsampled, ""))
        } else {
          val evaluation = evaluateReverseListing(listing, row.source, key, priced, targets)
          if (!evaluation.qualifies && unsampled.any { it.confidence != MatchConfidence.LOW })
            deferredUnpriced.add(ReverseUnpricedCheck(listing, row.source, key,
              unsampled.filter { it.confidence != MatchConfidence.LOW }, "", evaluation))
        }
      }
    }

    private suspend fun verifyEbayCandidate(summary: EbayListing, source: DiscoveryQuery,
      sourceKey: String, stage: String): EbayListing? {
      val key = listingKey(summary)
      if (rejectRetailSupply(summary) || skipReturning(summary)) return null
      if (ScanRuntime.rejectionReason(summary) != null) {
        diagnostics.count(diagnostics.terminal, "missing component or remembered incomplete listing")
        checked++; scannedCount = checked
        return null
      }
      searchMessage = "$stage · verifying ${checked + 1}/$candidateCount: ${summary.title}"
      val listing = try { ebayRequest("Verifying eBay listing ${checked + 1}", "eBay detail") { fetchEbayDetails(summary, config.deliveryZip) } }
      catch (e: ScanStoppedException) { throw e }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        if (unavailableEbayListing(e)) {
          staleListings++
          diagnostics.count(diagnostics.terminal, "unavailable")
        } else {
          ebayDetailErrors++
          diagnostics.count(diagnostics.terminal, "detail request failed")
        }
        lastError = e.message.orEmpty().take(180)
        if (e is WorkerRequestException && e.throttled) haltReason = "eBay detail allowance reached."
        checked++
        scannedCount = checked
        return null
      }
      checked++
      scannedCount = checked
      verifiedListingKeys.add(key)
      if (reverseUnconfirmedCount(summary) && !listing.quantityEvidence.conflict &&
          listing.quantityEvidence.textConfirmed && (listing.quantityEvidence.count ?: 0) > 1)
        diagnostics.recoveredDetailCounts.add(key)
      if (listing.sellerDetail.sellerDescriptionPresent) diagnostics.sellerDescriptionDetails.add(key)
      if (!listing.quantityEvidence.conflict && (listing.quantityEvidence.count ?: 0) > 1 &&
          listing.sellerDetail.statedLotCount == listing.quantityEvidence.count)
        diagnostics.sellerCorroboratedLots.add(key)
      rejectionMemory?.rememberDetail(summary, listing)
      val unsuitableDetail = when {
        rejectRetailSupply(listing) -> listing.retailDisqualification
        hardComponentReason(listing.componentEvidence) != null -> hardComponentReason(listing.componentEvidence)
        listing.restricted -> "restricted product"
        listing.choiceListing -> "ambiguous variation"
        listing.alternativeListing || alternativeListing(listing.title, listing.brand) -> "alternative product"
        !isFactoryNew(listing) -> "not factory-new"
        listing.currency != "USD" -> "non-USD"
        listing.identifiers.size > 1 -> "multiple barcodes"
        explicitSaleCountConflict(listing) -> "conflicting sale quantity"
        knownMixedOrUncertainLot(listing) -> "mixed lot or conflicting quantity"
        else -> null
      }
      if (unsuitableDetail != null) {
        diagnostics.count(diagnostics.terminal, unsuitableDetail)
        identityRejected++
        learned.add(ScanCandidate(listing, source.category, sourceKey))
        return null
      }
      val shipping = listing.shipping
      if (shipping == null) {
        if (listing.deliveryUnavailable) pickupOnly++ else unknownShipping++
        diagnostics.count(diagnostics.terminal, if (listing.deliveryUnavailable) "pickup only" else "shipping unknown")
        learned.add(ScanCandidate(listing, source.category, sourceKey))
        return null
      }
      if (config.usOriginOnly && listing.originCountry != "US") {
        originSkipped++; diagnostics.count(diagnostics.terminal, "non-US or unknown origin"); return null
      }
      if (listing.importCost == null) {
        unknownImports++; diagnostics.count(diagnostics.terminal, "import costs unknown"); return null
      }
      if (summary.shipping == null) recoveredShipping++
      return listing
    }

    private fun hybridFollowUpOrder(targets: List<ReverseTarget>, quantities: Map<String, Int>,
      direct: Map<String, Int>): List<ReverseTarget> {
      fun hits(t: ReverseTarget): Int = (quantities[t.product.asin] ?: 0) + (direct[t.product.asin] ?: 0)
      val productive = targets.filter { hits(it) > 0 }.sortedByDescending { hits(it) }
      val exploring = targets.filter { hits(it) == 0 }.sortedByDescending { reverseHasPhysicalPack(it.product) }
      val result = mutableListOf<ReverseTarget>()
      for (i in 0 until maxOf(productive.size, exploring.size)) {
        productive.getOrNull(i)?.let { result.add(it) }
        exploring.getOrNull(i)?.let { result.add(it) }
      }
      return result
    }

    private suspend fun discoverValueFirstPages(pool: ReverseSearchPool, targets: List<ReverseTarget>) {
      val used = mutableSetOf<String>()
      fun direct(target: ReverseTarget) = valueFirstCeiling(target.economics, 1, pool.userMax)
      fun bulk(target: ReverseTarget) = valueFirstCeiling(target.economics, VALUE_FIRST_BULK_PROBE_PACKS, pool.userMax)
      fun directAllowed(target: ReverseTarget) = !pool.quantityOnly && valueFirstAffordable(direct(target), pool.userMin)
      fun bulkAllowed(target: ReverseTarget) = config.quantityMode && reverseHasPhysicalPack(target.product) &&
        valueFirstAffordable(bulk(target), pool.userMin)
      suspend fun search(target: ReverseTarget, code: String?, term: String, maximum: Double, lot: Boolean) {
        if (stopRequested || haltReason.isNotBlank() || ebayQueries >= pool.searchBudget ||
            !valueFirstAffordable(maximum, pool.userMin) || (code == null && term.isBlank())) return
        val identity = "${target.product.asin}|$code|$term|$maximum"
        if (!used.add(identity)) return
        val label = "Value-First · ${if (lot) "lot" else if (code != null) "barcode" else "model"} · ${target.product.title.take(65)}"
        searchMessage = label
        val before = ebayQueries
        valuePromising += discoverPage(pool, target, label, term, code, maximum, lot,
          fixedPageSize = EBAY_PAGE_MAX, exactIdentityQuery = true)
        val requests = ebayQueries - before
        if (lot) valueBulkPages += requests
        else if (code != null) valueBarcodePages += requests
        else valueModelPages += requests
      }
      // Every target gets one affordable exact-ID query before additional
      // calls. Bulk caps assume a five-pack probe solely for search discovery;
      // actual full-lot economics and package evidence are never inferred.
      for (pass in 0..2) {
        for (target in targets) {
          if (stopRequested || haltReason.isNotBlank() || ebayQueries >= pool.searchBudget) return
          val barcode = reverseBarcode(target.product)
          val model = reverseModelQuery(target.product)
          when (pass) {
            0 -> if (directAllowed(target)) {
              if (barcode != null) search(target, barcode, "", direct(target), false)
              else if (model != null) search(target, null, model, direct(target), false)
            } else if (bulkAllowed(target)) {
              if (model != null) search(target, null, "$model lot", bulk(target), true)
              else if (barcode != null) search(target, barcode, "", bulk(target), true)
            }
            1 -> if (directAllowed(target) && bulkAllowed(target)) {
              if (model != null) search(target, null, "$model lot", bulk(target), true)
              else if (barcode != null && bulk(target) > direct(target)) search(target, barcode, "", bulk(target), true)
            } else if (directAllowed(target) && barcode != null && model != null) {
              search(target, null, model, direct(target), false)
            } else if (bulkAllowed(target) && barcode != null && model != null) {
              search(target, barcode, "", bulk(target), true)
            }
            2 -> if (directAllowed(target) && barcode != null && model != null)
              search(target, null, model, direct(target), false)
          }
        }
      }
      // Use spare pages only for proven promising/credible exact-ID results.
      for (probe in pool.deeperPages.values.sortedByDescending { it.hits }.distinctBy { it.target.product.asin }.take(8)) {
        if (stopRequested || haltReason.isNotBlank() || ebayQueries >= pool.searchBudget) break
        deeperSearches++
        val before = ebayQueries
        valuePromising += discoverPage(pool, probe.target, probe.label, probe.term, probe.code,
          probe.max, probe.bulk, offset = probe.nextOffset, fixedPageSize = probe.pageSize, exactIdentityQuery = true)
        val requests = ebayQueries - before
        if (probe.bulk) valueBulkPages += requests else if (probe.code != null) valueBarcodePages += requests else valueModelPages += requests
      }
    }

    private suspend fun discoverCandidates(prepared: PreparedReverseScan): List<ReverseCheck> {
      val searchBudget = prepared.searchBudget
      val sampledAsins = prepared.sampledAsins
      val targets = prepared.targets
      val products = prepared.products
      val unsampledPacksByBrand: Map<String, List<AmazonProduct>> = if (config.automatic && config.adaptiveDiscovery && config.quantityMode)
        products.filter { it.asin !in sampledAsins && reverseHasPhysicalPack(it) && it.identityFacts.brandKey.isNotBlank() }
          .groupBy { it.identityFacts.brandKey } else emptyMap()
      // Search first, then spend detail calls on the highest-potential unique
      // listings across families, not a fixed number of weak results per ASIN.
      val userMax = if (criteria != null && criteria.useBuyingPriceRange) criteria.ebayPriceRange.endInclusive.toDouble() else null
      val userMin = if (criteria != null && criteria.useBuyingPriceRange) criteria.ebayPriceRange.start.toDouble() else null
      val searchCache = mutableMapOf<String, EbaySearchPage>()
      val identities = targets.associate { it.product.asin to reverseIdentity(it.product) }
      val queued = linkedMapOf<String, ReverseCheck>()
      val quantityOnly = config.quantityMode && criteria?.quantityOnly == true
      val orderedTargets = if (valueEnabled) targets else if (config.adaptiveDiscovery && config.automatic) targets.sortedWith(
        compareBy<ReverseTarget> { freshDiscovery && it.product.asin in recentAsins && it.product.asin !in cloudChosen }
          .thenByDescending {
          // Room per retail pack is a screening clue only. Use it within a
          // bounded score so expensive products do not crowd out smaller lots.
          reverseCatalogPriority(it.product) + minOf(8.0, it.economics.ceilingPerPack / 5.0) +
            (if (config.scarcityDiscovery && it.pricing.offerCount in 1..2) 7.0 else 0.0) +
            (if (it.product.asin in cloudChosen) 12.0 else 0.0) +
            (if (config.quantityMode && reverseHasPhysicalPack(it.product)) 3.0 else 0.0) -
            (if (it.product.asin in recentAsins) 8.0 else 0.0)
        }) else targets
      // Give each priced target a primary search as the budget permits before
      // spending the remaining calls on secondary discovery.
      // Interleave lot-first, pack-first and ordinary variant-first searches
      // even when the minimum lot profit is zero. Each target gets a primary
      // search before any secondary requests consume the fixed search budget.
      val bulkOrder = orderedTargets.filter { reverseHasPhysicalPack(it.product) }
        .mapIndexed { index, target -> target.product.asin to index }.toMap()
      val quantityHitsByAsin = mutableMapOf<String, Int>()
      val pool = ReverseSearchPool(searchBudget, targets, unsampledPacksByBrand, userMin, userMax,
        searchCache, identities, queued, quantityOnly, quantityHitsByAsin)
      val directHitsByAsin = pool.directHitsByAsin
      val lotSearched = mutableSetOf<String>()
      val exactSearched = mutableSetOf<String>()
      val broadSearched = mutableSetOf<String>()
      val packSearched = mutableSetOf<String>()
      val bulkSearched = mutableSetOf<String>()
      val fallbackSearched = mutableSetOf<String>()
      if (valueEnabled) discoverValueFirstPages(pool, orderedTargets) else for (pass in 0..5) {
        if (wide != null && pass == 1 && !stopRequested && haltReason.isBlank()) {
          val probes = pool.deeperPages.values.sortedByDescending { it.hits }.distinctBy { it.target.product.asin }
            .take(minOf(wide.additionalPages, (searchBudget - ebayQueries).coerceAtLeast(0)))
          for (probe in probes) {
            if (stopRequested || haltReason.isNotBlank() || ebayQueries >= searchBudget) break
            deeperSearches++
            val label = "Hybrid wide · additional profitable-candidate page: ${probe.target.product.title.take(65)}"
            searchMessage = label
            deeperPromising += discoverPage(pool, probe.target, label, probe.term, probe.code,
              probe.max, probe.bulk, offset = probe.nextOffset, fixedPageSize = probe.pageSize)
          }
        }
        if (wide != null && pass == 1 && !stopRequested && haltReason.isBlank()) {
          val laneCap = minOf((searchBudget - ebayQueries).coerceAtLeast(0) / 2,
            maxOf(8, searchBudget / 6))
          val eligible = orderedTargets.filter { target ->
            val product = target.product
            product.asin !in exactSearched &&
              (reverseBarcode(product) != null || reverseModelQuery(product) != null)
          }
          val ranked = eligible.sortedWith(compareBy<ReverseTarget> { it.product.asin in recentAsins }
            .thenByDescending { !quantityOnly && reverseBarcode(it.product) != null }
            .thenByDescending { it.economics.ceilingPerPack })
          val families = ranked.groupBy { discoveryKey(it.candidate.source) }.values.toList()
          val identityTargets = mutableListOf<ReverseTarget>()
          for (depth in 0 until (families.maxOfOrNull { it.size } ?: 0))
            for (family in families) family.getOrNull(depth)?.let { identityTargets.add(it) }
          val seenQueries = mutableSetOf<String>()
          for (target in identityTargets) {
            if (stopRequested || haltReason.isNotBlank() || ebayQueries >= searchBudget ||
                identityLaneSearches >= laneCap) break
            if (identityLaneSearches >= minOf(6, laneCap) && identityLanePromising == 0 &&
                identityLaneRecoveryHits == 0) {
              identityLaneReallocated = (laneCap - identityLaneSearches).coerceAtLeast(0)
              break
            }
            val product = target.product
            val ceiling = minOf(target.economics.fullLotCeiling(1, 1.0), userMax ?: 1000000.0, 1000000.0)
            val barcode = reverseBarcode(product).takeIf { !quantityOnly && ceiling >= 0.01 }
            val model = reverseModelQuery(product)
            val bulk = barcode == null && model != null && config.quantityMode &&
              reverseHasPhysicalPack(product) && (quantityOnly || ceiling < 0.01)
            if (barcode == null && model == null) continue
            if (!bulk && (quantityOnly || ceiling < 0.01)) continue
            val queryTerm = if (barcode != null) "" else model.orEmpty()
            val max = if (bulk) userMax else ceiling
            val laneKey = "${barcode.orEmpty()}|$queryTerm|$max|$bulk|${target.candidate.source.categoryId}"
            if (!seenQueries.add(laneKey)) continue
            val label = "$scanDirection · exact identity: ${product.title.take(70)}"
            searchMessage = label
            val before = ebayQueries
            val recoveredBefore = queued.values.count { it.recoveryEligible || it.exactIdentityRecovery || it.secondaryIdentityRecovery }
            val hits = discoverPage(pool, target, label, queryTerm, barcode, max, bulk,
              fixedPageSize = EBAY_PAGE_MAX, exactIdentityQuery = true)
            identityLaneSearches += ebayQueries - before
            if (barcode != null) identityLaneBarcodeSearches += ebayQueries - before
            else identityLaneModelSearches += ebayQueries - before
            identityLanePromising += hits
            identityLaneRecoveryHits += (queued.values.count {
              it.recoveryEligible || it.exactIdentityRecovery || it.secondaryIdentityRecovery
            } - recoveredBefore).coerceAtLeast(0)
            if (barcode != null) exactSearched.add(product.asin)
          }
          // If exact ID underperforms, try a distinct, price-capped single
          // retail-sale query. A live low offer count is only a priority clue,
          // not proof of low competition or sales. Remaining budget is still
          // available for normal variant/lot discovery.
          if (!quantityOnly && identityLaneReallocated > 0) {
            val cap = minOf(identityLaneReallocated, (searchBudget - ebayQueries).coerceAtLeast(0))
            val directTargets = orderedTargets.filter {
              it.economics.fullLotCeiling(1, 1.0) >= 0.01 &&
                (pool.directHitsByAsin[it.product.asin] ?: 0) == 0
            }.sortedWith(compareByDescending<ReverseTarget> {
              config.scarcityDiscovery && it.pricing.offerCount in 1..3
            }.thenByDescending { it.economics.fullLotCeiling(1, 1.0) })
              .distinctBy { discoveryKey(it.candidate.source) }
            for (target in directTargets) {
              if (stopRequested || haltReason.isNotBlank() || ebayQueries >= searchBudget ||
                  directValueSearches >= cap) break
              val term = reversePrimaryVariant(target.product)
              val ceiling = minOf(target.economics.fullLotCeiling(1, 1.0), userMax ?: 1000000.0, 1000000.0)
              if (term.isBlank() || ceiling < 0.01) continue
              val label = "$scanDirection · price-capped single-pack discovery: ${target.product.title.take(65)}"
              searchMessage = label
              val before = ebayQueries
              val hits = discoverPage(pool, target, label, term, null, ceiling, false,
                fixedPageSize = EBAY_PAGE_MAX)
              directValueSearches += ebayQueries - before
              directValueHits += hits
            }
          }
        }
        // First round reaches diverse ASINs. Hybrid later alternates credible
        // hit-producing families with unexplored variants.
        val evidenceTargets = if (config.cloudOnly && config.adaptiveDiscovery && pass >= 3)
          queued.values.filter { it.promising || it.recoveryEligible || it.needsBulkDetail ||
            it.exactIdentityRecovery || it.unpricedAlternative != null }
            .map { it.comparisonTarget.asin }.toSet() else emptySet()
        val passTargets = if (config.cloudOnly && config.adaptiveDiscovery && pass >= 3)
          orderedTargets.sortedByDescending { it.product.asin in evidenceTargets }
        else if (hybridEnabled && pass > 0)
          hybridFollowUpOrder(orderedTargets, quantityHitsByAsin, directHitsByAsin)
        else if (config.quantityMode && (pass > 0 || (config.automatic && config.adaptiveDiscovery))) orderedTargets.sortedWith(
          compareByDescending<ReverseTarget> { reverseHasPhysicalPack(it.product) }
            .thenBy { (quantityHitsByAsin[it.product.asin] ?: 0) > 0 }) else orderedTargets
        for ((index, target) in passTargets.withIndex()) {
          if (stopRequested || haltReason.isNotBlank() || ebayQueries >= searchBudget) break
          val product = target.product
          val source = target.candidate.source
          val keyword = reverseKeyword(product)
          val shortKeyword = reverseKeyword(product, shorter = true)
          val variantKeyword = reverseBulkKeyword(product)
          val barcode = reverseBarcode(product)
          val directCeiling = minOf(target.economics.fullLotCeiling(1, 1.0), userMax ?: 1000000.0, 1000000.0)
          val label = if (wide != null) "$scanDirection · search ${minOf(ebayQueries + 1, searchBudget)}/$searchBudget · ${product.title.take(70)}"
            else "Amazon-first · eBay target ${index + 1}/${orderedTargets.size}: ${product.title.take(80)}"
          searchMessage = label
          // A first pass covers different ASINs without a compulsory "lot"
          // word. Later passes add focused bulk wording and exact-ID searches;
          // a shorter fallback avoids losing a valid lot to over-specific text.
          val broad = shortKeyword.ifBlank { keyword }
          val variant = if (wide != null) reversePrimaryVariant(product) else variantKeyword.ifBlank { broad }
          val familyTerm = if (retailFamilyMode) (source.keyword.takeIf { it.isNotBlank() } ?: variant) else variant
          val knownPack = reverseHasPhysicalPack(product)
          val bulkEligible = config.quantityMode && knownPack && variant.isNotBlank()
          val asin = product.asin
          if (pass == 0 && !bulkEligible) {
            val reason = when {
              quantityOnly -> "quantity-only mode requires a confirmed Amazon pack"
              directCeiling < 0.01 -> if (config.quantityMode && !knownPack)
                "Amazon physical pack unknown; single-pack buying ceiling below \$0.01"
              else "single-pack buying ceiling below \$0.01; no bulk search available under current settings"
              barcode == null && variant.isBlank() -> "no usable eBay search identity"
              else -> null
            }
            if (reason != null) searchBlockedTargets[asin] = reason
          }
          // Skip only the final two redundant follow-up rounds on already
          // searched targets with no credible candidate. Keep four rounds
          // available even when no target yields evidence.
          if (bulkEligible && config.cloudOnly && config.adaptiveDiscovery &&
              pass >= 4 && asin in researchedTargets && asin !in evidenceTargets) {
            adaptiveFollowUpsSkipped++
            continue
          }
          if (bulkEligible && retailFamilyMode) {
            when (pass) {
              0 -> if (lotSearched.add(asin)) {
                bulkFocusedSearches++
                discoverPage(pool, target, label, "$familyTerm lot", null, userMax, true)
              }
              1 -> if (broadSearched.add(asin))
                discoverPage(pool, target, label, familyTerm, null, userMax, true)
              2 -> if (!quantityOnly && barcode != null && directCeiling >= 0.01 && exactSearched.add(asin))
                discoverPage(pool, target, label, "", barcode, directCeiling, false)
                else if (bulkSearched.add(asin))
                  discoverPage(pool, target, label, "$familyTerm bulk", null, userMax, true)
              3, 4 -> {
                // Alternate wording by family so both wholesale and clearance
                // get a first chance even if late low-yield rounds are pruned.
                // Siblings use the same wording and can reuse the same page.
                val wholesaleFirst = Math.floorMod(familyTerm.lowercase(Locale.US).hashCode(), 2) == 0
                val wholesale = if (pass == 3) wholesaleFirst else !wholesaleFirst
                val before = ebayQueries
                val term = if (wholesale) "$familyTerm wholesale" else "$familyTerm clearance"
                discoverPage(pool, target, label, term, null, userMax, true)
                if (wholesale) retailFamilyWholesaleSearches += ebayQueries - before
                else retailFamilyClearanceSearches += ebayQueries - before
              }
              5 -> if (packSearched.add(asin)) discoverPage(pool, target, label, "$variant pack", null, userMax, true)
            }
          } else if (bulkEligible) {
            val focusSlot = bulkOrder[asin] ?: 2
            val autoBulk = config.automatic && config.adaptiveDiscovery
            val focus = if (wide != null) wideBulkFocus(product) else reverseInitialBulkFocus(focusSlot, autoBulk)
            val leadWithLot = focus == ReverseBulkFocus.LOT
            val leadWithPack = focus == ReverseBulkFocus.PACK
            when (pass) {
              0 -> if (leadWithLot && lotSearched.add(asin)) {
                bulkFocusedSearches++
                discoverPage(pool, target, label, "$variant lot", null, userMax, true)
              } else if (leadWithPack && packSearched.add(asin)) {
                packFirstSearches++
                discoverPage(pool, target, label, "$variant pack", null, userMax, true)
              } else if (broadSearched.add(asin)) discoverPage(pool, target, label, variant, null, userMax, true)
              1 -> if ((leadWithLot || leadWithPack) && broadSearched.add(asin)) discoverPage(pool, target, label, variant, null, userMax, true)
                else if (autoBulk && (quantityHitsByAsin[asin] ?: 0) == 0 && lotSearched.add(asin))
                  discoverPage(pool, target, label, "$variant lot", null, userMax, true)
                else if ((quantityHitsByAsin[asin] ?: 0) == 0 && broad.isNotBlank() && broad != variant &&
                  fallbackSearched.add(asin)) discoverPage(pool, target, label, broad, null, userMax, true)
                else if (lotSearched.add(asin)) discoverPage(pool, target, label, "$variant lot", null, userMax, true)
              2 -> if (identityLaneReallocated == 0 && !quantityOnly && barcode != null &&
                  directCeiling >= 0.01 && exactSearched.add(asin))
                discoverPage(pool, target, label, "", barcode, directCeiling, false)
                else if (bulkSearched.add(asin)) discoverPage(pool, target, label, "$variant bulk", null, userMax, true)
              3 -> if (lotSearched.add(asin)) discoverPage(pool, target, label, "$variant lot", null, userMax, true)
                else if (bulkSearched.add(asin)) discoverPage(pool, target, label, "$variant bulk", null, userMax, true)
              4 -> if (bulkSearched.add(asin)) discoverPage(pool, target, label, "$variant bulk", null, userMax, true)
                else if (broad.isNotBlank() && broad != variant && fallbackSearched.add(asin))
                  discoverPage(pool, target, label, broad, null, userMax, true)
                else if (packSearched.add(asin)) discoverPage(pool, target, label, "$variant pack", null, userMax, true)
              5 -> if (packSearched.add(asin)) discoverPage(pool, target, label, "$variant pack", null, userMax, true)
            }
          } else if (!quantityOnly) {
            // Without a confirmed physical Amazon pack we cannot validate a
            // split against this ASIN. Use direct search (and its safe ceiling).
            if (pass == 0) {
              val hits = if (barcode != null && exactSearched.add(asin))
                discoverPage(pool, target, label, "", barcode, directCeiling, false)
              else discoverPage(pool, target, label, variant, null, directCeiling, false)
              if (wide == null) directHitsByAsin[asin] = hits
            } else if (pass == 1 && (directHitsByAsin[asin] ?: 0) == 0 && fallbackSearched.add(asin)) {
              discoverPage(pool, target, label, broad, null, directCeiling, false)
            }
          }
        }
      }
      prefetchedPages.clear()
      searchedTargetCount = researchedTargets.size
      if (config.automatic && benchmarkAsin in researchedTargets) pilotBenchmark = "sampled, priced and eBay searched"
      val rows = prioritizedReverseChecks(queued.values, (limit - checked).coerceAtLeast(0),
        config.automatic, config.quantityMode,
        if (freshDiscovery) ScanRuntime.knownAtScanStart.keys + recentReverseListings.keys else emptySet(), config.cloudOnly || valueEnabled)
      queuedSummaryCount = queued.size
      promisingQueued = queued.values.count { it.promising }
      promisingSelected = rows.count { it.promising }
      exploratorySelected = rows.size - promisingSelected
      recoverySelected = rows.count { !it.promising && (it.needsBulkDetail || it.recoveryEligible) }
      exactRecoverySelected = rows.count { it.exactIdentityRecovery }
      secondaryRecoverySelected = rows.count { it.secondaryIdentityRecovery }
      alternateSelected = rows.count { it.unpricedAlternative != null }
      promisingQuantitySummaries = queued.values.count { it.promising && it.quantityCandidate }
      uncertainBulkQueued = queued.values.count { it.needsBulkDetail }
      // The larger-lot diagnostics are based on the originating target and
      // can overlap across searches. Break down unique listings at the final
      // queue stage without claiming a raw lot count proves profitability.
      val larger = diagnostics.summaryLargerLots
      val largerQueued = larger.count { it in queued }
      val largerSelected = rows.count { listingKey(it.listing) in larger }
      val largerPromising = larger.count { queued[it]?.let { row -> row.promising && row.quantityCandidate } == true }
      val largerPriceSkipped = larger.count { it !in queued && it in economicSkippedKeys && it !in diagnostics.incompatiblePackSkipped }
      val largerPackSkipped = larger.count { it !in queued && it in diagnostics.incompatiblePackSkipped }
      val largerRoleSkipped = larger.count { it !in queued && it !in economicSkippedKeys && it in diagnostics.accessoryHostSkipped }
      val largerOther = (larger.size - largerQueued - largerPriceSkipped - largerPackSkipped - largerRoleSkipped).coerceAtLeast(0)
      largerLotFunnel = "Larger-lot funnel: ${larger.size} observed, $largerQueued queued ($largerPromising promising bulk), " +
        "$largerSelected selected; $largerPriceSkipped price-pruned, $largerPackSkipped incompatible-pack, " +
        "$largerRoleSkipped accessory conflict, $largerOther other exclusions. "
      candidateCount = checked + rows.size
      return rows
    }

    private suspend fun discoverPage(pool: ReverseSearchPool, target: ReverseTarget,
      label: String, term: String, code: String?, max: Double?, bulk: Boolean,
      offset: Int = 0, fixedPageSize: Int? = null, exactIdentityQuery: Boolean = false): Int {
      val product = target.product
      val source = target.candidate.source
      val searchBudget = pool.searchBudget
      val unsampledPacksByBrand = pool.unsampledPacksByBrand
      val userMin = pool.userMin
      val userMax = pool.userMax
      val searchCache = pool.searchCache
      val identities = pool.identities
      val queued = pool.queued
      val quantityOnly = pool.quantityOnly
      val quantityHitsByAsin = pool.quantityHitsByAsin
      if (stopRequested || haltReason.isNotBlank() || (code == null && term.isBlank()) ||
          (max != null && max < 0.01) || excludedResearchTitle(term)) return 0
      val query = DiscoveryQuery(term, source.category, if (code != null || exactIdentityQuery) null else source.categoryId)
      val pageSize = fixedPageSize ?: if (wide != null && code == null) EBAY_PAGE_MAX
        else if (config.automatic && config.adaptiveDiscovery && bulk)
          minOf(EBAY_PAGE_MAX, if (limit >= 100) 50 else 30) else DISCOVERY_PAGE_SIZE
      val rotate = bulk && code == null && !exactIdentityQuery
      val actualOffset = if (offset == 0 && rotate) pageRotation.offset("reverse", query, pageSize) else offset
      val cacheKey = reversePageKey(query, code, term, max, pageSize, actualOffset)
      return try {
        val early = prefetchedPages.remove(cacheKey)
        if (early != null) {
          prefetchedReused++
          if (searchCache.size >= 64) searchCache.remove(searchCache.keys.first())
          searchCache[cacheKey] = early
        }
        val cached = searchCache[cacheKey]
        val page = if (cached != null) { reusedSearches++; cached } else {
          if (ebayQueries >= searchBudget) return 0
          ebayQueries++
          if (code != null) exactSearches++
          if (bulk) lotSearches++
          ebayRequest(label, "eBay search") { searchEbayPage(query, pageSize, actualOffset,
            reverse = true, gtin = code, maxPrice = max, deliveryZip = config.deliveryZip) }.also {
            // Bound raw page retention in wide scans. Queued evidence and
            // checked/summary keys remain intact; a re-request still consumes
            // the same search budget and provider pacing.
            if ((wide != null || valueEnabled) && searchCache.size >= 64) searchCache.remove(searchCache.keys.first())
            searchCache[cacheKey] = it
          }
        }
        if (rotate && offset == 0) {
          pageRotation.observed("reverse", query, pageSize, actualOffset, page)
          if (actualOffset > 0) rotatedPages.add(cacheKey)
        }
        if (offset > 0) {
          val primaryOffset = pageRotation.offset("reverse", query, pageSize)
          val firstKey = cacheKey.substringBeforeLast("|") + "|$primaryOffset"
          if (searchCache[firstKey]?.fingerprint == page.fingerprint) return 0
        }
        researchedTargets.add(product.asin)
        processedAsins.add(product.asin)
        val (promising, recoveryHits) = localWork("reverse screening") {
          var pagePromising = 0
          var pageRecovery = 0
          for (listing in page.listings) {
            if (stopRequested) break
            val key = listingKey(listing)
            summaryKeys.add(key)
            if (key in checkedKeys) continue // already verified by supply-led discovery
            if (rejectRetailSupply(listing) || skipReturning(listing)) continue
            if (config.quantityMode) {
              val units = listing.quantityEvidence.count
              val pack = product.quantityEvidence.count
              if (listing.quantityEvidence.conflict) diagnostics.summaryCountConflicts.add(key)
              else if (reverseUnconfirmedCount(listing)) {
                diagnostics.summaryUnknownCounts.add(key)
                if (reversePossibleBulkHint(listing)) diagnostics.summaryCountHints.add(key)
              }
              else if (pack != null && units != null && units > pack && product.explicitPhysicalPackCount() == pack)
                diagnostics.summaryLargerLots.add(key)
            }
            if (explicitSaleCountConflict(listing)) {
              diagnostics.quantityConflictSkipped.add(key)
              if (skippedKeys.add(key)) skippedSummary++
              continue
            }
            if (explicitAftermarketWording.containsMatchIn(listing.title)) {
              diagnostics.manufacturerSkipped.add(key)
              if (skippedKeys.add(key)) skippedSummary++
              continue
            }
            if (listingEvidence(listing, config.quantityMode) < 0 ||
                (userMin != null && listing.price < userMin) ||
                (userMax != null && listing.price > userMax)) {
              if (skippedKeys.add(key)) skippedSummary++
              continue
            }
            // A lot found for a 1-pack can be profitable on a 2-pack or another
            // priced variant. Test related targets before pruning by cost.
            val identity = reverseIdentity(listing)
            val related = pool.targetIndex.candidates(identity, product.asin).filter { other ->
              val compared = identities.getValue(other.product.asin)
              val brandConflict = identity.brand.isNotBlank() && compared.brand.isNotBlank() &&
                identity.brand != compared.brand
              !brandConflict && (other.product.asin == product.asin || reverseRelatedSummary(identity, compared))
            }
            if (related.isEmpty()) {
              if (skippedKeys.add(key)) skippedSummary++
              continue
            }
            val compatibleManufacturers = related.filterNot { manufacturerIdentityConflict(listing, it.product) }
            if (compatibleManufacturers.isEmpty()) {
              diagnostics.manufacturerSkipped.add(key)
              if (skippedKeys.add(key)) skippedSummary++
              continue
            }
            diagnostics.manufacturerSkipped.remove(key)
            val allowedPairs = compatibleManufacturers.filterNot { CloudIntelligence.rejects(it.product.asin, listing) }
            if (allowedPairs.isEmpty()) {
              diagnostics.manualFeedbackSkipped.add(key)
              continue
            }
            diagnostics.manualFeedbackSkipped.remove(key)
            val compatibleForms = allowedPairs.filterNot {
              productFormConflict(listing.identityFacts, it.product.identityFacts) != null
            }
            if (compatibleForms.isEmpty()) {
              if (key !in diagnostics.formCompatibleSeen) diagnostics.formConflictSkipped.add(key)
              val incompatible = allowedPairs.first().product
              productFormConflict(listing.identityFacts, incompatible.identityFacts)?.let {
                diagnostics.detailExample(listing, incompatible, it)
              }
              continue
            }
            diagnostics.formCompatibleSeen.add(key)
            diagnostics.formConflictSkipped.remove(key)
            val compatibleRoles = compatibleForms.filterNot { accessoryHostConflict(listing, it.product) ||
              functionalComponentConflict(listing.componentEvidence, it.product.title) != null }
            if (compatibleRoles.isEmpty()) {
              if (key !in queued && key !in economicSkippedKeys) diagnostics.accessoryHostSkipped.add(key)
              continue
            }
            diagnostics.accessoryHostSkipped.remove(key)
            val estimates = compatibleRoles.associate { it.product.asin to reverseSummaryEconomics(listing, it, config.quantityMode) }
            fun estimateFor(other: ReverseTarget) = estimates.getValue(other.product.asin)
            val plausible = compatibleRoles.filterNot { reverseClearlyImpossible(listing, it, config.quantityMode, estimateFor(it)) }
            if (plausible.isEmpty()) {
              if (key !in queued) {
                val brand = identity.brand.ifBlank {
                  product.identityFacts.brandKey.takeIf { (product.identityFacts.brandKey.isNotBlank() && product.identityFacts.brandKey in listing.identityFacts.brandPhrases) }.orEmpty()
                }
                val alternative = unsampledPacksByBrand[brand]?.let {
                  reverseUnpricedBulkAlternative(listing, it, identity)
                }
                if (alternative != null) {
                  val score = 10.0 + listingEvidence(listing, true) +
                    20.0 * reverseSummaryOverlap(identity, reverseIdentity(alternative))
                  queued[key] = ReverseCheck(listing, target, score, false, false,
                    unpricedAlternative = alternative)
                  economicSkippedKeys.remove(key)
                  diagnostics.incompatiblePackSkipped.remove(key)
                  diagnostics.summaryLargerLots.add(key)
                  pageRecovery++
                } else {
                  economicSkippedKeys.add(key)
                  if (compatibleRoles.all { estimateFor(it).sales == 0 })
                    diagnostics.incompatiblePackSkipped.add(key)
                  else diagnostics.incompatiblePackSkipped.remove(key)
                }
              }
              continue
            }
            economicSkippedKeys.remove(key)
            diagnostics.incompatiblePackSkipped.remove(key)
            val economicCandidates = plausible.filter { other ->
              val estimate = estimateFor(other)
              estimate.room > 0.0 && estimate.net + 0.000001 >= other.economics.requiredProfitPerPack &&
                estimate.cash + 0.000001 >= other.economics.requiredLotProfit &&
                !reverseSummaryVariantMismatch(listing, other.product) &&
                (!primaryModelConflict(listing, other.product) ||
                  (config.quantityMode && verifiedPackUnitIdentity(listing, other.product))) &&
                reverseRelatedSummary(identity, identities.getValue(other.product.asin)) &&
                (!quantityOnly || estimate.sales > 1 || estimate.allocation < 1.0)
            }
            val viable = if (config.automatic && config.adaptiveDiscovery) economicCandidates.filter { other ->
              reversePromisingIdentity(listing, other, config.quantityMode,
                estimateFor(other), identity,
                identities.getValue(other.product.asin))
            } else economicCandidates
            if (economicCandidates.isNotEmpty() && viable.isEmpty() && queued[key]?.promising != true)
              diagnostics.weakPromisingIdentity.add(key)
            else if (viable.isNotEmpty()) diagnostics.weakPromisingIdentity.remove(key)
            val isPromising = viable.isNotEmpty()
            for (other in viable) {
              val estimate = estimateFor(other)
              if ((estimate.sales > 1 || estimate.allocation < 1.0) &&
                  pool.quantityHitKeys.add("${other.product.asin}|$key"))
                quantityHitsByAsin[other.product.asin] = (quantityHitsByAsin[other.product.asin] ?: 0) + 1
              else if (wide != null && !reverseIsBulkPlan(estimate) && pool.directHitKeys.add("${other.product.asin}|$key"))
                pool.directHitsByAsin[other.product.asin] = (pool.directHitsByAsin[other.product.asin] ?: 0) + 1
            }
            val bulkViable = if (config.automatic && config.adaptiveDiscovery && config.quantityMode)
              viable.filter { reverseIsBulkPlan(estimateFor(it)) } else emptyList()
            val uncertainBulk = if (config.automatic && config.adaptiveDiscovery && config.quantityMode)
              plausible.filter { reverseNeedsBulkDetail(listing, it, identity, identities.getValue(it.product.asin)) }
              else emptyList()
            val recoveryTargets = if (config.automatic && config.adaptiveDiscovery && !isPromising)
              plausible.filter { reverseRecoverableDetail(listing, it, config.quantityMode, quantityOnly,
                identity, identities.getValue(it.product.asin), estimateFor(it)) } else emptyList()
            val identityRecovery = if ((wide != null || config.cloudOnly || valueEnabled) && !isPromising && recoveryTargets.isEmpty() &&
                uncertainBulk.isEmpty() && !listing.quantityEvidence.conflict &&
                !knownMixedOrUncertainLot(listing))
              economicCandidates.filter { other ->
                val b = identities.getValue(other.product.asin)
                val barcode = identity.identifiers.size == 1 &&
                  identity.identifiers.intersect(b.identifiers).isNotEmpty()
                val confirmedBulk = (config.cloudOnly || valueEnabled) && config.quantityMode &&
                  listing.quantityEvidence.textConfirmed && reverseHasPhysicalPack(other.product) &&
                  reverseIsBulkPlan(estimateFor(other)) && !explicitSaleCountConflict(listing)
                val modelAgreement = identity.models.intersect(b.models).isNotEmpty()
                val unitEvidence = confirmedBulk && verifiedPackUnitIdentity(listing, other.product)
                val independentlyCorroborated = confirmedBulk && modelAgreement &&
                  reverseCredibleIdentity(listing, other.product, identity, b)
                (barcode || unitEvidence || independentlyCorroborated) &&
                  !manufacturerIdentityConflict(listing, other.product) &&
                  !accessoryHostConflict(listing, other.product) &&
                  functionalComponentConflict(listing.componentEvidence, other.product.title) == null &&
                  (!primaryModelConflict(listing, other.product) || unitEvidence) &&
                  !variantConflict(listing, other.product, allowQuantityDifference = reverseIsBulkPlan(estimateFor(other))) &&
                  (identity.brand.isBlank() || b.brand.isBlank() || identity.brand == b.brand)
              } else emptyList()
            val secondaryRecovery = if (wide != null && !config.cloudOnly && config.automatic &&
                config.adaptiveDiscovery && !isPromising && uncertainBulk.isEmpty() &&
                recoveryTargets.isEmpty() && identityRecovery.isEmpty())
              economicCandidates.filter { other -> reverseSecondaryIdentityRecovery(listing, other,
                identity, identities.getValue(other.product.asin), estimateFor(other)) } else emptyList()
            if (wide != null && !isPromising && uncertainBulk.isEmpty() && recoveryTargets.isEmpty() &&
                identityRecovery.isEmpty() && secondaryRecovery.isEmpty()) {
              val brand = identity.brand.ifBlank {
                product.identityFacts.brandKey.takeIf { it.isNotBlank() && it in listing.identityFacts.brandPhrases }.orEmpty()
              }
              val alternative = unsampledPacksByBrand[brand]?.let {
                reverseUnpricedBulkAlternative(listing, it, identity)
              }
              if (alternative != null) {
                val score = 10.0 + listingEvidence(listing, true) +
                  20.0 * reverseSummaryOverlap(identity, reverseIdentity(alternative))
                val row = ReverseCheck(listing, target, score, false, false, unpricedAlternative = alternative)
                val old = queued[key]
                if (old == null || row.selectionPriority > old.selectionPriority ||
                    (row.selectionPriority == old.selectionPriority && row.score > old.score)) queued[key] = row
                diagnostics.summaryLargerLots.add(key)
                if (old == null || old.selectionPriority < row.selectionPriority) pageRecovery++
                continue
              }
            }
            val targetPool = bulkViable.ifEmpty { viable.ifEmpty {
              uncertainBulk.ifEmpty { recoveryTargets.ifEmpty { identityRecovery.ifEmpty { secondaryRecovery.ifEmpty { plausible } } } }
            } }
            val scoredTargets = targetPool.map { other ->
              other to reverseSummaryScore(listing, other, config.quantityMode, identity,
                identities.getValue(other.product.asin), estimateFor(other))
            }
            val best = scoredTargets.maxByOrNull { it.second } ?: continue
            val bestTarget = best.first
            val estimate = estimateFor(bestTarget)
            val needsBulkDetail = bestTarget in uncertainBulk
            val recoveryEligible = bestTarget in recoveryTargets
            val exactRecovery = bestTarget in identityRecovery
            val score = best.second +
              (if (needsBulkDetail) 12.0 else 0.0)
            if (score <= -1000.0) continue
            val quantityCandidate = config.quantityMode && reverseIsBulkPlan(estimate)
            val old = queued[key]
            val row = ReverseCheck(listing, bestTarget, score, isPromising, quantityCandidate,
              needsBulkDetail, recoveryEligible, exactIdentityRecovery = exactRecovery,
              secondaryIdentityRecovery = bestTarget in secondaryRecovery)
            if (old == null || row.selectionPriority > old.selectionPriority ||
                (row.selectionPriority == old.selectionPriority && row.score > old.score))
              queued[key] = row
            if (isPromising) pagePromising++
            else if (recoveryEligible && !needsBulkDetail && (old == null || !old.recoveryEligible)) pageRecovery++
          }
          pagePromising to pageRecovery
        }
        candidateCount = minOf(limit, checked + queued.size)
        if (((wide != null && bulk && code == null && !exactIdentityQuery) || (valueEnabled && exactIdentityQuery)) && offset == 0 && page.hasMore &&
            (promising > 0 || recoveryHits >= 2))
          pool.deeperPages.putIfAbsent(cacheKey, ReversePageProbe(target, label, term, code, max, bulk,
            pageSize, promising * 100 + recoveryHits, actualOffset + pageSize))
        promising
      } catch (e: ScanStoppedException) { throw e }
      catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        ebaySearchErrors++
        lastError = e.message.orEmpty().take(180)
        if (e is WorkerRequestException && e.throttled) haltReason = "eBay search allowance reached."
        0
      }
    }

    // Reuse the very same fee/identity and full-lot checks for both pricing phases.
    private suspend fun evaluateReverseListing(listing: EbayListing, source: DiscoveryQuery,
      key: String, matches: List<Match>, pricedTargets: Map<String, ReverseTarget>): ReverseListingEvaluation {
      val shipping = listing.shipping ?: return ReverseListingEvaluation("shipping unknown", 0)
      val imports = listing.importCost ?: return ReverseListingEvaluation("import costs unknown", 0)
      matchedKeys.add(key)
      var profitableMatch = false
      var approvalRequiredMatch = false
      var reviewOnlyMatch = false
      var eligibilityBlockedMatch = false
      var positiveMatch = false
      for (match in matches) {
        if (functionalComponentConflict(listing.componentEvidence, match.product.title) != null ||
            productFormConflict(listing.identityFacts, match.product.identityFacts) != null ||
            refrigeratorModelConflict(listing.title, match.product.title) ||
            retailContentsConflict(listing.title, match.product.title, listing.size, match.product.size) ||
            (match.quantityPlan != null && retailPlanConflict(listing.title, match.product.title, match.quantityPlan.ebayUnits, match.quantityPlan.amazonUnits, listing.size, match.product.size))) continue
        val matchedTarget = pricedTargets[match.product.asin] ?: continue
        val price = matchedTarget.pricing
        val offer = price.lowestOffer ?: continue
        val prior = historyCache[match.product.asin] ?: withContext(Dispatchers.IO) {
          try {
            // Respect the existing history opt-in; no new records when disabled.
            if (config.recordHistory) priceStore.recordSnapshot(match.product.asin, price, match.product, config.retainHistoryDays)
            priceStore.prior(match.product.asin, config.retainHistoryDays)
          } catch (e: Exception) {
            historyWarning = "Local pricing history unavailable: ${e.javaClass.simpleName}"
            emptyList()
          }
        }.also { historyCache[match.product.asin] = it }
        var deal = ScannerDeal(listing, match.product, price, listing.price + shipping + imports,
          0.0, 0.0, 0.0, 0.0, config.feeRate, 0.0, 0.0, source.category,
          "${if (key in supplyCheckedKeys) "Hybrid supply" else scanDirection} · ${match.reason}", match.confidence, match.quantityPlan, prior,
          EstimateBasis.UNPRICED, HistoryPeriod.D90, config.extraCosts,
          config.fbaExtra, config.fbmExtra, config.autoReferralFees, config.feeRate,
          sourceAtScan = sourceFor(match.product.asin, listing), sellerEligibility = eligibility.cached(match.product.asin))
          .atPrice(offer.totalPrice, EstimateBasis.CURRENT, offer.fulfillment)
        if (deal.quantityPlan != null && (deal.profitPerSale <= 0.0 || deal.cashSurplus <= 0.0))
          diagnostics.example(listing, match.product,
            "quantity matched; net/pack ${money(deal.profitPerSale)}, full-lot cash ${money(deal.cashSurplus)}")
        // Positive allocated profit alone can hide a losing full lot.
        // Preserve both checks and the selected minimum net/margin criteria.
        val targetProfit = matchedTarget.economics.requiredProfitPerPack
        if (deal.profitPerSale > 0.0 && deal.cashSurplus > 0.0) {
          positiveMatch = true
          if (!eligibility.unavailable && eligibility.cached(match.product.asin).currentStatus == "unknown")
            searchMessage = "Checking Amazon selling eligibility · ${match.product.asin}"
          val evidence = eligibility.checkPositive(match.product.asin) { stopRequested }
          deal = deal.copy(sellerEligibility = evidence)
          if (evidence.blocked) eligibilityBlockedMatch = true
          else if (deal.profitPerSale + 0.000001 >= targetProfit &&
              deal.cashSurplus + 0.000001 >= matchedTarget.economics.requiredLotProfit) {
            if (!deal.eligibleConfidence) reviewOnlyMatch = true
            else if (evidence.approvalRequired) approvalRequiredMatch = true
            else profitableMatch = true
            scannerResults = scannerResults + deal
            ScanRuntime.checkpoint(context)
          }
        }
        // Keep the identity/price evidence even if this account may not sell the ASIN.
        matchedRows.add(deal)
      }
      val evaluation = when {
        profitableMatch -> ReverseListingEvaluation("passes scan-start profit (medium/high, listing restrictions clear)", 3)
        approvalRequiredMatch -> ReverseListingEvaluation("passes scan-start profit (medium/high, Amazon approval required)", 3)
        reviewOnlyMatch -> ReverseListingEvaluation("review only (low identity or unknown eligibility)", 2)
        eligibilityBlockedMatch -> ReverseListingEvaluation("positive comparison, Amazon listing outright restricted", 1)
        positiveMatch -> ReverseListingEvaluation("positive below requested profit filters", 1)
        else -> ReverseListingEvaluation("matched, no positive full-lot profit", 0)
      }
      diagnostics.count(diagnostics.terminal, evaluation.outcome)
      return evaluation
    }

    private suspend fun verifyListings(prepared: PreparedReverseScan, rows: List<ReverseCheck>) {
      val index = localWork("index build") { CatalogMatchIndex(prepared.products) }
      val targetByAsin = prepared.targets.associateBy { it.product.asin }
      val sampledAsins = prepared.sampledAsins
      for (row in rows) {
          if (stopRequested || haltReason.isNotBlank() || checked >= limit) break
          val summary = row.listing
          val source = row.target.candidate.source
          val key = listingKey(summary)
          if (!checkedKeys.add(key)) continue
          diagnostics.checkedTargetAsins.add(row.comparisonTarget.asin)
          if (row.quantityCandidate) checkedQuantityCandidates++
          if (row.needsBulkDetail) {
            uncertainBulkChecked++
            if (!row.promising) exploratoryUnknownChecked++
          }
          val listing = verifyEbayCandidate(summary, source, "reverse|${discoveryKey(source)}", scanDirection) ?: continue
          // Include all eligible catalog candidates in identity validation, even
          // unpriced alternatives. Only targets with valid price and fee quotes
          // may become opportunities; unsampled candidates can be deferred.
          val targetProduct = row.comparisonTarget
          var regularReason = ""
          var quantityReason = ""
          var compared = 0
          val (regular, quantities) = localWork("reverse matching") {
            val candidates = index.candidates(listing, targetProduct.asin)
            compared = candidates.size
            val direct = listOfNotNull(findConfidentMatch(listing, candidates) { product, reason ->
              if (product.asin == targetProduct.asin) regularReason = reason
            })
            val bulk = if (config.quantityMode) findQuantityMatches(listing, candidates) { product, reason ->
              if (product.asin == targetProduct.asin) quantityReason = reason
            } else emptyList()
            direct to bulk
          }
          recordIndexSearch(index, compared)
          if (config.quantityMode) {
            val units = listing.quantityEvidence.count
            val pack = targetProduct.quantityEvidence.count
            val quantityOutcome = when {
              (listing.identityFacts.kind != null) || componentPackageRisk(targetProduct.title) ->
                "retail package contents not sellable pack units"
              units == null -> "eBay count unknown"
              units < 2 -> "no multi-unit lot"
              pack == null || targetProduct.explicitPhysicalPackCount() != pack -> "Amazon physical pack unknown"
              units <= pack -> "eBay lot not larger than Amazon pack"
              quantities.any { it.product.asin == targetProduct.asin } -> "valid quantity plan"
              quantityReason.isNotBlank() -> quantityReason
              else -> "not selected as a quantity match"
            }
            diagnostics.count(diagnostics.quantityReasons, quantityOutcome)
            if (units != null && pack != null && units > pack && quantityOutcome != "valid quantity plan")
              diagnostics.example(listing, targetProduct, quantityOutcome)
          }
          diagnostics.modelExample(listing, targetProduct, regularReason)
          diagnostics.modelExample(listing, targetProduct, quantityReason)
          val allMatches = (regular + quantities).distinctBy { it.product.asin }
          noteDetailedIdentity(listing, allMatches)
          for (match in allMatches) {
            scarcityNoOffers[match.product.asin]?.second?.let { publishScarcityLead(listing, source, match, it) }
          }
          val matches = allMatches.filter { it.product.asin in targetByAsin }
          if (matches.isEmpty()) {
            identityRejected++
            diagnostics.count(diagnostics.terminal, if (allMatches.isEmpty()) "no identity match" else "only unpriced catalog match")
            if (regularReason.isNotBlank()) diagnostics.count(diagnostics.regularReasons, regularReason)
            diagnostics.detailExample(listing, targetProduct, quantityReason)
            diagnostics.detailExample(listing, targetProduct, regularReason)
            // No retries of ASINs already sampled (no offer, failed quote,
            // unprofitable price, etc.). Queue only previously unrequested
            // identity matches from safe and fully checked eBay listings.
            if (config.automatic && config.adaptiveDiscovery) {
              val unsampledMatches = allMatches.filter { it.product.asin !in sampledAsins }
              if (unsampledMatches.isNotEmpty())
                deferredUnpriced.add(ReverseUnpricedCheck(listing, source, key, unsampledMatches, regularReason))
            }
            learned.add(ScanCandidate(listing, source.category, "reverse|${discoveryKey(source)}"))
            continue
          }
          val evaluation = evaluateReverseListing(listing, source, key, matches, targetByAsin)
          // A priced but unprofitable comparison must not suppress a strong
          // never-priced alternative for the same listing.
          if (!evaluation.qualifies && config.automatic && config.adaptiveDiscovery) {
            val unsampledMatches = allMatches.filter {
              it.product.asin !in sampledAsins && it.confidence != MatchConfidence.LOW
            }
            if (unsampledMatches.isNotEmpty())
              deferredUnpriced.add(ReverseUnpricedCheck(listing, source, key, unsampledMatches,
                regularReason, evaluation))
          }
          learned.add(ScanCandidate(listing, source.category, "reverse|${discoveryKey(source)}"))
      }

    }

    private suspend fun followUpPricing() {
      // Larger scales may price several batches of already identity-matched
      // alternatives. Never refetch a listing or price more than 20 ASINs per
      // request. Merge replies before evaluating each deferred listing once.
      if (!stopRequested && haltReason.isBlank() && pricingNotice.isBlank() && deferredUnpriced.isNotEmpty()) {
        val followUpPlanned = reverseFollowUpProducts(deferredUnpriced, followUpCap)
        eligibility.prime(followUpPlanned.map { it.asin }) { stopRequested }
        val candidates = followUpPlanned.filterNot { eligibility.excludeBeforePricing(it.asin) }
        val label = "Amazon-first · follow-up pricing (${candidates.size} ASINs)"
        if (candidates.isNotEmpty()) {
          pricingStage = true
          searchMessage = label
          try {
            val followUpTargets = mutableMapOf<String, ReverseTarget>()
            for ((index, group) in candidates.chunked(20).withIndex()) {
              if (stopRequested || haltReason.isNotBlank() || pricingNotice.isNotBlank()) break
              val batchLabel = "$label · batch ${index + 1}"
              searchMessage = batchLabel
              followUpAsins += group.size
              try {
                val batch = quotePrices(group.map { it.asin }, batchLabel)
                val quotes = quoteFees(batch.prices, batchLabel, primaryOnly = hybridEnabled)
                for (product in group) {
                  val asin = product.asin
                  val price = quotes[asin.uppercase(Locale.US)]
                  if (price == null) {
                    pricingErrors++
                    lastError = batch.errors[asin] ?: batch.unassignedError.ifBlank { "No follow-up pricing response for $asin" }
                    continue
                  }
                  val offer = price.lowestOffer
                  if (offer == null) {
                    followUpWithoutOffer++
                    if (config.scarcityDiscovery && price.noCurrentOffer) {
                      for (check in deferredUnpriced) {
                        for (match in check.matches.filter { it.product.asin == asin })
                          publishScarcityLead(check.listing, check.source, match, price)
                      }
                    }
                    processedAsins.add(asin)
                    continue
                  }
                  if (price.fbaFeeAt(offer.totalPrice) == null) {
                    unavailableFees++
                    continue
                  }
                  val economics = reverseEconomics(product, price, config)
                  if (economics == null) {
                    followUpWithoutRoom++
                    processedAsins.add(asin)
                    continue
                  }
                  // The source is used only for metadata; each listing retains
                  // its own original discovery category when evaluated below.
                  val source = deferredUnpriced.first { check -> check.matches.any { it.product.asin == asin } }.source
                  followUpTargets[asin] = ReverseTarget(ReverseCatalogCandidate(product, source), price, economics)
                  if (CloudIntelligence.connected) {
                    val ceiling = economics.fullLotCeiling(1, 1.0)
                    cloudEconomics[asin] = if (ceiling.isFinite() && ceiling > 0.0)
                      kotlin.math.floor(ceiling * 100.0).toLong().coerceIn(0L, 100000000L) else null
                  }
                  processedAsins.add(asin)
                }
                if (batch.throttled) pricingNotice = "Amazon follow-up batch throttled; only valid returned prices were used."
              } catch (e: ScanStoppedException) { throw e }
              catch (e: CancellationException) { throw e }
              catch (e: Exception) {
                pricingErrors += group.size
                lastError = e.message.orEmpty().take(180)
                if (e is WorkerRequestException && e.throttled)
                  pricingNotice = "Amazon follow-up pricing allowance reached; initial scan results retained."
              }
            }
            followUpUsable = followUpTargets.size
            if (benchmarkAsin in followUpTargets) pilotBenchmark = "not initially sampled; usable follow-up price"
            for (check in deferredUnpriced) {
              if (stopRequested) throw ScanStoppedException()
              val matches = check.matches.filter { it.product.asin in followUpTargets }
              if (matches.isEmpty()) continue
              val evaluation = evaluateReverseListing(check.listing, check.source, check.key, matches, followUpTargets)
              followUpRecovered++
              if (evaluation.qualifies) followUpQualified++
              // Preserve one terminal outcome per checked listing: replace
              // the provisional outcome or keep the better priced outcome.
              fun decrement(map: MutableMap<String, Int>, reason: String) {
                val count = map[reason] ?: return
                if (count <= 1) map.remove(reason) else map[reason] = count - 1
              }
              val previous = check.previousOutcome
              if (previous == null) {
                identityRejected--
                decrement(diagnostics.terminal, "only unpriced catalog match")
                if (check.regularReason.isNotBlank()) decrement(diagnostics.regularReasons, check.regularReason)
              } else if (evaluation.priority > previous.priority) {
                decrement(diagnostics.terminal, previous.outcome)
              } else {
                decrement(diagnostics.terminal, evaluation.outcome)
              }
            }
          } catch (e: ScanStoppedException) { throw e }
          catch (e: CancellationException) { throw e }
          catch (e: Exception) {
            pricingErrors += candidates.size
            lastError = e.message.orEmpty().take(180)
            if (e is WorkerRequestException && e.throttled)
              pricingNotice = "Amazon follow-up pricing allowance reached; initial scan results retained."
          } finally { pricingStage = false }
        }
      }
    }

    private suspend fun enrichResultFees() {
      if (stopRequested || haltReason.isNotBlank() || pricingNotice.isNotBlank() || scannerResults.isEmpty()) return
      val prices = scannerResults.associate { it.amazon.asin to it.pricing }
      val label = "Hybrid · completing fee scenarios for ${prices.size} result ASINs"
      val quotes = quoteFees(prices, label, primaryOnly = false)
      // Existing current-price quotes remain untouched. If an optional quote
      // fails, the existing UI explicitly says a new fee quote is required.
      scannerResults = scannerResults.map { deal ->
        val priced = quotes[deal.amazon.asin] ?: return@map deal
        deal.copy(pricing = priced)
      }
    }

    private fun currentProfitCandidates(): List<ScannerDeal> = criteria?.let {
      selectResults(scannerResults, it.copy(matchPriorityFilter = "All matches", showHistoricalOpportunity = false, showNoOffer = false))
    } ?: scannerResults

    private fun recordProfilePerformance(completedFlow: Boolean): Boolean {
      val strategy = config.cloudProfile ?: return true
      if (cloudLookupCount == 0 && ebayAttempts == 0) return true
      val scoped = currentProfitCandidates().filter {
        (it.amazon.asin in cloudChosen || it.amazon.asin in retailFamilyDerived) && it.basis == EstimateBasis.CURRENT &&
          it.hasEstimate && it.profitPerSale > 0.0 && it.cashSurplus > 0.0
      }
      val qualified = scoped.filter { it.eligibleConfidence }
        .sortedByDescending { it.cashSurplus }.distinctBy { listingKey(it.ebay) }
      val qualifiedKeys = qualified.map { listingKey(it.ebay) }.toSet()
      val review = scoped.filter { !it.eligibleConfidence && !it.sellerEligibility.blocked }
        .map { listingKey(it.ebay) }.toSet() - qualifiedKeys
      val incomplete = !completedFlow || stopRequested || haltReason.isNotBlank() || pricingNotice.isNotBlank() || eligibility.hasUnresolved || eligibility.unavailable ||
        catalogErrors + pricingErrors + feeBatchErrors + ebaySearchErrors + ebayDetailErrors > 0
      return CloudIntelligence.recordProfileRun(context, DiscoveryProfileRun(strategy, cloudLookupCount,
        cloudChosen.intersect(researchedTargets).size, checked, ebayAttempts, qualified.size,
        qualified.map { it.amazon.asin }.distinct().size, review.size,
        (SystemClock.elapsedRealtime() - scanStartedAt) / 1000L, incomplete,
        qualified.maxOfOrNull { it.profitPerSale }?.takeIf { it.isFinite() },
        qualified.sumOf { it.roi.takeIf { value -> value.isFinite() } ?: 0.0 }.takeIf { it.isFinite() } ?: 0.0,
        retailFamilyDerived.keys.intersect(researchedTargets).size,
        qualified.count { it.amazon.asin in retailFamilyDerived }))
    }

    private fun finishSummary() {
      // Keep the actual queued total on an interrupted scan; distinguish it
      // from the user-defined maximum and the number of checked listings.
      candidateCount = maxOf(candidateCount, checked)
      val positive = matchedRows.filter { it.profitPerSale > 0.0 && it.cashSurplus > 0.0 }
      val uniquePositive = positive.map { listingKey(it.ebay) }.toSet()
      val allProfitCandidates = currentProfitCandidates()
      val qualifiedRows = allProfitCandidates.filter { it.eligibleConfidence && it.hasEstimate && it.basis == EstimateBasis.CURRENT }
      val qualified = qualifiedRows.map { listingKey(it.ebay) }.toSet()
      val clearQualified = qualifiedRows.filter { it.sellerEligibility.clear }.map { listingKey(it.ebay) }.toSet()
      // One unique listing can match more than one ASIN. Prefer the clear
      // opportunity when reporting unique counts; approval is incremental.
      val approvalQualified = qualified - clearQualified
      val reviewRows = allProfitCandidates.filter { !it.eligibleConfidence && !it.sellerEligibility.blocked && it.hasEstimate }
      val reviewOnly = reviewRows.map { listingKey(it.ebay) }.toSet() - qualified
      val best = qualifiedRows.maxByOrNull { it.profitPerSale }
      val uniqueQualified = qualifiedRows.sortedByDescending { it.cashSurplus }.distinctBy { listingKey(it.ebay) }
      val originSummary = uniqueQualified.groupingBy { it.sourceAtScan.substringBefore(" · ").ifBlank { "Other" } }.eachCount()
        .entries.joinToString(" · ") { "${it.key}: ${it.value}" }.ifBlank { "none" }
      val newQualified = qualified.count { !ScanRuntime.previouslySeen(it) }
      val returningQualified = qualified.size - newQualified
      val visible = criteria?.let { selectResults(scannerResults, it.copy(showHistoricalOpportunity = false, showNoOffer = false)) }
        ?: scannerResults
      val quantityMatched = matchedRows.filter { it.quantityPlan != null }
      val quantityPositive = positive.count { it.quantityPlan != null }
      val qualifiedProducts = qualifiedRows.map { it.amazon.asin }.distinct().size
      val visibleProducts = visible.map { it.amazon.asin }.distinct().size
      val elapsedSeconds = (SystemClock.elapsedRealtime() - scanStartedAt) / 1000L
      val apiErrors = catalogErrors + pricingErrors + feeBatchErrors + ebaySearchErrors + ebayDetailErrors
      val supplyQualified = qualified.count { it in supplyCheckedKeys }
      val supplyMatched = matchedKeys.count { it in supplyCheckedKeys }
      val identityHigh = identityTierByListing.values.count { it == MatchConfidence.HIGH }
      val identityMedium = identityTierByListing.values.count { it == MatchConfidence.MEDIUM }
      val identityLow = identityTierByListing.values.count { it == MatchConfidence.LOW }
      val reverseAttempts = (ebayAttempts - supplyRequestAttempts).coerceAtLeast(0)
      fun yieldPerHundred(hits: Int, attempts: Int): String =
        if (attempts > 0) String.format(Locale.US, "%.2f", 100.0 * hits / attempts) else "—"
      val hybridAllocationSummary = if (hybridEnabled)
        "Hybrid allocation: $supplyPercent% planned eBay-led search pages ($supplySearches/$plannedSupplyPages used); " +
          "$supplyRequestAttempts eBay-led requests, $reverseAttempts Amazon/database-led requests; " +
          "${yieldPerHundred(supplyQualified, supplyRequestAttempts)} vs ${yieldPerHundred(qualified.size - supplyQualified, reverseAttempts)} qualifying/100 eBay attempts. " +
          "Comparable prior runs: ${laneEvidence.runs}; ${if (learnedLaneRun) "complete run recorded (first-seen qualifying listings)" else "not used for allocation learning"}. " else ""
      val scarcitySummary = if (config.scarcityDiscovery)
        "Scarcity: $scarcityPages targeted unavailable-ASIN searches · ${scarcityKeys.size} unpriced research comparisons. " else ""
      val supplyIntentSummary = supplyTermsUsed.entries.joinToString(" · ") { "${it.key} ${it.value}" }
      val hybridSummary = if (hybridEnabled)
        "Supply-led: $supplySearches searches, ${supplySummaryKeys.size} summaries, ${supplyEligibleKeys.size} ${if (marketEnabled) "lot / single / scarcity candidates and identity probes" else "identified lot / single / scarcity candidates"}, " +
          "$supplySelected selected ($supplyRelatedSelected catalog-corroborated, $supplyIndependentSelected independent), ${supplyCheckedKeys.size} checked, " +
          "$supplyCatalogLookups targeted lookup attempts, $supplyIdentityHits medium/high identity hits, $supplyCatalogReuse reused catalog matches, " +
          "$supplyInformedAsins supply-informed initial price slots, $supplyMatched priced matches, $supplyQualified qualifying; " +
          "${directSupplyKeys.size} identified single-item summaries; search intents: $supplyIntentSummary. " +
          (if (supplyExamples.isNotEmpty()) "Unmatched supply examples: ${supplyExamples.joinToString(" | ")}. " else "")
      else ""
      val freshDiagnostic = if (freshDiscovery)
        "${coolingSkipped.size} returning listings skipped (7-day cooldown) · ${rotatedPages.size} rotated pages · ${newlyVisitedFamilies.size} newly tracked catalog families"
      else "manual/database recheck"
      ScanRuntime.compactReverseSummary = "${qualified.size} qualifying listings (${clearQualified.size} clear · ${approvalQualified.size} approval required) · ${reviewOnly.size} review-only listings · ${scarcityKeys.size} scarcity research · ${elapsedSeconds / 60}m ${elapsedSeconds % 60}s\n" +
        "${initialRequested + followUpAsins} Amazon products requested · ${summaryKeys.size} eBay listings found\n" +
        "$checked checked / $limit allowed · $ebayAttempts eBay requests · $apiErrors API errors\n" +
        (if (haltReason.isNotBlank()) "Ended early: $haltReason\n" else "") +
        (if (pricingNotice.isNotBlank()) "$pricingNotice\n" else "") +
        "${quantityMatched.size} quantity matches · ${uniquePositive.size} positive full-lot matches" +
        "\nQualifying target sources: $originSummary\nFirst seen: $newQualified · Returning: $returningQualified" +
        (config.cloudProfile?.let { "\nStrategy only: ${cloudDiscoveryLabels[it]}" } ?: "") +
        (if (config.cloudOnly) "\nDatabase only: $cloudLookupCount due lookups · $cloudPricedCount price slots · ${cloudChosen.intersect(researchedTargets).size} searched" else "") +
        (if (retailFamilyMode) "\nRetail-pack discovery: ${retailFamilyScreened.values.sum()} unsuitable seeds screened out · ${retailFamilyDerived.size} related ASINs · ${retailFamilyDerived.keys.intersect(researchedTargets).size} related searched" else "") +
        "\nIdentity matches before profit filters: High $identityHigh · Medium $identityMedium · Low $identityLow" +
        "\n${eligibility.summary()}" +
        "\nFresh discovery: $freshDiagnostic · ${retailRejected.size} promotional/unpackaged listings rejected" +
        (if (CloudIntelligence.connected) "\nDatabase evidence: ${cloudEconomics.size} priced candidate ASINs · ${detailedIdentityAsins.size} identity-matched ASINs · ${unpricedReviewAsins.size} unpriced review ASINs queued" else "") +
        (if (hybridEnabled) "\nHybrid supply: $supplySearches/$plannedSupplyPages searches · $supplyIdentityHits medium/high identity hits · $supplyQualified qualifying" else "") +
        (if (valueEnabled) "\n" + valueSummary() else "") +
        (if (marketEnabled) "\nMarket Sweep: $marketOpenPages category-only · $marketIntentPages broad-intent searches · ${supplySummaryKeys.size} summaries · ${marketProbeKeys.size} model/identity recovery probes · $supplyCatalogLookups/$hybridLookupCap targeted lookups\nMarket recovery: $marketCategoryBlocks category blocks (${marketBlockedIds.joinToString(", ").ifBlank { "none" }}) · $marketKeywordSubstitutions keyword substitutions · $marketFallbackSuccess successful substitutes\nMarket verification: ${supplyCheckedKeys.size}/$hybridDetailCap supply checks · $marketReserveUsed/$marketReserveSize reserve used · $marketDetailedProbes detail identity probes · $marketValuePromotions live-value promotions · $marketBarcodeLookups barcode / $marketModelLookups model / $marketRecoveryLookups recovery lookups" else "") +
        (wide?.let { "\nWide coverage: $amazonCatalogSearches/${it.catalogFamilies} families · $ebayQueries/${it.ebaySearches} searches · $searchedTargetCount Amazon targets searched\nExact identity: $identityLaneSearches searches · $identityLanePromising promising summary hits · $identityLaneRecoveryHits credible recovery hits\nDiscovery rebalance: $identityLaneReallocated exact-ID slots released · $directValueSearches direct-value searches ($directValueHits promising) · $directSupplyPages single-item supply pages · $guidedDueSelected guided database seeds\nFirst seen in retained history: ${qualified.count { !ScanRuntime.previouslySeen(it) }} qualifying · previously seen: ${qualified.count { ScanRuntime.previouslySeen(it) }}\nOverlap: $prefetchedReused primary pages reused · $learnedPriceSlots learned ASIN slots" } ?: "")
      searchMessage = (if (stopRequested) "Scan stopped." else if (haltReason.isNotBlank()) "Scan ended early: $haltReason" else "Scan finished.") +
        " $scanDirection · $amazonCatalogSearches initial catalog searches, $eligibleCatalog eligible unique ASINs, $sampled sampled ($priceBatches pricing batches), " +
        "$pricedAsins live offers, $withoutOffer without a current offer, $noBuyingRoom without buying room. " +
        (if (valueEnabled) valueSummary() + " " else "") + hybridAllocationSummary + hybridSummary + scarcitySummary + eligibility.summary() + ". " +
        (wide?.let { "Wide budget: ${it.catalogFamilies} catalog families, ${it.initialPrices} initial ASINs ($initialRequested requested), ${it.ebaySearches} eBay search pages, $plannedSupplyPages planned supply pages, $hybridDetailCap supply checks, $hybridLookupCap targeted catalog lookups, $followUpCap follow-up ASINs. Additional pages: $deeperSearches/${it.additionalPages}, $deeperPromising promising summary hits (pages selected from profit evidence or multiple credible recovery candidates). Exact identity lane: $identityLaneSearches searches ($identityLaneBarcodeSearches barcode, $identityLaneModelSearches model), $identityLanePromising promising summary hits, $identityLaneRecoveryHits credible recovery hits, $exactRecoverySelected exact-ID detail recovery checks selected; $identityLaneReallocated unused exact-ID slots released. Direct-value lane: $directValueSearches price-capped searches ($directValueHits promising); $directSupplyPages plain supply search pages; $guidedDueSelected previously discovered low-competition/scarcity database seeds. Freshness: ${verifiedListingKeys.count { !ScanRuntime.previouslySeen(it) }} verified listings first seen in retained history, ${qualified.count { !ScanRuntime.previouslySeen(it) }} qualifying first seen, ${qualified.count { ScanRuntime.previouslySeen(it) }} previously seen qualifying (90-day bounded history plus saved/archived listings; automatic category discovery uses a 7-day cooldown). Overlap: $prefetchedSearches primary pages prefetched, $prefetchedReused consumed during complete-catalog screening (${prefetchMs / 1000}s lane duration); $learnedPriceSlots ASINs from learned profitable families. " } ?: "") +
        (if (!stopRequested && haltReason.isBlank()) "Stage time (s): catalog/pricing ${catalogStageMs / 1000}, " +
          (if (hybridEnabled) "supply ${supplyStageMs / 1000} (parallel stages overlap), " else "") +
          "reverse search ${reverseSearchMs / 1000}, verification ${reverseVerifyMs / 1000}, follow-up ${followUpMs / 1000}" +
          (if (hybridEnabled || valueEnabled) ", optional fees ${optionalFeeMs / 1000}" else "") + ". " else "") +
        "API timing (operations / cumulative seconds, includes pacing): " +
        apiTimings.entries.joinToString(" · ") { "${it.key} ${it.value.calls}/${it.value.ms / 1000}" } + ". " +
        "Local matching (elapsed seconds): " +
        localTimings.entries.joinToString(" · ") { "${it.key} ${String.format(Locale.US, "%.1f", it.value / 1000.0)}" } +
        "; indexed $indexedCandidateRows/$indexedFullRows catalog rows across $indexedListings comparisons. " +
        (if (hybridEnabled) "Catalog cache hits: initial $initialCacheHits, supply $supplyCacheHits; offer/fee quotes refreshed each scan. " else "") +
        "Catalog screening: ${decodedCatalogAsins.size} decoded ASINs, $usablePricedTargets usable priced targets. " +
        (if (retailFamilyMode) "Retail-pack strategy: ${retailFamilyScreened.values.sum()} seeds screened out " +
          "(" + retailFamilyScreened.entries.joinToString(" · ") { "${it.key}: ${it.value}" } + "); " +
          "$retailFamilyLookups related-family catalog searches, ${retailFamilyFormRejected.size} incompatible product-form pairs rejected, ${retailFamilyDerived.size} distinct related ASINs, $retailFamilyPriced priced, " +
          "${retailFamilyDerived.keys.intersect(researchedTargets).size} searched; $retailFamilyWholesaleSearches wholesale, $retailFamilyClearanceSearches clearance eBay searches. " +
          (if (retailFamilyExamples.isNotEmpty()) "Retail-pack exclusions: ${retailFamilyExamples.joinToString(" | ")}. " else "") else "") +
        (if (rejectedCatalog.isNotEmpty()) "Catalog exclusions: " +
          rejectedCatalog.entries.joinToString(" · ") { "${it.key}: ${it.value.size}" } + ". " else "") +
        (if (catalogRejectionExamples.isNotEmpty())
          "Catalog examples: ${catalogRejectionExamples.values.joinToString(" | ")}. " else "") +
        (if (searchBlockedTargets.isNotEmpty()) "Pre-search exclusions: " +
          searchBlockedTargets.values.groupingBy { it }.eachCount().entries.joinToString(" · ") { "${it.key}: ${it.value}" } +
          (if (!config.automatic && ebayQueries == 0) " [${searchBlockedTargets.keys.take(5).joinToString(", ")}]" else "") + ". " else "") +
        "$ebayQueries eBay searches ($exactSearches exact barcode, $lotSearches quantity-oriented keyword), ${summaryKeys.size} unique eBay summaries, " +
        (if (config.automatic && config.adaptiveDiscovery && config.quantityMode && limit >= 100) "broader bulk pages up to $EBAY_PAGE_MAX summaries per request; " else "") +
        "$checked of $candidateCount queued listings checked (cap $limit), $skippedSummary unsuitable summaries skipped, ${diagnostics.accessoryHostSkipped.count { it !in checkedKeys }} accessory/host conflict summaries skipped, ${economicSkippedKeys.count { it !in checkedKeys && it !in diagnostics.incompatiblePackSkipped }} impossible-price summaries skipped, ${diagnostics.incompatiblePackSkipped.count { it !in checkedKeys }} incompatible-pack summaries skipped, ${maxOf(0, queuedSummaryCount - promisingSelected - exploratorySelected)} reverse summaries not selected by recovery/evidence and diversity limits, $reusedSearches searches reused. " +
        (if (config.cloudOnly && config.adaptiveDiscovery) "Adaptive follow-up slots skipped (no credible evidence): $adaptiveFollowUpsSkipped. " else "") +
        "$identityRejected identity/condition or unpriced-match rejections. Shipping to ZIP ${config.deliveryZip}: " +
        "$recoveredShipping quotes recovered in details, $pickupOnly pickup-only, $unknownShipping unresolved. $unknownImports unknown import costs, $originSkipped non-US or unknown origins excluded; $unavailableFees ASINs without FBA fees. " +
        (if (criteria?.useMinimumLotProfit == true) "Scan-start minimum full-lot profit: ${money(criteria.lotProfitThreshold())}. " else "") +
        "Current-price funnel: ${matchedKeys.size} matched unique listings; ${uniquePositive.size} positive after full-lot cost; " +
        "${qualified.size} medium/high listings meet scan-start profit criteria (${clearQualified.size} clear, ${approvalQualified.size} approval required), $qualifiedProducts unique Amazon products; ${reviewOnly.size} additional unique listings are low-confidence or eligibility-unknown review only. " +
        "Discovery coverage: $confirmedPackSampled sampled ASINs with explicit pack counts, $confirmedPackTargets priced with buying room, " +
        "$searchedTargetCount targets searched, $bulkFocusedSearches lot-first and $packFirstSearches pack-first targets. " +
        (if (config.automatic && config.adaptiveDiscovery)
          "Local history: $freshSampledAsins ASINs not recently processed, ${sampled - freshSampledAsins} previously processed; " +
          (if (config.cloudOnly) "Cloud history: ${cloudChosen.count { cloudProductSources[it]?.previouslyChecked == false }} due ASINs without completed cloud checks. " else "") +
          "$diversePackFamilies families sampled at more than one confirmed pack size" +
          (if (packSampleMix.isNotBlank()) " ($packSampleMix)" else "") + ". " else "") +
        "Detail selection: $promisingSelected of $promisingQueued promising summaries selected; " +
        "$exploratorySelected exploratory summaries selected ($recoverySelected credible recovery, $secondaryRecoverySelected secondary identity recovery, $alternateSelected unpriced pack alternatives); " +
        "${(limit - candidateCount).coerceAtLeast(0)} unused detail slots (no blind fill). " +
        (if (pilotBenchmark.isNotBlank()) "Pilot benchmark B002FYCICW: $pilotBenchmark. " else "") +
        (if (config.automatic && config.adaptiveDiscovery)
          "Follow-up pricing: ${deferredUnpriced.size} identity-matched listings with unsampled ASINs; " +
          "${deferredUnpriced.flatMap { it.matches }.map { it.product.asin }.distinct().size} distinct eligible ASINs, " +
          "$followUpAsins requested (cap $followUpCap), $followUpUsable usable price/fee targets, " +
          "$followUpWithoutOffer without offer, $followUpWithoutRoom without buying room; " +
          "$followUpRecovered listings evaluated, $followUpQualified additional qualifying listings; " +
          "${deferredUnpriced.size - followUpRecovered} deferred listings not evaluated with usable pricing. " else "") +
        "Matching safeguards: ${diagnostics.manufacturerSkipped.count { it !in checkedKeys }} manufacturer/aftermarket summary rejections, " +
        "${diagnostics.quantityConflictSkipped.count { it !in checkedKeys }} sale-quantity summary conflicts; ${diagnostics.formConflictSkipped.count { it !in checkedKeys }} product-form summary rejections; ${diagnostics.manualFeedbackSkipped.count { it !in checkedKeys }} manually rejected pairs screened. " +
        "Quantity discovery: $promisingQuantitySummaries promising bulk summaries queued, $checkedQuantityCandidates likely bulk comparisons checked; " +
        "$uncertainBulkQueued uncertain bulk summaries queued, $uncertainBulkChecked checked for missing counts" +
        (if (config.cloudOnly) "; $exactRecoverySelected independent-identity recovery checks selected" else "") +
        (if (config.automatic && config.quantityMode) " ($exploratoryUnknownChecked exploratory; unknown-count probe cap ${minOf(8, maxOf(1, (limit - supplyCheckedKeys.size) / 10))})" else "") + ". " +
        largerLotFunnel +
        "Quantity comparisons: ${quantityMatched.size} matched, $quantityPositive positive after full-lot cost, " +
        "${quantityMatched.size - quantityPositive} without positive full-lot profit, ${qualifiedRows.count { it.quantityPlan != null }} medium/high meet scan-start profit criteria; ${reviewRows.count { it.quantityPlan != null }} low-confidence or eligibility-unknown review only. " +
        "${visible.map { listingKey(it.ebay) }.distinct().size} unique eBay listings across $visibleProducts visible Amazon products at scan start. " +
        "Catalog-backed unit matches: ${matchedRows.count { it.quantityPlan != null && it.matchReason.contains("Catalog-backed pack identifiers") }}. " +
        diagnostics.summary() + " " +
        "Efficiency: $ebayAttempts eBay request attempts, ${(SystemClock.elapsedRealtime() - scanStartedAt) / 1000L}s elapsed, " +
        "${"%.1f".format(Locale.US, 100.0 * qualified.size / ebayAttempts.coerceAtLeast(1))} qualifying listings per 100 eBay attempts. " +
        (best?.let { "Best medium/high current net per Amazon pack: ${money(it.profitPerSale)}. " } ?: "") +
        "$catalogErrors Amazon catalog errors, $pricingErrors Amazon pricing errors, $feeBatchErrors fee-batch errors, $ebaySearchErrors eBay search errors, $ebayDetailErrors eBay detail errors, $staleListings ended/out-of-stock listings." +
        (if (connectionRetries > 0 || connectionPauses > 0) " $connectionRetries connection retries, $connectionPauses connection pauses." else "") +
        (if (rateRetries > 0 || ratePauses > 0) " $rateRetries eBay rate-limit retries, $ratePauses rate-limit pauses." else "") +
        (if (pricingNotice.isNotBlank()) " $pricingNotice" else "") +
        (if (searchedFamilies.isNotEmpty()) " Families (${searchedFamilies.size}): ${searchedFamilies.take(20).joinToString(" · ")}${if (searchedFamilies.size > 20) ", +${searchedFamilies.size - 20} more" else ""}." else "") +
        (if (historyWarning.isNotBlank()) " $historyWarning." else "") +
        (if (lastError.isNotBlank()) " Last error: $lastError" else "")
    }
  }

  suspend fun run(context: Context, config: ScanConfig) {
    if (!CloudIntelligence.refreshFeedbackForScan()) {
      searchMessage = "Could not verify saved comparison feedback. No marketplace search started. Refresh database and retry."
      return
    }
    if (config.amazonFirst) { runAmazonFirst(context, config); return }
    val (_, limit, quantityMode, feeRate, extraCosts) = config
    val queries = if (config.scarcityDiscovery)
      (config.queries + scarcityQueries(config.queries.take(maxOf(1, config.queries.size / 3)))).distinct()
      else config.queries
    val quota = EbayQuotaMonitor(context)
    val eligibility = SellerEligibilitySession()
    val targetMode = config.dealTarget > 0 && config.targetCriteria != null
    if (targetMode && eligibility.unavailable) {
      searchMessage = "Scan ended: selling eligibility is unavailable. Connect the personal database and configure AMAZON_SELLER_ID, or use a regular review scan."
      return
    }
    fun targetReached(): Boolean = targetMode && targetQualified >= config.dealTarget
    fun refreshTarget() {
      if (targetMode) config.targetCriteria?.let { targetQualified = qualifyingTargetCount(scannerResults, it) }
    }
    val priceStore = PriceObservationStore(context)
    val verifiedListingKeys = mutableSetOf<String>()
    val recentListings = if (config.automatic) readRecentListings(context, System.currentTimeMillis()) else mutableMapOf<String, Long>()
    val freshCooldown = if (config.automatic && !config.cloudOnly) readDiscoveryCooldown(context, System.currentTimeMillis()) else emptyMap<String, Long>()
    val coolingSkipped = mutableSetOf<String>()
    val retailRejected = mutableSetOf<String>()
    val discoveredPages = mutableListOf<DiscoveredPage>()
    val coverage = linkedMapOf<String, Int>()
    var historyWarning = ""
    if (config.automatic) advanceDiscoveryRotation(context,
      if (targetMode) queries.distinctBy { it.category } else queries, quantityMode, config.adaptiveDiscovery)
    val runGeneration = generation
    searchMessage = "Searching eBay..."
    var checked = 0
    var noShipping = 0
    var unknownImports = 0
    var originSkipped = 0
    var unavailableFees = 0
    var noDelivery = 0
    var shippingRecovered = 0
    var notNew = 0
    var wrongCurrency = 0
    var noMatch = 0
    var catalogErrors = 0
    var detailErrors = 0
    var detailSuccesses = 0
    var ambiguousListings = 0
    var alternativeListings = 0
    var restrictedListings = 0
    var pricingErrors = 0
    var categoryErrors = 0
    var lastError = ""
    var haltReason = ""
    var searchPages = 0
    val queriedStreams = linkedSetOf<DiscoveryQuery>()
    var connectionRetries = 0
    var connectionPauses = 0
    val recovery = ScanConnectionRecovery(
      stop = { stopRequested },
      onStatus = { searchMessage = it },
      onRetry = { connectionRetries++ },
      awaitResume = { reason ->
        connectionPauses++
        networkPaused = true
        searchMessage = reason
        try {
          while (networkPaused && !stopRequested) delay(250L)
          if (stopRequested) throw ScanStoppedException()
        } finally {
          if (generation == runGeneration) networkPaused = false
        }
      }
    )
    try {
      searchMessage = "Checking shipping-context Worker..."
      val capabilities = recovery.request("Checking shipping-context Worker") { workerGet("capabilities") }
      if (capabilities.optInt("shippingContextVersion", 0) < 1)
        throw IllegalStateException("Deploy the shipping-context Worker before scanning.")
      if (capabilities.optInt("feeEstimationVersion", 0) < 1) throw IllegalStateException("Deploy the FBA fees Worker before scanning.")
      quota.initialize(capabilities)
      withContext(Dispatchers.IO) {
        try { priceStore.prune(config.retainHistoryDays) }
        catch (e: Exception) { historyWarning = "Local market history unavailable: ${e.javaClass.simpleName}" }
      }
      // Each query retains its own offset and fixed page size.
      // Revisit queries round-robin; deduplicate globally before checking.
      val groups = List(queries.size) { mutableListOf<ScanCandidate>() }
      val offsets = IntArray(queries.size) { index ->
        if (config.automatic) initialDiscoveryOffset(context, queries[index]) else 0
      }
      val active = BooleanArray(queries.size) { true }
      val fingerprints = List(queries.size) { mutableSetOf<String>() }
      val pageSize = if (config.automatic) DISCOVERY_PAGE_SIZE else minOf(EBAY_PAGE_MAX, limit)
      // Bounded discovery protects against repeated/empty/overlapping pages.
      val pageBudget = minOf(100, maxOf(20,
        3 * ((limit + pageSize - 1) / pageSize) + queries.size))
      var uniqueCandidates = 0
      var nextStreamIndex = 0
      var roundStartChecked = 0
      var roundStartPages = 0
      val attemptedKeys = mutableSetOf<String>()
      val discoveredKeys = mutableSetOf<String>()
      fun roundPageBudgetReached(): Boolean = searchPages - roundStartPages >= pageBudget
      fun startNextRound() {
        activeScanRound++
        roundStartChecked = checked
        roundStartPages = searchPages
        searchMessage = "Continuing target scan · round $activeScanRound · $targetQualified/${config.dealTarget} qualifying · $checked checked"
      }
      // In target mode, discover a bounded first pass across categories and
      // fetch additional pages only when the next pricing wave needs them.
      // Fixed-listing mode retains its previous discover-first behavior.
      suspend fun discoverThrough(goal: Int) {
        // In target mode the goal is the number of UNCHECKED buffered candidates
        // needed for the next wave, never a cumulative cap on all listings.
        if (targetMode) uniqueCandidates = groups.sumOf { it.size }
        val breadth = if (targetMode && config.automatic)
          queries.map { it.category }.distinct().size else 0
        while (!stopRequested && haltReason.isBlank() && active.any { it } &&
          !roundPageBudgetReached() &&
          (uniqueCandidates < goal || searchPages < breadth)) {
          val indices = if (targetMode) {
            val order = (0 until queries.size).map { (nextStreamIndex + it) % queries.size }
            val selected = order.firstOrNull { active[it] } ?: break
            nextStreamIndex = (selected + 1) % queries.size
            listOf(selected)
          } else queries.indices.toList()
          for (index in indices) {
            if (stopRequested || haltReason.isNotBlank() || roundPageBudgetReached()) break
            if (!active[index]) continue
            val query = queries[index]
            val offset = offsets[index]
            searchMessage = if (targetMode)
              "Round $activeScanRound · ${query.category} · ${query.keyword} · $targetQualified/${config.dealTarget} qualifying"
              else "Discovering eBay: ${query.category} · ${query.keyword} · page ${offset / pageSize + 1} · $uniqueCandidates/$limit unique"
            try {
              searchPages++
              queriedStreams.add(query)
              val page = recovery.request("Discovering eBay — ${query.keyword}") {
                quotaEbayRequest(quota, "eBay search") {
                  searchEbayPage(query, pageSize, offset, deliveryZip = config.deliveryZip)
                }
              }
              if (stopRequested) break
              if (page.fingerprint.isNotBlank() && !fingerprints[index].add(page.fingerprint)) {
                categoryErrors++
                lastError = "Repeated eBay page for ${query.keyword}; pagination stopped for this query."
                active[index] = false
                continue
              }
              if (config.automatic) discoveredPages.add(DiscoveredPage(query, offset,
                page.listings.map { listingKey(it) }.toSet(), page.hasMore))
              val previouslyChecked = if (config.automatic) discoveryProgress(context, query, offset) else emptySet()
              val accepted = page.listings.filter {
                when {
                  it.retailDisqualification != null -> { retailRejected.add(listingKey(it)); false }
                  coolingDiscoveryListing(it, freshCooldown) -> { coolingSkipped.add(listingKey(it)); false }
                  else -> !config.automatic || (listingKey(it) !in recentListings && listingKey(it) !in previouslyChecked)
                }
              }.filter { listing ->
                // One candidate per listing across all rounds, even when search
                // terms overlap or a detail/pricing request previously failed.
                !targetMode || (listingKey(listing) !in attemptedKeys && discoveredKeys.add(listingKey(listing)))
              }
              groups[index].addAll(accepted.map { ScanCandidate(it, query.category, discoveryKey(query)) })
              offsets[index] += pageSize
              active[index] = page.hasMore && offsets[index] < 10000
              if (targetMode) {
                uniqueCandidates = groups.sumOf { it.size }
                candidateCount = discoveredKeys.size
              } else {
                uniqueCandidates = balancedCandidates(groups, limit).size
                candidateCount = uniqueCandidates
              }
            } catch (e: ScanStoppedException) {
              break
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              categoryErrors++
              lastError = e.message.orEmpty().take(160)
              active[index] = false
              if (e is WorkerRequestException && e.throttled)
                haltReason = "eBay request allowance reached; no further discovery requests sent."
            }
          }
        }
      }
      fun pickCandidates(available: List<List<ScanCandidate>>, maximum: Int): List<ScanCandidate> =
        if (config.automatic) researchCandidates(context, available, maximum, quantityMode, config.adaptiveDiscovery, config.targetCriteria)
        else balancedCandidates(available, maximum)

      if (!targetMode) discoverThrough(limit)
      val fixedCandidates = if (!targetMode) pickCandidates(groups, limit) else emptyList()
      if (!targetMode) candidateCount = fixedCandidates.size

      // Price completed waves as the scan runs and reuse catalog/price
      // results within this scan rather than asking again for the same ASIN.
      val catalogCache = mutableMapOf<String, List<AmazonProduct>>()
      val priceCache = mutableMapOf<String, AmazonPriceResult>()
      val priceFailureCache = mutableMapOf<String, String>()
      val historyCache = mutableMapOf<String, List<PriceObservation>>()
      var pendingTotal = 0
      var unpricedOnStop = 0
      var waveIndex = 0
      while (!stopRequested && haltReason.isBlank() &&
        (targetMode || checked < limit) && !targetReached()) {
        if (targetMode && checked - roundStartChecked >= limit) {
          startNextRound()
          // Do not restart the service, clear results, reset pagination, or
          // alter any upstream request pacing/allowance checks.
        }
        val remaining = if (targetMode) limit - (checked - roundStartChecked) else limit - checked
        val waveSize = minOf(remaining, if (targetMode) TARGET_SCAN_WAVE_SIZE else SCAN_WAVE_SIZE)
        val wave = if (targetMode) {
          discoverThrough(waveSize)
          if (stopRequested || haltReason.isNotBlank()) break
          val available = groups.map { group -> group.filterNot { listingKey(it.listing) in attemptedKeys } }
          pickCandidates(available, waveSize)
        } else fixedCandidates.drop(checked).take(waveSize)
        if (wave.isEmpty()) {
          if (targetMode && active.any { it } && roundPageBudgetReached()) {
            // A productive but page-heavy round may end before its listing
            // count. Continue from the same offsets in a fresh round.
            if (checked > roundStartChecked) {
              startNextRound()
              continue
            }
            // A whole page budget without ONE new candidate is a genuine
            // stall, not a listing cap. End clearly rather than poll forever.
            haltReason = "No new unique listings found within a full discovery round."
          }
          break
        }
        val pending = mutableListOf<PendingMatch>()
        val waveChecked = mutableSetOf<String>()
        val waveRetry = mutableSetOf<String>()
        pricingStage = false
        for (candidate in wave) {
          if (stopRequested) break
          var listing = candidate.listing
          checked++
          scannedCount = checked
          val candidateKey = listingKey(listing)
          attemptedKeys.add(candidateKey)
          waveChecked.add(candidateKey)
          coverage[candidate.category] = (coverage[candidate.category] ?: 0) + 1
          val scanTotal = fixedCandidates.size
          val checking = if (targetMode)
            "Round $activeScanRound · $checked checked · $targetQualified/${config.dealTarget} qualifying: ${listing.title}"
            else "Checking $checked of $scanTotal: ${listing.title}"
          searchMessage = checking
          if (ScanRuntime.rejectionReason(listing) != null) { noMatch++; continue }
          val summaryBeforeDetails = listing
          if (listing.restricted) {
            restrictedListings++
            continue
          }
          if (listing.alternativeListing || alternativeListing(listing.title, listing.brand)) {
            alternativeListings++
            continue
          }
          if (!isFactoryNew(listing)) {
            notNew++
            continue
          }
          if (listing.currency != "USD") {
            wrongCurrency++
            continue
          }
          if (listing.deliveryUnavailable) { noDelivery++; continue }
          val missingSummaryShipping = listing.shipping == null
          try {
            searchMessage = "$checking — fetching eBay product details"
            listing = recovery.request(if (targetMode) "Retrieving eBay details ($checked checked; round $activeScanRound)"
              else "Retrieving eBay details ($checked/$scanTotal)") {
              quotaEbayRequest(quota, "eBay detail") { fetchEbayDetails(listing, config.deliveryZip) }
            }
            detailSuccesses++
            verifiedListingKeys.add(candidateKey)
          } catch (e: ScanStoppedException) {
            break
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            if (unavailableEbayListing(e)) {
              // An ended/missing listing cannot fall back to the old summary.
              noMatch++
              lastError = e.message.orEmpty().take(200)
              continue
            }
            detailErrors++
            waveRetry.add(candidateKey)
            lastError = e.message.orEmpty().take(200)
            if (e is WorkerRequestException && e.throttled) {
              haltReason = "eBay detail request allowance reached."
              break
            }
          }
          if (stopRequested) break
          rejectionMemory?.rememberDetail(summaryBeforeDetails, listing)
          if (listing.retailDisqualification != null) { retailRejected.add(candidateKey); noMatch++; continue }
          if (hardComponentReason(listing.componentEvidence) != null) { noMatch++; continue }
          if (listing.restricted) {
            restrictedListings++
            continue
          }
          if (listing.alternativeListing || alternativeListing(listing.title, listing.brand)) {
            alternativeListings++
            continue
          }
          if (!isFactoryNew(listing)) {
            notNew++
            continue
          }
          if (listing.currency != "USD") {
            wrongCurrency++
            continue
          }
          if (listing.choiceListing || listing.identifiers.size > 1 ||
              knownMixedOrUncertainLot(listing)) {
            ambiguousListings++
            continue
          }
          if (listing.shipping == null) {
            if (listing.deliveryUnavailable) noDelivery++ else noShipping++
            continue
          }
          if (config.usOriginOnly && listing.originCountry != "US") { originSkipped++; continue }
          if (listing.importCost == null) { unknownImports++; continue }
          if (missingSummaryShipping) shippingRecovered++
          try {
            val matches = findScannerMatches(
              listing, quantityMode, catalogCache, recovery,
              stop = { stopRequested },
              onStage = { searchMessage = "$checking — $it" },
              onError = {
                catalogErrors++
                waveRetry.add(candidateKey)
                lastError = it
              }
            )
            if (stopRequested) break
            if (matches.isEmpty()) {
              noMatch++
            } else {
              for (match in matches) {
                pending.add(PendingMatch(candidate.copy(listing = listing), match))
                pendingTotal++
              }
            }
          } catch (e: ScanStoppedException) {
            break
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            // A retry-exhausted throttling error was already counted by lookup.
            if (e !is WorkerRequestException || !e.throttled) catalogErrors++
            waveRetry.add(candidateKey)
            lastError = e.message.orEmpty().take(200)
            if (e is WorkerRequestException && e.throttled) {
              haltReason = "Amazon catalog request allowance reached after retry."
              break
            }
          }
        }

        val pendingByAsin = pending.groupBy { it.match.product.asin.uppercase(Locale.US) }
        eligibility.prime(pendingByAsin.keys.toList()) { stopRequested }
        val byAsin = pendingByAsin.filterKeys { asin ->
          val blocked = eligibility.excludeBeforePricing(asin)
          if (blocked) cloudConclusiveChecks[asin] = "review"
          !blocked
        }
        suspend fun applyPrice(asin: String, pricing: AmazonPriceResult?, error: String = "") {
          val rows = byAsin[asin].orEmpty()
          if (pricing == null || (pricing.lowestOffer == null && !pricing.noCurrentOffer)) {
            pricingErrors += rows.size
            rows.forEach { waveRetry.add(listingKey(it.candidate.listing)) }
            lastError = error.ifBlank { "No valid pricing returned for $asin" }
            return
          }
          val offer = pricing.lowestOffer
          val prior = historyCache[asin] ?: withContext(Dispatchers.IO) {
            try {
              if (config.recordHistory)
                priceStore.recordSnapshot(asin, pricing, rows.firstOrNull()?.match?.product, config.retainHistoryDays)
              priceStore.prior(asin, config.retainHistoryDays)
            } catch (e: Exception) {
              historyWarning = "Local pricing history unavailable: ${e.javaClass.simpleName}"
              emptyList()
            }
          }.also { historyCache[asin] = it }
          val added = rows.mapNotNull { row ->
            val listing = row.candidate.listing
            val shippingCost = listing.shipping ?: return@mapNotNull null
            val plan = row.match.quantityPlan
            val deal = ScannerDeal(listing, row.match.product, pricing, listing.price + shippingCost + (listing.importCost ?: 0.0),
              0.0, 0.0, 0.0, 0.0, feeRate, 0.0, 0.0, row.candidate.category, row.match.reason,
              row.match.confidence, plan, prior, EstimateBasis.UNPRICED, HistoryPeriod.D90,
              extraCosts, config.fbaExtra, config.fbmExtra, config.autoReferralFees, feeRate,
              sourceAtScan = "eBay-first discovery", sellerEligibility = eligibility.cached(asin))
            val priced = if (offer == null) deal else deal.atPrice(offer.totalPrice, EstimateBasis.CURRENT, offer.fulfillment)
            if (priced.hasEstimate && priced.profitPerSale > 0.0 && priced.cashSurplus > 0.0) {
              if (!eligibility.unavailable && eligibility.cached(asin).currentStatus == "unknown")
                searchMessage = "Checking Amazon selling eligibility · $asin"
              priced.copy(sellerEligibility = eligibility.checkPositive(asin) { stopRequested })
            } else priced
          }
          scannerResults = scannerResults + added
          ScanRuntime.checkpoint(context)
        }

        // Reuse both valid and unavailable offers for this scan, so repeated
        // ASINs across waves do not trigger extra pricing calls.
        if (!stopRequested) {
          for (asin in byAsin.keys) {
            val cached = priceCache[asin]
            val error = priceFailureCache[asin]
            if (cached != null) applyPrice(asin, cached)
            else if (error != null) applyPrice(asin, null, error)
          }
        }
        refreshTarget()
        val batches = byAsin.keys.filter { it !in priceCache && it !in priceFailureCache }.chunked(20)
        pricingStage = batches.isNotEmpty() && !stopRequested
        for ((batchIndex, asins) in batches.withIndex()) {
          if (stopRequested) break
          val batchLabel = "Group ${waveIndex + 1}: pricing ${batchIndex + 1}/${batches.size} (${asins.size} products)"
          searchMessage = batchLabel
          try {
            val batch = recovery.request(batchLabel) {
              fetchAmazonPriceBatch(asins, stop = { stopRequested },
                onWait = { searchMessage = "$batchLabel — $it" })
            }
            if (stopRequested) break
            val historicalRequests = if (config.targetCriteria?.showHistoricalOpportunity == true || config.targetCriteria?.showNoOffer == true) {
              val period = config.targetCriteria?.historyPeriod ?: HistoryPeriod.D90
              withContext(Dispatchers.IO) {
                batch.prices.keys.mapNotNull { asin ->
                  if (stopRequested) return@mapNotNull null
                  val prior = try { priceStore.prior(asin, config.retainHistoryDays) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { emptyList() }
                  historyStats(prior, period)?.takeIf { it.sufficientlySampled }?.let { asin to (feeCents(it.median) / 100.0) }
                }
              }
            } else emptyList()
            val quoted = attachFbaFees(batch.prices, { stopRequested }, recovery, batchLabel,
              { searchMessage = it }, { lastError = it }, historicalRequests)
            for (asin in asins) {
              val pricing = quoted[asin]
              if (pricing != null) {
                pricing.lowestOffer?.let { if (pricing.fbaFeeAt(it.totalPrice) == null) unavailableFees++ }
                priceCache[asin] = pricing
                applyPrice(asin, pricing)
              } else {
                val error = batch.errors[asin]
                  ?: batch.unassignedError.ifBlank { "No valid pricing returned for $asin" }
                priceFailureCache[asin] = error
                applyPrice(asin, null, error)
              }
            }
            refreshTarget()
            if (batch.throttled) {
              haltReason = "Amazon reported throttling within a pricing batch."
              break
            }
          } catch (e: ScanStoppedException) {
            break
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            lastError = e.message.orEmpty().take(200)
            if (e is WorkerRequestException && e.throttled) {
              haltReason = "Amazon pricing request allowance reached after retry."
              break
            }
            for (asin in asins) {
              priceFailureCache[asin] = lastError
              applyPrice(asin, null, lastError)
            }
          }
        }
        refreshTarget()
        pricingStage = false
        if (targetMode && eligibility.unavailable && !targetReached())
          haltReason = "Selling eligibility checks unavailable; stopped rather than counting unverified deals."
        if (haltReason.isNotBlank() || stopRequested) break
        if (config.automatic) {
          val finishedAt = System.currentTimeMillis()
          val completedKeys = waveChecked - waveRetry
          completedKeys.forEach { recentListings[it] = finishedAt }
          if (config.adaptiveDiscovery && !eligibility.hasUnresolved && !eligibility.unavailable) {
            runCatching { updateProfitYield(context, wave.filter { listingKey(it.listing) in completedKeys }, scannerResults) }
          }
          // Checkpoint after each complete wave, not only on normal completion.
          runCatching { saveDiscoveryMemory(context, discoveredPages, recentListings) }
        }
        if (targetMode) {
          // Discard only processed summaries. Keep all unprocessed listings,
          // search offsets, deduplication keys, caches, results and progress.
          groups.forEach { group -> group.removeAll { listingKey(it.listing) in waveChecked } }
        }
        waveIndex++
      }
      val pageBudgetReached = !targetMode && roundPageBudgetReached() && checked < limit && active.any { it }
      if (stopRequested || haltReason.isNotBlank())
        unpricedOnStop = (pendingTotal - scannerResults.size - pricingErrors).coerceAtLeast(0)

      val currentRows = scannerResults.filter { it.basis == EstimateBasis.CURRENT && it.pricing.lowestOffer != null }
      val currentPriced = currentRows.map { listingKey(it.ebay) }.toSet()
      val profitableRows = currentRows.filter { it.profitPerSale > 0.0 && it.cashSurplus > 0.0 }
      val currentProfitable = profitableRows.map { listingKey(it.ebay) }.toSet()
      val confidentProfitable = profitableRows.filter { it.eligibleConfidence }
        .map { listingKey(it.ebay) }.toSet()
      val clearProfitable = profitableRows.filter { it.eligibleConfidence && it.sellerEligibility.clear }
        .map { listingKey(it.ebay) }.toSet()
      val approvalProfitable = confidentProfitable - clearProfitable
      val visibleCurrent = config.targetCriteria?.let { criteria ->
        // Use the scan-start filters and count real, current prices only.
        selectResults(scannerResults, criteria.copy(showHistoricalOpportunity = false, showNoOffer = false))
          .filter { it.basis == EstimateBasis.CURRENT && it.profitPerSale > 0.0 && it.cashSurplus > 0.0 }
          .map { listingKey(it.ebay) }.toSet()
      } ?: currentProfitable
      val bestCurrent = currentRows.filter { it.eligibleConfidence }
        .maxByOrNull { it.profitPerSale }
      val profitDiagnostic = "Current-price funnel: ${currentPriced.size} unique listings priced; " +
        "${currentProfitable.size} positive price comparisons after estimated costs and full-lot purchase " +
        "(${clearProfitable.size} medium/high clear, ${approvalProfitable.size} medium/high approval required, ${(currentProfitable - confidentProfitable).size} other theoretical or review comparisons); " +
        "${currentPriced.size - currentProfitable.size} without positive cash profit; " +
        "${(currentProfitable - visibleCurrent).size} positive but hidden by scan-start filters." +
        (bestCurrent?.let { " Best medium/high current net per Amazon pack: ${money(it.profitPerSale)}." } ?: "")

      searchMessage = (if (stopRequested) "Scan stopped."
        else if (haltReason.isNotBlank()) "Scan ended early: $haltReason"
        else if (targetReached()) "Scan finished. Deal target reached."
        else if (targetMode) "Scan finished. All available search streams exhausted before the target."
        else "Scan finished.") +
        (if (targetMode) " $targetQualified/${config.dealTarget} qualifying unique listings. " else " ") +
        (if (targetMode) "Checked $checked of $candidateCount discovered listings across $activeScanRound round(s) ($limit listings per round, $searchPages pages, ${queriedStreams.size} searched streams). "
          else "Checked $checked of $candidateCount unique discovered listings (limit $limit, $searchPages pages, ${queriedStreams.size} search streams). ") +
        (if (pageBudgetReached && !targetReached()) "Discovery page safety limit reached. " else "") +
        "${scannerResults.size} potential matches across ${scannerResults.map { it.amazon.asin }.distinct().size} Amazon products (${scannerResults.count { it.pricing.noCurrentOffer }} with no current offer returned; " +
        "${scannerResults.count { it.matchConfidence == MatchConfidence.HIGH }} high, " +
        "${scannerResults.count { it.matchConfidence == MatchConfidence.MEDIUM }} medium, " +
        "${scannerResults.count { it.matchConfidence == MatchConfidence.LOW }} low), " +
        "${scannerResults.count { it.quantityPlan != null }} quantity-adjusted candidates, " +
        "$noMatch unmatched, " +
        "$notNew non-New or unknown condition. Shipping to ZIP ${config.deliveryZip}: $shippingRecovered quotes recovered in details, $noDelivery pickup-only, $noShipping unresolved. $unknownImports unknown import costs, $originSkipped non-US or unknown origins excluded; $unavailableFees ASINs without FBA fees. " +
        "$wrongCurrency non-USD, $ambiguousListings ambiguous variants or mixed/uncertain lots, " +
        "$alternativeListings alternative/generic listings skipped, " +
        "$restrictedListings restricted listings skipped. " +
        "$detailSuccesses eBay details retrieved, $detailErrors eBay detail errors, " +
        "Fresh discovery: ${coolingSkipped.size} returning listings skipped (7-day cooldown) · ${retailRejected.size} promotional/unpackaged listings rejected. " +
        "$catalogErrors Amazon catalog errors, " +
        "$pricingErrors Amazon pricing errors, $categoryErrors eBay search errors. $profitDiagnostic " + eligibility.summary() + "." +
        (if (connectionRetries > 0 || connectionPauses > 0)
          " $connectionRetries automatic connection retries, $connectionPauses connection pauses." else "") +
        (if (unpricedOnStop > 0) " $unpricedOnStop discovered matches not priced before scan ended." else "") +
        (if (coverage.isNotEmpty()) " Coverage: " + coverage.entries.joinToString(" · ") { "${it.key} ${it.value}" } + "." else "") +
        (if (config.automatic && queriedStreams.isNotEmpty()) " Keywords: " +
          queriedStreams.take(16).joinToString(" · ") { it.keyword } +
          (if (queriedStreams.size > 16) " · +${queriedStreams.size - 16} more." else ".") else "") +
        (if (historyWarning.isNotBlank()) " $historyWarning." else "") +
        (if (lastError.isNotBlank()) " Last error: $lastError" else "")
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      searchMessage = "Scan failed: ${e.message ?: "Unknown error"}"
    } finally {
      runCatching { refreshTarget() }
      if (config.automatic) runCatching { saveDiscoveryMemory(context, discoveredPages, recentListings) }
      runCatching { recordDiscoveryCooldown(context, verifiedListingKeys) }
      runCatching { persistKnownListingHistory(context, verifiedListingKeys) }
      runCatching { priceStore.close() }
      if (generation == runGeneration) {
        networkPaused = false
        pricingStage = false
      }
    }
  }
}

// A user-started data-sync service, with a visible stop action. The wake lock
// keeps CPU scheduling available with the screen off while work is active.
// No auto-start on boot, no battery-optimization exemption, no infinite retries.
class ScanForegroundService : Service() {
  companion object {
    const val ACTION_START = "com.flipfinder.app.START_SCAN"
    const val ACTION_STOP = "com.flipfinder.app.STOP_SCAN"
    const val ACTION_RESUME = "com.flipfinder.app.RESUME_SCAN"
    private const val ACTIVE_CHANNEL = "flipfinder_scan_active"
    private const val COMPLETE_CHANNEL = "flipfinder_scan_complete"
    private const val ACTIVE_ID = 1201
    private const val COMPLETE_ID = 1202
    // Bound a single run below Android 15's dataSync service time limit.
    private const val MAX_SCAN_MS = 5L * 60L * 60L * 1000L
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var scanJob: Job? = null
  private var notificationJob: Job? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var finished = false
  private var startedForeground = false
  private val notificationManager: NotificationManager
    get() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    notificationManager.createNotificationChannel(NotificationChannel(
      ACTIVE_CHANNEL, "Active scans", NotificationManager.IMPORTANCE_LOW))
    notificationManager.createNotificationChannel(NotificationChannel(
      COMPLETE_CHANNEL, "Scan results", NotificationManager.IMPORTANCE_DEFAULT))
    val power = getSystemService(Context.POWER_SERVICE) as PowerManager
    wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FlipFinder:ActiveScan")
      .apply { setReferenceCounted(false) }
  }

  private fun keepCpuAwake(active: Boolean) {
    val lock = wakeLock ?: return
    if (active && !lock.isHeld) lock.acquire(MAX_SCAN_MS)
    else if (!active && lock.isHeld) lock.release()
  }

  private fun openApp(): PendingIntent = PendingIntent.getActivity(this, 1,
    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

  private fun serviceAction(action: String, id: Int): PendingIntent =
    PendingIntent.getService(this, id, Intent(this, ScanForegroundService::class.java).setAction(action),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

  private fun activeNotification(): Notification {
    val checked = ScanRuntime.scannedCount
    val total = ScanRuntime.candidateCount
    val target = ScanRuntime.activeDealTarget
    val qualified = ScanRuntime.targetQualified
    val totalLabel = if (total > 0) total.toString() else "…"
    val summary = if (target > 0) "$qualified/$target qualifying · $checked checked · round ${ScanRuntime.activeScanRound}"
      else "$checked/$totalLabel checked · ${ScanRuntime.scannerResults.size} matches"
    val progressMax = if (target > 0) target else total.coerceAtLeast(1)
    val progressValue = if (target > 0) qualified else checked
    val builder = Notification.Builder(this, ACTIVE_CHANNEL)
      .setSmallIcon(android.R.drawable.ic_menu_search)
      .setContentTitle(if (ScanRuntime.networkPaused) "FlipFinder scan paused" else "FlipFinder scanning")
      .setContentText(summary)
      .setStyle(Notification.BigTextStyle().bigText("$summary\n${ScanRuntime.searchMessage}"))
      .setContentIntent(openApp())
      .setOnlyAlertOnce(true)
      .setOngoing(true)
      .setVisibility(Notification.VISIBILITY_PRIVATE)
      .setProgress(progressMax, progressValue.coerceIn(0, progressMax),
        ScanRuntime.networkPaused || (target == 0 && (total == 0 || ScanRuntime.pricingStage)))
      .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
        "Stop", serviceAction(ACTION_STOP, 2)).build())
    if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
    if (ScanRuntime.networkPaused) builder.addAction(Notification.Action.Builder(
      android.R.drawable.ic_media_play, "Resume", serviceAction(ACTION_RESUME, 3)).build())
    return builder.build()
  }

  private fun notifySafely(id: Int, notification: Notification) {
    try { notificationManager.notify(id, notification) } catch (_: SecurityException) {
      // Android 13+ notification permission may be denied; service still runs.
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        if (scanJob?.isActive == true || ScanRuntime.pending != null) ScanRuntime.requestStop()
        else stopSelf()
      }
      ACTION_RESUME -> {
        if (scanJob?.isActive == true) {
          ScanRuntime.resume()
          keepCpuAwake(true)
        } else stopSelf()
      }
      ACTION_START -> {
        if (scanJob?.isActive == true) return START_NOT_STICKY
        val config = ScanRuntime.pending
        if (config == null) {
          stopSelf()
          return START_NOT_STICKY
        }
        ScanRuntime.pending = null
        finished = false
        try {
          notificationManager.cancel(COMPLETE_ID)
          if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ACTIVE_ID, activeNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
          } else startForeground(ACTIVE_ID, activeNotification())
          startedForeground = true
          keepCpuAwake(true)
        } catch (e: Exception) {
          ScanRuntime.searchMessage = "Background scan could not start: ${e.message ?: e.javaClass.simpleName}"
          finish(announce = false)
          return START_NOT_STICKY
        }
        notificationJob = serviceScope.launch {
          var previous = ""
          while (ScanRuntime.scanning && !finished) {
            val key = "${ScanRuntime.networkPaused}|${ScanRuntime.scannedCount}|${ScanRuntime.candidateCount}|${ScanRuntime.pricingStage}|${ScanRuntime.scannerResults.size}|${ScanRuntime.targetQualified}|${ScanRuntime.activeScanRound}|${ScanRuntime.searchMessage}"
            if (key != previous) {
              notifySafely(ACTIVE_ID, activeNotification())
              previous = key
            }
            keepCpuAwake(!ScanRuntime.networkPaused)
            delay(1_000L)
          }
        }
        val runId = ScanRuntime.generation
        scanJob = serviceScope.launch {
          try {
            val completed = withTimeoutOrNull(MAX_SCAN_MS) { ScanRuntime.run(applicationContext, config); true }
            if (completed == null) ScanRuntime.searchMessage =
              "Scan reached its 5-hour limit. ${ScanRuntime.scannerResults.size} matches retained."
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            ScanRuntime.searchMessage = "Scan failed: ${e.message ?: e.javaClass.simpleName}"
          } finally {
            if (!finished && ScanRuntime.generation == runId) finish(announce = true)
          }
        }
      }
      else -> stopSelf()
    }
    return START_NOT_STICKY
  }

  private fun finish(announce: Boolean) {
    if (finished) return
    finished = true
    notificationJob?.cancel()
    keepCpuAwake(false)
    ScanRuntime.archive(applicationContext)
    ScanRuntime.end()
    if (startedForeground) {
      stopForeground(STOP_FOREGROUND_REMOVE)
      startedForeground = false
    }
    if (announce) {
      val message = ScanRuntime.searchMessage
      val title = when {
        message.startsWith("Scan finished") -> "FlipFinder scan complete"
        message.startsWith("Scan stopped") -> "FlipFinder scan stopped"
        else -> "FlipFinder scan ended"
      }
      notifySafely(COMPLETE_ID, Notification.Builder(this, COMPLETE_CHANNEL)
        .setSmallIcon(android.R.drawable.ic_menu_search)
        .setContentTitle(title)
        .setContentText(if (ScanRuntime.activeDealTarget > 0)
          "${ScanRuntime.targetQualified}/${ScanRuntime.activeDealTarget} qualifying · ${ScanRuntime.scannedCount} checked"
          else "${ScanRuntime.scannerResults.size} matches · ${ScanRuntime.scannedCount} checked")
        .setStyle(Notification.BigTextStyle().bigText(message))
        .setContentIntent(openApp()).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build())
    }
    stopSelf()
  }

  // API 35: stop promptly if Android exhausts its shared data-sync allowance.
  override fun onTimeout(startId: Int, fgsType: Int) {
    ScanRuntime.searchMessage = "Android background time limit reached. ${ScanRuntime.scannerResults.size} matches retained."
    finish(announce = true)
    scanJob?.cancel()
  }

  override fun onDestroy() {
    if (!finished && ScanRuntime.scanning) {
      ScanRuntime.searchMessage = "Android stopped the scan service. ${ScanRuntime.scannerResults.size} matches retained while the app process is alive."
      ScanRuntime.archive(applicationContext)
      ScanRuntime.end()
    }
    finished = true
    serviceScope.cancel()
    keepCpuAwake(false)
    wakeLock = null
    super.onDestroy()
  }
}

// Fixed, high-contrast dark appearance for the entire FlipFinder UI.
private data class SearchPreset(val id: String, val name: String, val settings: JSONObject)
private fun loadSearchPresets(prefs: android.content.SharedPreferences): List<SearchPreset> =
  runCatching {
    val rows = JSONArray(prefs.getString("presets", "[]") ?: "[]")
    (0 until rows.length()).mapNotNull { i ->
      val row = rows.optJSONObject(i) ?: return@mapNotNull null
      val config = row.optJSONObject("settings") ?: return@mapNotNull null
      val id = row.optString("id")
      val name = row.optString("name")
      if (id.isBlank() || name.isBlank()) null else SearchPreset(id, name, config)
    }.distinctBy { it.id }
  }.getOrDefault(emptyList())

private val HeaderColor = Color.Black
private val accentOptions = listOf("Electric blue", "Ice blue", "Violet", "Teal")
private fun finderAccent(name: String) = when (name) {
  "Ice blue" -> Color(0xFF83D5FF)
  "Violet" -> Color(0xFFB69CFF)
  "Teal" -> Color(0xFF38D6C5)
  else -> Color(0xFF299AFF)
}
private fun flipFinderDarkColors(accent: Color) = darkColorScheme(
  primary = accent, onPrimary = Color.Black,
  primaryContainer = accent.copy(alpha = 0.22f), onPrimaryContainer = Color.White,
  secondary = accent, onSecondary = Color.Black,
  tertiary = Color(0xFF32D77D), onTertiary = Color.Black,
  background = Color.Black, onBackground = Color.White,
  surface = Color(0xFF0D0D0D), onSurface = Color(0xFFF5F5F5),
  surfaceVariant = Color(0xFF141414), onSurfaceVariant = Color(0xFFBFC5CC),
  surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0A),
  surfaceContainer = Color(0xFF101010), surfaceContainerHigh = Color(0xFF141414),
  surfaceContainerHighest = Color(0xFF191919),
  outline = accent, outlineVariant = accent.copy(alpha = 0.45f),
  error = Color(0xFFFF939A), surfaceTint = accent
)

@Composable
private fun FinderCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  OutlinedCard(modifier = modifier, border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
    content = content)
}

@Composable
private fun FlipFinderHeader(onSettings: () -> Unit) {
  Column(Modifier.fillMaxWidth().background(HeaderColor)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
      Text("FlipFinder", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold, maxLines = 1)
      Text("Online Arbitrage", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.titleSmall,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
      IconButton(onClick = onSettings, modifier = Modifier.size(44.dp)) {
        Icon(Icons.Filled.Settings, contentDescription = "Settings",
          tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
  }
}

private enum class FlipFinderPage(val label: String) {
  SCANNER("Scanner"), PRODUCTS("Products"), SAVED("Saved"), TOOLS("Tools")
}

@Composable
private fun FlipFinderBottomBar(page: FlipFinderPage, scanning: Boolean, paused: Boolean,
  onPage: (FlipFinderPage) -> Unit) {
  Column {
    HorizontalDivider()
    NavigationBar(containerColor = HeaderColor, tonalElevation = 0.dp,
      windowInsets = WindowInsets(0, 0, 0, 0)) {
      FlipFinderPage.values().forEach { item ->
        val icon = when (item) {
          FlipFinderPage.SCANNER -> Icons.Filled.List
          FlipFinderPage.PRODUCTS -> Icons.Filled.Search
          FlipFinderPage.SAVED -> Icons.Filled.Bookmark
          FlipFinderPage.TOOLS -> Icons.Filled.Calculate
        }
        val label = if (item == FlipFinderPage.SCANNER && scanning) {
          if (paused) "Paused" else "Scanning"
        } else item.label
        NavigationBarItem(selected = page == item, onClick = { onPage(item) },
          icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
          label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
          alwaysShowLabel = true,
          colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant))
      }
    }
  }
}

@Composable
private fun CompactScanSummary(scanning: Boolean, paused: Boolean, stopping: Boolean,
  pricing: Boolean, checked: Int, candidates: Int, matches: Int, visible: Int,
  message: String, expanded: Boolean, onExpand: () -> Unit,
  dealTarget: Int = 0, qualified: Int = 0, listingCap: Int = 0, round: Int = 0,
  compactSummary: String = "") {
  val finished = message.startsWith("Scan finished")
  val stopped = message.startsWith("Scan stopped")
  val heading = when {
    stopping -> "Stopping scan"
    paused -> "Scan paused"
    scanning && dealTarget > 0 -> "Target scan · round $round"
    scanning -> if (pricing) "Checking prices" else "Scanning"
    finished && dealTarget > 0 && qualified >= dealTarget -> "Deal target reached"
    finished && dealTarget > 0 -> "Scan ended · target unmet"
    finished -> "Scan complete"
    stopped -> "Scan stopped"
    else -> "Scan ended"
  }
  val statusColor = when {
    finished && !scanning && dealTarget > 0 && qualified < dealTarget -> Color(0xFFFBBF24)
    finished && !scanning -> MaterialTheme.colorScheme.tertiary
    paused || stopped || stopping -> Color(0xFFFBBF24)
    scanning -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.error
  }
  FinderCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onExpand),
        verticalAlignment = Alignment.CenterVertically) {
        Text(heading, color = statusColor, style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(if (!scanning && compactSummary.isNotBlank()) "Diagnostics" else "Details",
          style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = if (expanded) "Hide scan details" else "Show scan details")
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val metrics = if (dealTarget > 0) listOf(
          "Qualified" to "$qualified/$dealTarget", "Checked" to "$checked", "Round" to "$round")
          else listOf("Checked" to (if (candidates > 0) "$checked/$candidates" else "$checked"),
            "Matches" to "$matches", "Products" to "$visible")
        for ((label, value) in metrics) {
          Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = MaterialTheme.shapes.small).padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
              maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
      if (scanning && !paused) {
        if (dealTarget > 0)
          LinearProgressIndicator(progress = (qualified.toFloat()/dealTarget).coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth())
        else if (candidates > 0 && !pricing && checked > 0)
          LinearProgressIndicator(progress = (checked.toFloat()/candidates).coerceIn(0f, 1f),
            modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      }
      if (dealTarget > 0 && scanning && !paused)
        Text("$listingCap listings per round · continuing until target", style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (dealTarget > 0 && !scanning && qualified < dealTarget)
        Text("Target not met · $qualified qualifying comparisons retained", color = Color(0xFFFBBF24),
          style = MaterialTheme.typography.labelMedium)
      if (!scanning && compactSummary.isNotBlank()) {
        Text(compactSummary, style = MaterialTheme.typography.bodySmall)
        if (expanded) {
          HorizontalDivider()
          Text(message, style = MaterialTheme.typography.bodySmall)
        }
      } else if (expanded || paused || (!scanning && !finished && !stopped)) {
        Text(message, style = MaterialTheme.typography.bodySmall)
      } else if ((scanning || (dealTarget > 0 && qualified < dealTarget)) && message.isNotBlank()) {
        Text(message.substringBefore("Checked "), style = MaterialTheme.typography.bodySmall,
          maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

// Keep a small local diagnostic if the JVM terminates unexpectedly. Nothing is transmitted,
// and saved deals/settings remain untouched. The native recovery screen avoids Compose.
private object CrashDiagnostics {
  private const val PREFS = "FlipFinderCrashDiagnostics"
  private const val REPORT = "pendingException"
  private var installed = false

  fun install(context: Context) {
    if (installed) return
    installed = true
    val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
      try {
        val report = buildString {
          var issue: Throwable? = error
          repeat(3) {
            val current = issue ?: return@repeat
            appendLine(current.javaClass.name)
            // Exception message is local and selectable; no unrelated logs/device data.
            current.message?.take(600)?.let { appendLine(it) }
            current.stackTrace.take(18).forEach { frame -> appendLine("at $frame") }
            issue = current.cause?.takeIf { cause -> cause !== current }
            appendLine()
          }
        }
        prefs.edit().putString(REPORT, report.take(8000)).commit()
      } catch (_: Throwable) { /* Let Android handle the original crash. */ }
      if (previous != null) previous.uncaughtException(thread, error)
      else android.os.Process.killProcess(android.os.Process.myPid())
    }
  }

  fun pending(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    .getString(REPORT, null)
  fun clear(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(REPORT).commit()
  }
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val context = this
    CrashDiagnostics.install(this)
    val pendingCrash = CrashDiagnostics.pending(this)
    if (pendingCrash != null) {
      showCrashDiagnostic(pendingCrash)
      return
    }
    setContent {
      val themePrefs = remember { context.getSharedPreferences("FlipFinderAppearance", Context.MODE_PRIVATE) }
      var accentName by remember { mutableStateOf(themePrefs.getString("accent", "Electric blue") ?: "Electric blue") }
      val colors = remember(accentName) { flipFinderDarkColors(finderAccent(accentName)) }
      MaterialTheme(colorScheme = colors) {
        val scope = rememberCoroutineScope()
        val notificationPermissionLauncher = rememberLauncherForActivityResult(
          ActivityResultContracts.RequestPermission()) { /* optional; scanning still works if denied */ }
        var savedDeals by remember { mutableStateOf(loadDeals(context).toList()) }

        val prefs = remember { context.getSharedPreferences("FlipFinderSettings", Context.MODE_PRIVATE) }
        fun setting(key: String, default: String): String = prefs.getString(key, default) ?: default

        // Scanner controls
        val adoptHybrid = remember {
          !prefs.getBoolean("hybridPrimaryV1", false) && prefs.getBoolean("automaticMode", true) &&
            prefs.getBoolean("includeQuantityMatches", true) && prefs.getBoolean("adaptiveDiscovery", true) &&
            (!prefs.getBoolean("targetScanMode", false) || prefs.getBoolean("amazonFirst", false)) &&
            (prefs.getBoolean("showCurrentOpportunity", true) ||
              (prefs.getBoolean("scarcityDiscovery", true) && prefs.getBoolean("showNoOffer", true)))
        }
        var automaticMode by remember { mutableStateOf(prefs.getBoolean("automaticMode", true)) }
        var amazonFirst by remember { mutableStateOf(adoptHybrid || prefs.getBoolean("amazonFirst", false)) }
        var hybridDiscovery by remember { mutableStateOf(adoptHybrid || prefs.getBoolean("hybridDiscovery", false)) }
        var marketSweep by remember { mutableStateOf(prefs.getBoolean("marketSweepV1", false)) }
        var valueFirst by remember { mutableStateOf(prefs.getBoolean("valueFirstV1", false)) }
        var advancedDirectionExpanded by remember { mutableStateOf(false) }
        var productSearch by remember { mutableStateOf(setting("productSearch", "")) }
        var selectedCategories by remember {
          mutableStateOf((prefs.getStringSet("selectedCategories", productCategories.toSet())
            ?: productCategories.toSet()).intersect(productCategories.toSet()))
        }
        val scanning = ScanRuntime.scanning
        val stopRequested = ScanRuntime.stopRequested
        val networkPaused = ScanRuntime.networkPaused
        val searchMessage = ScanRuntime.searchMessage
        val scannerResults = ScanRuntime.scannerResults
        var resultDisplayLimit by remember(ScanRuntime.generation) { mutableStateOf(RESULT_DISPLAY_STEP) }
        var resultFreshness by remember(ScanRuntime.generation) { mutableStateOf("All listings") }
        val expandedResults = remember(ScanRuntime.generation) { mutableStateMapOf<String, Boolean>() }
        val expandedListingGroups = remember(ScanRuntime.generation) { mutableStateMapOf<String, Boolean>() }
        var scanLimit by remember { mutableStateOf(prefs.getInt("scanLimit", 10).takeIf { it in hybridScanSizes } ?: 10) }
        var scanSizeMenu by remember { mutableStateOf(false) }
        var targetScanMode by remember { mutableStateOf(prefs.getBoolean("targetScanMode", false)) }
        var targetDealCount by remember { mutableStateOf(prefs.getInt("targetDealCount", 10).takeIf { it in targetDealSizes } ?: 10) }
        var targetRoundSize by remember { mutableStateOf(prefs.getInt("targetListingCap", 500).takeIf { it in targetScanRoundSizes } ?: 500) }
        val scannedCount = ScanRuntime.scannedCount
        val candidateCount = ScanRuntime.candidateCount
        val pricingStage = ScanRuntime.pricingStage
        var matchPriorityFilter by remember {
          mutableStateOf(if (!prefs.getBoolean("hybridPrimaryV1", false)) "All matches"
            else setting("matchPriorityFilter", "All matches"))
        }
        var scannerFee by remember { mutableStateOf(setting("scannerFee", AMAZON_FEE_PERCENT.toString())) }
        var autoReferralFees by remember { mutableStateOf(prefs.getBoolean("autoReferralFees", scannerFee.toDoubleOrNull() == AMAZON_FEE_PERCENT)) }
        var adaptiveDiscovery by remember { mutableStateOf(prefs.getBoolean("adaptiveDiscovery", true)) }
        var scannerOtherCosts by remember { mutableStateOf(setting("scannerOtherCosts", "0")) }
        var deliveryZip by remember { mutableStateOf(setting("deliveryZip", DEFAULT_DELIVERY_ZIP)) }
        var scannerFbaExtra by remember { mutableStateOf(setting("scannerInboundPrep", "0")) }
        var usOriginOnly by remember { mutableStateOf(prefs.getBoolean("usOriginOnly", false)) }
        var scannerFbmExtra by remember { mutableStateOf(setting("scannerFbmExtra", "0")) }
        var showCurrentOpportunity by remember { mutableStateOf(prefs.getBoolean("showCurrentOpportunity", true)) }
        var showHistoricalOpportunity by remember { mutableStateOf(prefs.getBoolean("showHistoricalOpportunity", true)) }
        var showNoOffer by remember { mutableStateOf(prefs.getBoolean("showNoOffer", true)) }
        var historyPeriod by remember { mutableStateOf(HistoryPeriod.values().firstOrNull { it.name == setting("historyPeriod", "D90") } ?: HistoryPeriod.D90) }
        val recordHistory = false // Never record new local price samples automatically.
        var retainLifetime by remember { mutableStateOf(prefs.getBoolean("retainLifetime", false)) }
        var useRankFilter by remember { mutableStateOf(prefs.getBoolean("useRankFilter", false)) }
        var maxRank by remember { mutableStateOf(setting("maxRank", "100000")) }
        var opportunitiesExpanded by remember { mutableStateOf(false) }
        var priceDataMessage by remember { mutableStateOf("") }
        var priceDataBusy by remember { mutableStateOf(false) }
        var confirmAction by remember { mutableStateOf("") }
        var resultsExpanded by remember(ScanRuntime.generation) { mutableStateOf(true) }
        var historyExpanded by remember { mutableStateOf(false) }
        val historyEntryExpanded = remember { mutableStateMapOf<String, Boolean>() }
        var historyDisplayLimit by remember(ScanRuntime.history) { mutableStateOf(RESULT_DISPLAY_STEP) }
        LaunchedEffect(Unit) { ScanRuntime.ensureHistory(context) }
        LaunchedEffect(retainLifetime, scanning) {
          MarketUi.revision++
          if (!retainLifetime && !scanning) {
            val boundary = System.currentTimeMillis() / DAY_MS - 365
            ScanRuntime.scannerResults = ScanRuntime.scannerResults.map { row ->
              row.copy(historicalPrices = row.historicalPrices.filter { it.timestamp / DAY_MS >= boundary })
            }
            // Disk pruning is also performed before every scan/record.
            if (context.noBackupFilesDir.resolve("flipfinder_price_observations.db").exists()) {
              withContext(Dispatchers.IO) {
                runCatching { PriceObservationStore(context).use { db -> db.prune(365) } }
              }
            }
          }
        }
        val scanHistory = ScanRuntime.history

        var useBuyingPriceRange by remember { mutableStateOf(prefs.getBoolean("useBuyingPriceRange", false)) }
        var ebayPriceRange by remember {
          val low = prefs.getFloat("buyingPriceLow", 0f).coerceIn(0f, 500f)
          val high = prefs.getFloat("buyingPriceHigh", 500f).coerceIn(low, 500f)
          mutableStateOf(low..high)
        }
        var useMinimumProfit by remember { mutableStateOf(prefs.getBoolean("useMinimumProfit", false)) }
        var minimumScannerProfit by remember { mutableStateOf(setting("minimumScannerProfit", "10")) }
        var useMinimumLotProfit by remember { mutableStateOf(prefs.getBoolean("useMinimumLotProfit", false)) }
        var minimumLotProfit by remember { mutableStateOf(setting("minimumLotProfit", "25")) }
        var useMinimumMargin by remember { mutableStateOf(prefs.getBoolean("useMinimumMargin", false)) }
        var minimumScannerMargin by remember { mutableStateOf(setting("minimumScannerMargin", "20")) }
        var requireBothFilters by remember { mutableStateOf(prefs.getBoolean("requireBothFilters", true)) }

        var includeQuantityMatches by remember { mutableStateOf(prefs.getBoolean("includeQuantityMatches", true)) }
        var quantityOnly by remember { mutableStateOf(prefs.getBoolean("quantityOnly", false) && includeQuantityMatches) }
        var scannerSort by remember {
          mutableStateOf(ScannerSort.values().firstOrNull { it.name == setting("scannerSort", "PROFIT") }
            ?: ScannerSort.PROFIT)
        }
        var scannerSortDescending by remember { mutableStateOf(prefs.getBoolean("scannerSortDescending", true)) }
        var sortMenuExpanded by remember { mutableStateOf(false) }
        var categoriesExpanded by remember { mutableStateOf(false) }
        var filtersExpanded by remember { mutableStateOf(false) }
        var scanRulesExpanded by remember { mutableStateOf(false) }
        var savedFiltersExpanded by remember { mutableStateOf(false) }
        var scarcityDiscovery by remember { mutableStateOf(prefs.getBoolean("scarcityDiscovery", true)) }
        var amazonSearchExpanded by remember { mutableStateOf(false) }
        var calculatorExpanded by remember { mutableStateOf(false) }
        var bulkExpanded by remember { mutableStateOf(false) }
        var dashboardExpanded by remember { mutableStateOf(false) }
        var savedExpanded by remember { mutableStateOf(false) }
        var scanSummaryExpanded by remember(ScanRuntime.generation, scanning) { mutableStateOf(false) }
        var activePage by remember { mutableStateOf(FlipFinderPage.SCANNER) }
        var settingsOpen by remember { mutableStateOf(false) }
        val scannerScroll = rememberScrollState()
        val productScroll = rememberScrollState()
        val savedScroll = rememberScrollState()
        val toolsScroll = rememberScrollState()
        val pageStateHolder = rememberSaveableStateHolder()
        var productsVisited by remember { mutableStateOf(false) }
        var toolsVisited by remember { mutableStateOf(false) }
        var savedVisited by remember { mutableStateOf(false) }
        fun openPage(page: FlipFinderPage) {
          if (page == FlipFinderPage.PRODUCTS && !productsVisited) {
            productsVisited = true
            amazonSearchExpanded = true
          }
          if (page == FlipFinderPage.TOOLS && !toolsVisited) {
            toolsVisited = true
            calculatorExpanded = true
          }
          if (page == FlipFinderPage.SAVED && !savedVisited) {
            savedVisited = true
            dashboardExpanded = false
            savedExpanded = true
          }
          activePage = page
        }
        fun openCalculator() {
          openPage(FlipFinderPage.TOOLS)
          calculatorExpanded = true
          scope.launch { toolsScroll.scrollTo(0) }
        }
        val activeScroll = when (activePage) {
          FlipFinderPage.SCANNER -> scannerScroll
          FlipFinderPage.PRODUCTS -> productScroll
          FlipFinderPage.SAVED -> savedScroll
          FlipFinderPage.TOOLS -> toolsScroll
        }
        BackHandler(enabled = activePage != FlipFinderPage.SCANNER && !settingsOpen) {
          activePage = FlipFinderPage.SCANNER
        }

        // Manual Amazon search and price lookup
        var amazonSearchQuery by remember { mutableStateOf("") }
        var amazonProducts by remember { mutableStateOf(listOf<AmazonProduct>()) }
        var amazonSearching by remember { mutableStateOf(false) }
        var amazonSearchMessage by remember { mutableStateOf("") }
        var selectedAmazonAsin by remember { mutableStateOf("") }
        var amazonPriceLoading by remember { mutableStateOf(false) }
        var amazonPriceMessage by remember { mutableStateOf("") }
        var amazonPriceResult by remember { mutableStateOf<AmazonPriceResult?>(null) }
        val manualOffers = remember { mutableStateMapOf<String, AmazonPriceResult>() }
        val manualOfferMessages = remember { mutableStateMapOf<String, String>() }
        var manualLoadingAsin by remember { mutableStateOf("") }
        var importProduct by remember { mutableStateOf<AmazonProduct?>(null) }
        var importText by remember { mutableStateOf("") }
        var importMessage by remember { mutableStateOf("") }
        fun loadManualOffers(product: AmazonProduct) {
          if (scanning || amazonPriceLoading || amazonSearching || priceDataBusy) return
          val record = recordHistory
          val retention = if (retainLifetime) null else 365
          amazonPriceLoading = true
          manualLoadingAsin = product.asin
          manualOfferMessages[product.asin] = "Loading offers…"
          scope.launch {
            try {
              val result = fetchAmazonPrice(product.asin) { manualOfferMessages[product.asin] = it }
              manualOffers[product.asin] = result
              manualOfferMessages[product.asin] = ""
              if (record) {
                val failure = withContext(Dispatchers.IO) {
                  runCatching { PriceObservationStore(context).use {
                    it.recordSnapshot(product.asin.uppercase(Locale.US), result, product, retention)
                  } }.exceptionOrNull()
                }
                if (failure != null) manualOfferMessages[product.asin] = "Could not record history."
              }
              MarketUi.revision++
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { manualOfferMessages[product.asin] = "Offer lookup failed: ${e.message}" }
            finally { amazonPriceLoading = false; manualLoadingAsin = "" }
          }
        }

        // Calculator fields
        var dealName by remember { mutableStateOf("") }
        var dealCategory by remember { mutableStateOf("Other") }
        var ebayPrice by remember { mutableStateOf("") }
        var amazonPrice by remember { mutableStateOf("") }
        var shipping by remember { mutableStateOf("0") }
        var feePercent by remember { mutableStateOf("15") }
        var calculatorFbaQuote by remember { mutableStateOf<FbaFeeQuote?>(null) }
        var calculatorFeeLoading by remember { mutableStateOf(false) }
        var calculatorFeeMessage by remember { mutableStateOf("") }
        var otherCosts by remember { mutableStateOf("0") }
        var ebayUrl by remember { mutableStateOf("") }
        var amazonUrl by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var dealStatus by remember { mutableStateOf("Watching") }
        var saveMessage by remember { mutableStateOf("") }

        // Saved-deal filters
        var filterMinimumProfit by remember { mutableStateOf(setting("filterMinimumProfit", "0")) }
        var filterMinimumROI by remember { mutableStateOf(setting("filterMinimumROI", "0")) }
        var filterCategory by remember { mutableStateOf(setting("filterCategory", "All Categories")) }
        var sortDescending by remember { mutableStateOf(prefs.getBoolean("savedSortDescending", true)) }
        var targetProfit by remember { mutableStateOf(setting("targetProfit", "10")) }

        // Persist preferences after successful composition, including values for disabled filters.
        // Live scans and result cards are not restored as settings.
        val settingsSnapshot: List<Any> = listOf(
          automaticMode, amazonFirst, hybridDiscovery, marketSweep, valueFirst, productSearch, selectedCategories, scanLimit, matchPriorityFilter,
          targetScanMode, targetDealCount, targetRoundSize,
          scannerFee, scannerOtherCosts, autoReferralFees, adaptiveDiscovery, quantityOnly, useBuyingPriceRange, ebayPriceRange.start,
          ebayPriceRange.endInclusive, useMinimumProfit, minimumScannerProfit, useMinimumLotProfit, minimumLotProfit,
          useMinimumMargin, minimumScannerMargin, requireBothFilters, includeQuantityMatches,
          scannerSort, scannerSortDescending, filterMinimumProfit, filterMinimumROI,
          filterCategory, sortDescending, targetProfit, scannerFbaExtra, scannerFbmExtra, deliveryZip, usOriginOnly,
          showCurrentOpportunity, showHistoricalOpportunity, showNoOffer, historyPeriod,
          recordHistory, retainLifetime, useRankFilter, maxRank, scarcityDiscovery
        )
        val lastSavedSnapshot = remember { arrayOfNulls<List<Any>>(1) }
        SideEffect {
          if (lastSavedSnapshot[0] != settingsSnapshot) {
            prefs.edit()
              .putBoolean("hybridPrimaryV1", true)
              .putBoolean("automaticMode", automaticMode)
              .putBoolean("amazonFirst", amazonFirst)
              .putBoolean("hybridDiscovery", hybridDiscovery)
              .putBoolean("marketSweepV1", marketSweep)
              .putBoolean("valueFirstV1", valueFirst)
              .putString("productSearch", productSearch)
              .putStringSet("selectedCategories", selectedCategories.toSet())
              .putInt("scanLimit", scanLimit)
              .putBoolean("targetScanMode", targetScanMode)
              .putInt("targetDealCount", targetDealCount)
              .putInt("targetListingCap", targetRoundSize)
              .putString("matchPriorityFilter", matchPriorityFilter)
              .putString("scannerFee", scannerFee)
              .putBoolean("autoReferralFees", autoReferralFees)
              .putBoolean("adaptiveDiscovery", adaptiveDiscovery)
              .putBoolean("quantityOnly", quantityOnly)
              .putString("scannerOtherCosts", scannerOtherCosts)
              .putBoolean("useBuyingPriceRange", useBuyingPriceRange)
              .putFloat("buyingPriceLow", ebayPriceRange.start)
              .putFloat("buyingPriceHigh", ebayPriceRange.endInclusive)
              .putBoolean("useMinimumProfit", useMinimumProfit)
              .putString("minimumScannerProfit", minimumScannerProfit)
              .putBoolean("useMinimumLotProfit", useMinimumLotProfit)
              .putString("minimumLotProfit", minimumLotProfit)
              .putBoolean("useMinimumMargin", useMinimumMargin)
              .putString("minimumScannerMargin", minimumScannerMargin)
              .putBoolean("requireBothFilters", requireBothFilters)
              .putBoolean("includeQuantityMatches", includeQuantityMatches)
              .putString("scannerSort", scannerSort.name)
              .putBoolean("scannerSortDescending", scannerSortDescending)
              .putString("filterMinimumProfit", filterMinimumProfit)
              .putString("filterMinimumROI", filterMinimumROI)
              .putString("filterCategory", filterCategory)
              .putBoolean("savedSortDescending", sortDescending)
              .putString("targetProfit", targetProfit)
              .putString("deliveryZip", deliveryZip)
              .putString("scannerInboundPrep", scannerFbaExtra)
              .putBoolean("usOriginOnly", usOriginOnly)
              .putString("scannerFbmExtra", scannerFbmExtra)
              .putBoolean("showCurrentOpportunity", showCurrentOpportunity)
              .putBoolean("showHistoricalOpportunity", showHistoricalOpportunity)
              .putBoolean("showNoOffer", showNoOffer)
              .putString("historyPeriod", historyPeriod.name)
              .putBoolean("recordHistory", recordHistory)
              .putBoolean("retainLifetime", retainLifetime)
              .putBoolean("useRankFilter", useRankFilter)
              .putString("maxRank", maxRank)
              .putBoolean("scarcityDiscovery", scarcityDiscovery)
              .apply()
            lastSavedSnapshot[0] = settingsSnapshot
          }
        }

        val presetPrefs = remember { context.getSharedPreferences("FlipFinderSearchPresets", Context.MODE_PRIVATE) }
        var presets by remember { mutableStateOf(loadSearchPresets(presetPrefs)) }
        var activePresetId by remember { mutableStateOf(presetPrefs.getString("active", "") ?: "") }
        var presetMenu by remember { mutableStateOf(false) }
        var managePresets by remember { mutableStateOf(false) }
        var presetAction by remember { mutableStateOf("") }
        var presetTarget by remember { mutableStateOf<SearchPreset?>(null) }
        var presetName by remember { mutableStateOf("") }
        var presetError by remember { mutableStateOf("") }
        fun capturePreset(): JSONObject = JSONObject()
            .put("automaticMode", automaticMode)
            .put("amazonFirst", amazonFirst)
            .put("hybridDiscovery", hybridDiscovery)
            .put("marketSweepV1", marketSweep)
            .put("valueFirstV1", valueFirst)
            .put("productSearch", productSearch)
            .put("selectedCategories", JSONArray(selectedCategories.sorted()))
            .put("scanLimit", scanLimit)
            .put("targetScanMode", targetScanMode)
            .put("targetDealCount", targetDealCount)
            .put("targetListingCap", targetRoundSize)
            .put("matchPriorityFilter", matchPriorityFilter)
            .put("scannerFee", scannerFee)
            .put("autoReferralFees", autoReferralFees)
            .put("adaptiveDiscovery", adaptiveDiscovery)
            .put("quantityOnly", quantityOnly)
            .put("scannerOtherCosts", scannerOtherCosts)
            .put("useBuyingPriceRange", useBuyingPriceRange)
            .put("buyingPriceLow", ebayPriceRange.start.toDouble())
            .put("buyingPriceHigh", ebayPriceRange.endInclusive.toDouble())
            .put("useMinimumProfit", useMinimumProfit)
            .put("minimumScannerProfit", minimumScannerProfit)
            .put("useMinimumLotProfit", useMinimumLotProfit)
            .put("minimumLotProfit", minimumLotProfit)
            .put("useMinimumMargin", useMinimumMargin)
            .put("minimumScannerMargin", minimumScannerMargin)
            .put("requireBothFilters", requireBothFilters)
            .put("includeQuantityMatches", includeQuantityMatches)
            .put("scannerSort", scannerSort.name)
            .put("scannerSortDescending", scannerSortDescending)
            .put("deliveryZip", deliveryZip)
            .put("scannerInboundPrep", scannerFbaExtra)
            .put("usOriginOnly", usOriginOnly)
            .put("scannerFbmExtra", scannerFbmExtra)
            .put("showCurrentOpportunity", showCurrentOpportunity)
            .put("showHistoricalOpportunity", showHistoricalOpportunity)
            .put("showNoOffer", showNoOffer)
            .put("historyPeriod", historyPeriod.name)
            .put("useRankFilter", useRankFilter)
            .put("maxRank", maxRank)
            .put("scarcityDiscovery", scarcityDiscovery)
        fun applyPreset(preset: SearchPreset) {
          val value = preset.settings
          automaticMode = value.optBoolean("automaticMode", automaticMode)
          amazonFirst = value.optBoolean("amazonFirst", amazonFirst)
          hybridDiscovery = value.optBoolean("hybridDiscovery", hybridDiscovery)
          marketSweep = value.optBoolean("marketSweepV1", false)
          valueFirst = value.optBoolean("valueFirstV1", false)
          if (valueFirst) { hybridDiscovery = false; marketSweep = false; CloudIntelligence.updateDatabaseOnlyMode(false) }
          productSearch = value.optString("productSearch", productSearch)
          value.optJSONArray("selectedCategories")?.let { items ->
            selectedCategories = (0 until items.length()).map { items.optString(it) }.toSet().intersect(productCategories.toSet())
          }
          scanLimit = value.optInt("scanLimit", scanLimit).takeIf { it in hybridScanSizes } ?: scanLimit
          targetScanMode = value.optBoolean("targetScanMode", targetScanMode)
          targetDealCount = value.optInt("targetDealCount", targetDealCount).takeIf { it in targetDealSizes } ?: targetDealCount
          targetRoundSize = value.optInt("targetListingCap", targetRoundSize).takeIf { it in targetScanRoundSizes } ?: targetRoundSize
          matchPriorityFilter = value.optString("matchPriorityFilter", matchPriorityFilter)
          scannerFee = value.optString("scannerFee", scannerFee)
          autoReferralFees = value.optBoolean("autoReferralFees", autoReferralFees)
          adaptiveDiscovery = value.optBoolean("adaptiveDiscovery", adaptiveDiscovery)
          quantityOnly = value.optBoolean("quantityOnly", quantityOnly)
          scannerOtherCosts = value.optString("scannerOtherCosts", scannerOtherCosts)
          useBuyingPriceRange = value.optBoolean("useBuyingPriceRange", useBuyingPriceRange)
          useMinimumProfit = value.optBoolean("useMinimumProfit", useMinimumProfit)
          minimumScannerProfit = value.optString("minimumScannerProfit", minimumScannerProfit)
          useMinimumLotProfit = value.optBoolean("useMinimumLotProfit", useMinimumLotProfit)
          minimumLotProfit = value.optString("minimumLotProfit", minimumLotProfit)
          useMinimumMargin = value.optBoolean("useMinimumMargin", useMinimumMargin)
          minimumScannerMargin = value.optString("minimumScannerMargin", minimumScannerMargin)
          requireBothFilters = value.optBoolean("requireBothFilters", requireBothFilters)
          includeQuantityMatches = value.optBoolean("includeQuantityMatches", includeQuantityMatches)
          scannerSort = ScannerSort.values().firstOrNull { it.name == value.optString("scannerSort") } ?: scannerSort
          scannerSortDescending = value.optBoolean("scannerSortDescending", scannerSortDescending)
          deliveryZip = value.optString("deliveryZip", deliveryZip)
          scannerFbaExtra = value.optString("scannerInboundPrep", scannerFbaExtra)
          usOriginOnly = value.optBoolean("usOriginOnly", usOriginOnly)
          scannerFbmExtra = value.optString("scannerFbmExtra", scannerFbmExtra)
          showCurrentOpportunity = value.optBoolean("showCurrentOpportunity", showCurrentOpportunity)
          showHistoricalOpportunity = value.optBoolean("showHistoricalOpportunity", showHistoricalOpportunity)
          showNoOffer = value.optBoolean("showNoOffer", showNoOffer)
          historyPeriod = HistoryPeriod.values().firstOrNull { it.name == value.optString("historyPeriod") } ?: historyPeriod
          useRankFilter = value.optBoolean("useRankFilter", useRankFilter)
          maxRank = value.optString("maxRank", maxRank)
          scarcityDiscovery = value.optBoolean("scarcityDiscovery", scarcityDiscovery)
          val low = value.optDouble("buyingPriceLow", ebayPriceRange.start.toDouble()).toFloat().coerceIn(0f, 500f)
          val high = value.optDouble("buyingPriceHigh", ebayPriceRange.endInclusive.toDouble()).toFloat().coerceIn(low, 500f)
          ebayPriceRange = low..high
          if (!includeQuantityMatches) quantityOnly = false
          activePresetId = preset.id
          presetPrefs.edit().putString("active", preset.id).apply()
        }
        fun persistPresets(updated: List<SearchPreset>) {
          presets = updated
          presetPrefs.edit().putString("presets", JSONArray(updated.map {
            JSONObject().put("id", it.id).put("name", it.name).put("settings", it.settings)
          }).toString()).apply()
        }
        fun openPresetAction(action: String, target: SearchPreset? = null) {
          presetAction = action
          presetTarget = target
          presetName = when (action) {
            "duplicate" -> target?.name.orEmpty() + " copy"
            "rename" -> target?.name.orEmpty()
            else -> ""
          }
          presetError = ""
        }
        val activePreset = presets.firstOrNull { it.id == activePresetId }
        val presetModified = activePreset != null && activePreset.settings.toString() != capturePreset().toString()

        // Bulk entry
        var bulkText by remember { mutableStateOf("") }
        var bulkMessage by remember { mutableStateOf("") }

        // Edit/delete
        var editingDeal by remember { mutableStateOf<Deal?>(null) }
        var editName by remember { mutableStateOf("") }
        var editCategory by remember { mutableStateOf("Other") }
        var editEbay by remember { mutableStateOf("") }
        var editAmazon by remember { mutableStateOf("") }
        var editShipping by remember { mutableStateOf("") }
        var editFee by remember { mutableStateOf("15") }
        var editOther by remember { mutableStateOf("0") }
        var editEbayUrl by remember { mutableStateOf("") }
        var editAmazonUrl by remember { mutableStateOf("") }
        var editNotes by remember { mutableStateOf("") }
        var editStatus by remember { mutableStateOf("Watching") }
        var editMessage by remember { mutableStateOf("") }
        var deleteDeal by remember { mutableStateOf<Deal?>(null) }

        // CSV export
        var csvContent by remember { mutableStateOf("") }
        var exportMessage by remember { mutableStateOf("") }
        val csvLauncher = rememberLauncherForActivityResult(
          ActivityResultContracts.CreateDocument("text/csv")
        ) { uri ->
          if (uri != null) {
            try {
              val stream = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Could not open file.")
              stream.bufferedWriter().use { it.write(csvContent) }
              exportMessage = "CSV file exported."
            } catch (e: Exception) {
              exportMessage = "Export failed: ${e.message}"
            }
          }
        }

        fun persist(updated: List<Deal>) {
          savedDeals = updated.toList()
          saveDeals(context, savedDeals)
        }

        fun isDuplicate(candidate: Deal): Boolean = savedDeals.any { sameSavedDeal(it, candidate) }

        fun saveScanDeal(candidate: Deal) {
          if (isDuplicate(candidate)) {
            Toast.makeText(context, "Deal already saved", Toast.LENGTH_SHORT).show()
          } else {
            persist(savedDeals + candidate)
            Toast.makeText(context, "Deal saved", Toast.LENGTH_SHORT).show()
          }
        }

        val currentEbay = nonnegative(ebayPrice)
        val currentAmazon = nonnegative(amazonPrice)
        val currentShipping = nonnegative(shipping)
        val enteredFee = validFee(feePercent)
        val activeCalculatorFba = calculatorFbaQuote?.takeIf { q ->
          currentAmazon != null && q.asin == selectedAmazonAsin && feeCents(q.price) == feeCents(currentAmazon)
        }
        val staleCalculatorFba = calculatorFbaQuote != null && activeCalculatorFba == null
        val currentFee = activeCalculatorFba?.let { (it.total / (currentAmazon ?: it.price) * 100.0).coerceIn(0.0, 100.0) }
          ?: enteredFee
        val currentOther = nonnegative(otherCosts)?.let { amount ->
          amount + (activeCalculatorFba?.let { (it.total - (currentAmazon ?: it.price) * (currentFee ?: 0.0) / 100.0).coerceAtLeast(0.0) } ?: 0.0)
        }
        val currentTarget = finiteNumber(targetProfit)
        val calculatorValid = currentEbay != null && currentAmazon != null &&
          currentShipping != null && currentFee != null && currentOther != null && !staleCalculatorFba

        val calculatorDeal = Deal(
          dealName, currentEbay ?: 0.0, currentAmazon ?: 0.0,
          currentShipping ?: 0.0, currentFee ?: AMAZON_FEE_PERCENT,
          currentOther ?: 0.0, dealCategory, ebayUrl, amazonUrl, notes, dealStatus
        )

        val filteredDeals = savedDeals.filter { deal ->
          (!deal.estimateAvailable || (deal.profit >= (finiteNumber(filterMinimumProfit) ?: 0.0) &&
            deal.roi >= (finiteNumber(filterMinimumROI) ?: 0.0))) &&
            (filterCategory == "All Categories" || deal.category == filterCategory)
        }.let {
          val priced = it.filter { d -> d.estimateAvailable }
          val unpriced = it.filterNot { d -> d.estimateAvailable }
          (if (sortDescending) priced.sortedByDescending { d -> d.profit }
          else priced.sortedBy { d -> d.profit }) + unpriced
        }

        val wideHybridSelected = amazonFirst && hybridDiscovery && automaticMode && includeQuantityMatches && adaptiveDiscovery
        val allowedScanSizes = if (valueFirst) listOf(100, 200, 300, 500) else if (wideHybridSelected) hybridScanSizes else scanSizes
        val effectiveScanLimit = scanLimit.takeIf { it in allowedScanSizes } ?: scanSizes.last()
        val currentCriteria = ResultCriteria(useBuyingPriceRange, ebayPriceRange, useMinimumProfit, minimumScannerProfit,
          useMinimumMargin, minimumScannerMargin, requireBothFilters, matchPriorityFilter, includeQuantityMatches,
          showCurrentOpportunity, showHistoricalOpportunity, showNoOffer, historyPeriod, useRankFilter, maxRank, quantityOnly,
          useMinimumLotProfit, minimumLotProfit, scarcityDiscovery)

        var eligibilityRevision by remember { mutableStateOf(0) }
        LaunchedEffect(scannerResults) {
          val now = System.currentTimeMillis()
          val expiries = scannerResults.map { it.sellerEligibility.expiresAt }.filter { it > now }.distinct().sorted()
          for (expiry in expiries) {
            delay((expiry - System.currentTimeMillis() + 50L).coerceAtLeast(1L))
            eligibilityRevision++
          }
        }
        val visibleScannerResults = remember(scannerResults, eligibilityRevision, useBuyingPriceRange, ebayPriceRange,
          useMinimumProfit, minimumScannerProfit, useMinimumLotProfit, minimumLotProfit, useMinimumMargin, minimumScannerMargin,
          requireBothFilters, matchPriorityFilter, includeQuantityMatches, quantityOnly, scannerSort, scannerSortDescending,
          showCurrentOpportunity, showHistoricalOpportunity, showNoOffer, historyPeriod, useRankFilter, maxRank, scarcityDiscovery,
          resultFreshness, ScanRuntime.generation) {
          val results = selectResults(scannerResults, currentCriteria).filter { result ->
            when (resultFreshness) {
              "First seen only" -> !ScanRuntime.previouslySeen(listingKey(result.ebay))
              "Returning only" -> ScanRuntime.previouslySeen(listingKey(result.ebay))
              else -> true
            }
          }
          fun orderedNumeric(selector: (ScannerDeal) -> Double): List<ScannerDeal> {
            val priced = results.filter { it.hasEstimate }
            return (if (scannerSortDescending) priced.sortedByDescending(selector) else priced.sortedBy(selector)) +
              results.filterNot { it.hasEstimate }
          }
          when (scannerSort) {
            ScannerSort.PROFIT -> orderedNumeric { it.profitPerSale }
            ScannerSort.TOTAL_LOT_PROFIT -> orderedNumeric { it.cashSurplus }
            ScannerSort.REVIEW_SCORE -> orderedNumeric { it.reviewScore.toDouble() }
            ScannerSort.RANK -> {
              val ranked = results.filter { it.amazon.rank != null }
              val ordered = if (scannerSortDescending) ranked.sortedByDescending { it.amazon.rank }
                else ranked.sortedBy { it.amazon.rank }
              ordered + results.filter { it.amazon.rank == null }
            }
            ScannerSort.NAME -> if (scannerSortDescending) results.sortedByDescending { it.amazon.title.lowercase(Locale.US) }
              else results.sortedBy { it.amazon.title.lowercase(Locale.US) }
            ScannerSort.BUYING_PRICE -> if (scannerSortDescending) results.sortedByDescending { it.buyingTotal }
              else results.sortedBy { it.buyingTotal }
            ScannerSort.MARGIN -> orderedNumeric { it.margin }
            ScannerSort.ROI -> orderedNumeric { it.roi }
            ScannerSort.MATCH_PRIORITY -> if (scannerSortDescending)
              results.sortedWith(compareByDescending<ScannerDeal> { it.matchConfidence.priority }.thenByDescending { it.hasEstimate }.thenByDescending { it.profitPerSale })
              else results.sortedWith(compareBy<ScannerDeal> { it.matchConfidence.priority }.thenByDescending { it.hasEstimate }.thenByDescending { it.profitPerSale })
          }
        }


        // Keep the sorted order of each group and all individual eBay comparisons.
        // The first result under the active sort represents each Amazon ASIN.
        val visibleScannerGroups = remember(visibleScannerResults) {
          visibleScannerResults.groupBy { it.amazon.asin }.values.map { group ->
            group.sortedBy { if (it.hasEstimate) 0 else 1 }
          }.sortedBy { group -> if (group.any { it.hasEstimate }) 0 else 1 }
        }

        // Header is outside the scroll container and remains visible at all times.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
          Column(Modifier.fillMaxSize().background(HeaderColor).safeDrawingPadding().pointerInput(Unit) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
              MarketUi.activeChart = null
            }
          }) {
            FlipFinderHeader(onSettings = { settingsOpen = true })
            Box(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
              // Each page has an independent scroll position and remembered disclosures.
              pageStateHolder.SaveableStateProvider(activePage.name) {
                SelectionContainer {
                  Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(activeScroll)
                      .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                  ) {
                    when (activePage) {
                      FlipFinderPage.SCANNER -> {

                  // -----------------------------------------------------
                  // DEAL SCANNER
                  // -----------------------------------------------------
                  FinderCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Search", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { openPresetAction("create") }, enabled = !scanning) { Text("Save preset") }
                  }
                  Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { presetMenu = true }, enabled = !scanning, modifier = Modifier.fillMaxWidth()) {
                      Text((activePreset?.name ?: "Custom search") + if (presetModified) " (modified)" else "",
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                      Icon(Icons.Filled.ExpandMore, contentDescription = "Open saved presets")
                    }
                    DropdownMenu(expanded = presetMenu, onDismissRequest = { presetMenu = false },
                      modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)) {
                      DropdownMenuItem(text = { Text("Custom search") }, onClick = {
                        activePresetId = ""; presetPrefs.edit().remove("active").apply(); presetMenu = false
                      })
                      presets.forEach { preset ->
                        DropdownMenuItem(text = { Text(preset.name) }, onClick = { applyPreset(preset); presetMenu = false })
                      }
                      DropdownMenuItem(text = { Text("Manage presets") }, onClick = { presetMenu = false; managePresets = true })
                    }
                  }
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    RadioButton(automaticMode, { automaticMode = true }, enabled = !scanning)
                    Text("Automatic")
                    Spacer(Modifier.weight(1f))
                    RadioButton(!automaticMode, {
                      automaticMode = false
                      // Hybrid is automatic. The keyword path remains available
                      // via Amazon-first, with its exact ASIN search support.
                      if (hybridDiscovery || valueFirst) { amazonFirst = true; hybridDiscovery = false; marketSweep = false; valueFirst = false }
                    }, enabled = !scanning)
                    Text("Keyword")
                  }
                  FinderCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      val direction = if (amazonFirst && valueFirst) "Value-First" else if (amazonFirst && hybridDiscovery && marketSweep) "Market Sweep" else if (amazonFirst && hybridDiscovery) "Hybrid" else if (amazonFirst) "Amazon-first" else "eBay-first"
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        CompactHeader("Search engine", advancedDirectionExpanded,
                          { advancedDirectionExpanded = !advancedDirectionExpanded }, direction, Modifier.weight(1f))
                        HelpTip("Search engine", "Market Sweep is a separate automatic supply-led engine: category-wide and broad-intent inventory searches across price bands, with 60% of search pages allocated to supply, automatic keyword recovery, a bounded evidence-ranked verification reserve, and the existing identity/fee checks. Hybrid is the main automatic engine. It combines Amazon-led search, independent eBay-led lots/wholesale/clearance/closeout and optional due database products. Starts with 25% of the existing search-page budget for eBay-led discovery, then learns from newly discovered qualifying medium/high results in comparable complete runs. Low remains review only. Database-only and explicit profiles remain isolated. Standalone directions remain available for controlled testing and keyword/target scans.")
                      }
                      if (direction == "Hybrid" && !advancedDirectionExpanded)
                        Text("Amazon-led + eBay-led · database when enabled", style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.primary)
                      if (direction == "Market Sweep" && !advancedDirectionExpanded)
                        Text("Category & price-band discovery · 60% supply-led",style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.primary)
                      if (direction == "Value-First" && !advancedDirectionExpanded)
                        Text("Live Amazon price + fees → exact eBay searches", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                      if (direction != "Hybrid" && direction != "Market Sweep" && direction != "Value-First")
                        TextButton(onClick = {
                          automaticMode = true; amazonFirst = true; hybridDiscovery = true; marketSweep = false; valueFirst = false
                          includeQuantityMatches = true; adaptiveDiscovery = true
                        }, enabled = !scanning) { Text("Use Hybrid") }
                      if (advancedDirectionExpanded) {
                        Text("Advanced direction", style = MaterialTheme.typography.labelMedium)
                        CompactDropdown(direction, listOf("Hybrid", "Market Sweep", "Value-First", "Amazon-first", "eBay-first"), {
                          amazonFirst = it != "eBay-first"
                          marketSweep = it == "Market Sweep"
                          valueFirst = it == "Value-First"
                          hybridDiscovery = it == "Hybrid" || marketSweep
                          if ((marketSweep || valueFirst) && scanLimit < 100) scanLimit = 100
                          if (valueFirst) {
                            if (scanLimit !in listOf(100, 200, 300, 500)) scanLimit = 100
                            selectedCategories = productCategories.toSet()
                            CloudIntelligence.updateDatabaseOnlyMode(false)
                          }
                          if (hybridDiscovery || valueFirst) {
                            automaticMode = true; includeQuantityMatches = true; adaptiveDiscovery = true
                          }
                        }, enabled = !scanning)
                        Text("Value-First uses due discovery profiles and live FBA economics before searching eBay by exact barcode/model with price ceilings. Requires a connected database and all categories. Market Sweep remains available for broad inventory discovery.", style = MaterialTheme.typography.labelSmall)
                      }
                    }
                  }
                  if (!automaticMode) {
                    OutlinedTextField(productSearch, { productSearch = it },
                      label = { Text(if (amazonFirst) "Amazon keyword or B0 ASIN" else "Product name or keyword") }, singleLine = true,
                      modifier = Modifier.fillMaxWidth(), enabled = !scanning,
                      trailingIcon = {
                        if (productSearch.isNotEmpty()) {
                          IconButton(onClick = { productSearch = "" }, enabled = !scanning) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear keyword")
                          }
                        }
                      })
                  } else {
                    FinderCard(Modifier.fillMaxWidth()) {
                      Column(Modifier.padding(horizontal = 10.dp, vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          CompactHeader("Choose categories", categoriesExpanded, { categoriesExpanded = !categoriesExpanded },
                            "${selectedCategories.size}/${productCategories.size}", Modifier.weight(1f))
                          HelpTip("Automatic search", "Rotates category order and keyword streams across searches. Remembers partially and fully explored pages and skips recently checked listings for 24 hours. Quantity mode includes bulk terms. Manual keyword searches do not use this memory. Each scan samples the catalog.")
                        }
                        if (categoriesExpanded) {
                          HorizontalDivider()
                          CompactCheck("Select all categories", selectedCategories.size == productCategories.size, {
                            selectedCategories = if (it) productCategories.toSet() else emptySet()
                          }, enabled = !scanning)
                          productCategories.forEach { category ->
                            CompactCheck(category, category in selectedCategories, { checked ->
                              selectedCategories = if (checked) selectedCategories + category else selectedCategories - category
                            }, enabled = !scanning)
                          }
                        }
                      }
                    }
                  }
                  FinderCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      CompactHeader("Scan filters", scanRulesExpanded, { scanRulesExpanded = !scanRulesExpanded },
                        "$effectiveScanLimit · ${if (matchPriorityFilter == "Medium and High") "Med/High" else matchPriorityFilter}")
                      if (scanRulesExpanded) {
                  if (!amazonFirst) Row(verticalAlignment = Alignment.CenterVertically) {
                    CompactCheck("Search until deal target", targetScanMode, { targetScanMode = it }, !scanning, Modifier.weight(1f))
                    HelpTip("Target deals", "Counts one qualifying, priced comparison per unique listing using the starting filters. Full-lot estimated cash surplus must be positive. Historical estimates may count when enabled. Unpriced and duplicate alternatives do not count. The scanner automatically continues into further rounds with the same results, if the target is unmet. It finishes the current small group when the target is reached. It also stops on manual Stop, request or background limits, exhausted search streams or a full discovery round with no new listings.")
                  }
                  if (!amazonFirst && targetScanMode) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      Column(Modifier.weight(1f)) {
                        Text("Target deals", style = MaterialTheme.typography.labelMedium)
                        CompactDropdown(targetDealCount.toString(), targetDealSizes.map { it.toString() },
                          { targetDealCount = it.toInt() }, enabled = !scanning)
                      }
                      Column(Modifier.weight(1f)) {
                        Text("Listings per round", style = MaterialTheme.typography.labelMedium)
                        CompactDropdown(targetRoundSize.toString(), targetScanRoundSizes.map { it.toString() },
                          { targetRoundSize = it.toInt() }, enabled = !scanning)
                      }
                    }
                    Text("Automatically continues across rounds until the target is met or a genuine limit is reached.", style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top) {
                    if (amazonFirst || !targetScanMode) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Listings to Check", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        HelpTip("Listings to Check", if (amazonFirst) "Maximum unique eBay listings selected for detailed verification. Hybrid 100/200/300/500/1000/2000 scale to 60/120/160/240/400/640 initial Amazon ASINs and 100/190/270/400/700/1150 eBay search pages. Larger scans can take many minutes; the app retains provider pacing and may finish below the cap if no worthwhile candidates remain." else "Category searches share the scan limit. Unique listings are collected across pages. Large scans take longer; matches appear in groups.")
                      }
                      CompactDropdown(effectiveScanLimit.toString(), allowedScanSizes.map { it.toString() }, { scanLimit = it.toInt() }, enabled = !scanning)
                      if (valueFirst) Text("Up to ${valueFirstPriceCap(effectiveScanLimit)} live ASIN prices · ${minOf(160, effectiveScanLimit)} exact-ID search pages",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                      if (amazonFirst && hybridDiscovery && automaticMode && includeQuantityMatches && adaptiveDiscovery) {
                        wideHybridBudget(effectiveScanLimit)?.let { budget ->
                          Text(if (marketSweep) "${marketSupplyPages(budget.ebaySearches)} market pages · up to ${marketSupplyDetails(effectiveScanLimit)} supply checks" else "Up to ${budget.initialPrices} initial ASINs · ${budget.ebaySearches} searches",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                      }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Match Priority", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        HelpTip("Match Priority", "High: matching barcode without known conflicts. Medium: exact brand and catalog model. Low: possible title or reference match. Explicit model/size/material/type conflicts are rejected. Low is review only and does not count toward deal targets. All matches includes these candidates. Quantity Matching controls quantity conversion; Match Priority applies to both standard and quantity candidates.")
                      }
                      CompactDropdown(matchPriorityFilter, listOf("Medium and High", "High only", "All matches"),
                        { matchPriorityFilter = it }, label = { if (it == "Medium and High") "Medium & High" else it })
                    }
                  }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                          CompactCheck("Max main rank", useRankFilter, { useRankFilter = it }, modifier = Modifier.weight(1f))
                          CompactMoney("Rank", maxRank, useRankFilter, Modifier.width(108.dp)) { maxRank = it }
                          HelpTip("Main rank", "Filters on the broad Amazon category rank. Missing ranks are excluded when enabled. Ranks across categories are not equivalent and do not prove sales.")
                        }
                      }
                    }
                  }
                  FinderCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      CompactHeader("Profit & buying costs", filtersExpanded, { filtersExpanded = !filtersExpanded })
                      if (!filtersExpanded) {
                        Text(listOfNotNull(if (useBuyingPriceRange) "${money(ebayPriceRange.start.toDouble())}–${money(ebayPriceRange.endInclusive.toDouble())}" else "Any price",
                          if (quantityOnly) "Quantity only" else if (includeQuantityMatches) "Quantity on" else "Quantity off",
                          "ZIP $deliveryZip",
                          if (useMinimumProfit) "Profit/pack ≥ ${money(finiteNumber(minimumScannerProfit) ?: 0.0)}" else null,
                          if (useMinimumLotProfit) "Lot profit ≥ ${money(finiteNumber(minimumLotProfit) ?: 0.0)}" else null,
                          if (useMinimumMargin) "Margin ≥ ${percent(finiteNumber(minimumScannerMargin) ?: 0.0)}" else null).joinToString(" · "),
                          style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 4.dp))
                      } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          CompactCheck("Buying Price", useBuyingPriceRange, { useBuyingPriceRange = it }, modifier = Modifier.weight(1f))
                          HelpTip("Buying Price", "The range applies to the eBay item price before shipping. You can adjust the result filter without rerunning a scan.")
                        }
                        if (useBuyingPriceRange) {
                          Text("${money(ebayPriceRange.start.toDouble())} – ${money(ebayPriceRange.endInclusive.toDouble())}",
                            style = MaterialTheme.typography.labelMedium)
                          RangeSlider(value = ebayPriceRange, onValueChange = { ebayPriceRange = it }, valueRange = 0f..500f, steps = 99)
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          OutlinedTextField(value = deliveryZip, onValueChange = { input ->
                            deliveryZip = input.filter { it in '0'..'9' }.take(5)
                          }, label = { Text("Delivery ZIP code") }, enabled = !scanning,
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = deliveryZip.length != 5, modifier = Modifier.weight(1f))
                          HelpTip("Delivery ZIP", "Use the five-digit US destination where you receive the eBay order. eBay uses it for delivery eligibility and calculated shipping quotes. Unknown shipping is never treated as free.")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          Text("Estimated Costs", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                          HelpTip("Estimated Costs", "Amazon returns price-specific referral and FBA fulfillment estimates for each ASIN. Your FBA costs apply even when the competing offer is FBM. Enter additional inbound shipping, preparation and other costs per Amazon pack. International or unknown-origin listings without quoted import costs are excluded.")
                        }
                        CompactCheck("US item location only", usOriginOnly, { usOriginOnly = it }, !scanning)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          CompactMoney("Inbound / prep (\$)", scannerFbaExtra, !scanning, Modifier.weight(1f)) { scannerFbaExtra = it }
                          CompactMoney("Other costs (\$)", scannerOtherCosts, !scanning, Modifier.weight(1f)) { scannerOtherCosts = it }
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          CompactCheck("Quantity Matching", includeQuantityMatches, {
                            includeQuantityMatches = it
                            if (!it) quantityOnly = false
                          }, !scanning, Modifier.weight(1f))
                          HelpTip("Quantity Matching", "Compare bulk eBay lots against smaller Amazon packs. Sale quantity must be confirmed in the listing title or explicit seller description; stock and unit-pricing counts cannot establish a lot. Conflicting counts and manufacturer substitutes are excluded. Up to five alternatives per listing are checked. Mixed or uncertain lots are excluded. Verify retail packaging.")
                        }
                        if (includeQuantityMatches) CompactCheck("Quantity-adjusted results only", quantityOnly, { quantityOnly = it })
                        if (automaticMode) Row(verticalAlignment = Alignment.CenterVertically) {
                          CompactCheck("Profit-focused discovery", adaptiveDiscovery, { adaptiveDiscovery = it }, !scanning, Modifier.weight(1f))
                          HelpTip("Profit-focused discovery", if (amazonFirst) "Prioritizes identifiable Amazon products, explicit pack sizes and buying room. Rotates a wider range of product families; uses a bounded bulk-focused search and review budget before spending full detail requests. Unknown counts never qualify until verified. Pauses on eBay rate limits. Results use the entered cost estimates, not guaranteed demand or sales." else "Search more specific product families and bulk lots, prioritize lower landed unit costs within a keyword, and learn from positive current net profit and full-lot cash surplus. At least one third of candidate slots remain available for exploration when past winners exist. Turn off to use standard category discovery. No profit or sale is guaranteed.")
                        }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          Text("Profit Filters", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                          HelpTip("Profit Filters", "Min. net/pack uses allocated cost per Amazon pack; min. total lot profit uses cash after buying the entire eBay lot, with no assumed sale of leftovers. The lot minimum is independent and must also pass when enabled. Both/Either applies only to net/pack and margin.")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                          CompactCheck("Min. Net / pack (\$)", useMinimumProfit, { useMinimumProfit = it }, modifier = Modifier.weight(1f))
                          CompactMoney("Amount", minimumScannerProfit, useMinimumProfit, Modifier.width(100.dp)) { minimumScannerProfit = it }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                          CompactCheck("Min. Total Lot Profit", useMinimumLotProfit, { useMinimumLotProfit = it }, modifier = Modifier.weight(1f))
                          CompactMoney("Amount", minimumLotProfit, useMinimumLotProfit, Modifier.width(100.dp)) { minimumLotProfit = it }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                          CompactCheck("Min. Margin (%)", useMinimumMargin, { useMinimumMargin = it }, modifier = Modifier.weight(1f))
                          CompactMoney("Percent", minimumScannerMargin, useMinimumMargin, Modifier.width(100.dp)) { minimumScannerMargin = it }
                        }
                        if (useMinimumProfit && useMinimumMargin) Row(verticalAlignment = Alignment.CenterVertically) {
                          RadioButton(requireBothFilters, { requireBothFilters = true })
                          Text("Both net/margin", style = MaterialTheme.typography.bodySmall)
                          Spacer(Modifier.weight(1f))
                          RadioButton(!requireBothFilters, { requireBothFilters = false })
                          Text("Either", style = MaterialTheme.typography.bodyMedium)
                        }
                      }
                    }
                  }

                  FinderCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      CompactHeader("Advanced & opportunities", opportunitiesExpanded, { opportunitiesExpanded = !opportunitiesExpanded },
                        listOf(showCurrentOpportunity, showHistoricalOpportunity, showNoOffer).count { it }.toString() + "/3")
                      if (scarcityDiscovery && !opportunitiesExpanded) Text("Scarcity discovery enabled", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                      if (opportunitiesExpanded) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          CompactCheck("Scarcity discovery", scarcityDiscovery, { scarcityDiscovery = it }, !scanning, Modifier.weight(1f))
                          HelpTip("Scarcity discovery", "Explore old-stock and discontinued-product wording, low observed offer counts and unavailable Amazon offers. These are leads, not confirmed discontinuation or demand. Unpriced research never counts as profit.")
                        }
                        CompactCheck("Currently profitable", showCurrentOpportunity, { showCurrentOpportunity = it })
                        CompactCheck("Historically profitable", showHistoricalOpportunity, { showHistoricalOpportunity = it })
                        CompactCheck("No current offer", showNoOffer, { showNoOffer = it })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          Text("Historical pricing period", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                          HelpTip("Historical opportunities", "Historical calculations need two or more earlier observed days and a price-specific FBA quote. Scarcity mode can show no-current-offer research below priced results even with numerical profit filters; research never counts as profit. An empty offer response is not a pricing error.")
                        }
                        HistoryTabs(historyPeriod) { historyPeriod = it }
                        Text("Historical Data loads Keepa when a chart is opened.",
                          style = MaterialTheme.typography.labelSmall)
                      }
                    }
                  }

                  CloudIntelligencePanel(scanning, automaticMode && amazonFirst &&
                    selectedCategories.size == productCategories.size)

                  Button(
                    onClick = {
                      if (scanning) {
                        ScanRuntime.requestStop()
                      } else {
                        // Capture the selected settings so changes cannot affect a running scan.
                        val mode = automaticMode
                        val cloudOnly = CloudIntelligence.databaseOnly
                        val cloudProfile = CloudIntelligence.discoveryStrategy.takeIf { cloudOnly && CloudIntelligence.strategyOnly }
                        val continuousTarget = !cloudOnly && !amazonFirst && targetScanMode
                        val limit = if (cloudOnly) minOf(60, effectiveScanLimit) else if (continuousTarget) targetRoundSize else effectiveScanLimit
                        val quantityMode = includeQuantityMatches
                        val queries = if (cloudOnly || valueFirst) emptyList() else if (mode && amazonFirst) reverseDiscoveryQueries(context, selectedCategories, limit, adaptiveDiscovery, quantityMode, wideHybrid = hybridDiscovery)
                          else if (mode) automaticDiscovery(context, selectedCategories, limit, quantityMode,
                            completeCycle = continuousTarget, profitMode = adaptiveDiscovery)
                          else listOf(DiscoveryQuery(productSearch.trim(), "Other"))
                        val feeRate = AMAZON_FEE_PERCENT
                        val extraCosts = nonnegative(scannerOtherCosts)
                        val fbaExtra = nonnegative(scannerFbaExtra)
                        val fbmExtra = 0.0
                        if (valueFirst && (cloudOnly || !CloudIntelligence.connected || CloudIntelligence.databaseVersion < 5 ||
                            !mode || !amazonFirst || !adaptiveDiscovery || selectedCategories.size != productCategories.size || !showCurrentOpportunity)) {
                          ScanRuntime.searchMessage = "Value-First requires a connected database, Automatic, all categories, Profit-focused discovery and Currently profitable. Turn off Database-only scan. No broad scan started."
                        } else if (cloudOnly && (!CloudIntelligence.connected || !mode || !amazonFirst ||
                            selectedCategories.size != productCategories.size)) {
                          ScanRuntime.searchMessage = "Database-only requires a connected database, Automatic, Hybrid or Amazon-first, and all categories. No broad scan started."
                        } else if (cloudProfile != null && (CloudIntelligence.databaseVersion < 5 || cloudProfile !in cloudDiscoveryRotation)) {
                          ScanRuntime.searchMessage = "Select one discovery strategy and deploy the strategy-scan Worker. No broad scan started."
                        } else if (cloudProfile != null && !showCurrentOpportunity) {
                          ScanRuntime.searchMessage = "Enable Currently profitable in Opportunity Types for comparable strategy tests."
                        } else if (!cloudOnly && !valueFirst && (queries.isEmpty() || queries.any { it.keyword.isBlank() })) {
                          ScanRuntime.searchMessage = "Select at least one category or enter a keyword."
                        } else if (queries.any { excludedResearchTitle(it.keyword) }) {
                          ScanRuntime.searchMessage = "Only ordinary, non-restricted product research is supported."
                        } else if (!cloudOnly && marketSweep && limit < 100) {
                          ScanRuntime.searchMessage = "Market Sweep requires Listings to Check of at least 100."
                        } else if (!cloudOnly && amazonFirst && hybridDiscovery && (!mode || !quantityMode || !adaptiveDiscovery)) {
                          ScanRuntime.searchMessage = "Hybrid requires Automatic, Quantity Matching and Profit-focused discovery."
                        } else if (amazonFirst && !showCurrentOpportunity && !(scarcityDiscovery && showNoOffer)) {
                          ScanRuntime.searchMessage = "Amazon-first uses live Amazon offers. Enable Currently profitable in Opportunity Types."
                        } else if (continuousTarget && !(showCurrentOpportunity || showHistoricalOpportunity || showNoOffer)) {
                          ScanRuntime.searchMessage = "Select at least one opportunity type for target mode."
                        } else if (!deliveryZip.matches(Regex("[0-9]{5}"))) {
                          ScanRuntime.searchMessage = "Enter your five-digit delivery ZIP in Scan Filters."
                        } else if (useMinimumLotProfit && nonnegative(minimumLotProfit) == null) {
                          ScanRuntime.searchMessage = "Enter a nonnegative minimum total lot profit."
                        } else if (extraCosts == null || fbaExtra == null) {
                          ScanRuntime.searchMessage = "Enter nonnegative inbound, preparation and other costs."
                        } else {
                          if (ScanRuntime.start(context, ScanConfig(queries, limit, quantityMode, feeRate, extraCosts,
                              mode, recordHistory, if (retainLifetime) null else 365, fbaExtra, fbmExtra, autoReferralFees, adaptiveDiscovery,
                              if (continuousTarget) targetDealCount else 0, currentCriteria, amazonFirst, deliveryZip, usOriginOnly, !cloudOnly && !valueFirst && amazonFirst && hybridDiscovery, scarcityDiscovery && !valueFirst,
                              CloudIntelligence.connected && (cloudOnly || (!marketSweep && !valueFirst && CloudIntelligence.useCandidates)) && mode && amazonFirst &&
                                selectedCategories.size == productCategories.size,
                              !cloudOnly && !marketSweep && !valueFirst && CloudIntelligence.connected && CloudIntelligence.useCandidates && CloudIntelligence.autoDiscover &&
                                mode && amazonFirst && selectedCategories.size == productCategories.size, cloudOnly,
                              cloudOnly && CloudIntelligence.replenishmentOnly, cloudProfile, !cloudOnly && marketSweep, !cloudOnly && valueFirst))) {
                            if (Build.VERSION.SDK_INT >= 33 &&
                              context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                              !prefs.getBoolean("notificationPermissionAsked", false)) {
                              prefs.edit().putBoolean("notificationPermissionAsked", true).apply()
                              notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                          }
                        }
                      }
                    },
                    enabled = if (scanning) !stopRequested else !amazonSearching && !amazonPriceLoading && !priceDataBusy && !CloudIntelligence.busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier.fillMaxWidth()
                  ) {
                    Text(when {
                      stopRequested -> "Stopping..."
                      scanning -> "Stop Scanning"
                      CloudIntelligence.databaseOnly && CloudIntelligence.strategyOnly -> "Scan ${cloudDiscoveryLabels[CloudIntelligence.discoveryStrategy]}"
                      CloudIntelligence.databaseOnly && CloudIntelligence.replenishmentOnly -> "Scan Replenishment"
                      CloudIntelligence.databaseOnly -> "Scan Database"
                      else -> "Start Scanning"
                    })
                  }

                  if (scanning && networkPaused && !stopRequested) {
                    OutlinedButton(onClick = {
                      ScanRuntime.resume()
                    }, enabled = ScanRuntime.quotaCanResume, modifier = Modifier.fillMaxWidth()) {
                      Text(if (ScanRuntime.quotaCanResume) "Resume scan" else "Waiting for eBay allowance")
                    }
                  }

                    }
                  } // Search configuration card

                  if (ScanRuntime.quotaStatus.isNotBlank()) Text(ScanRuntime.quotaStatus,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  if (scanning || searchMessage.startsWith("Scan ")) {
                    CompactScanSummary(scanning, networkPaused, stopRequested, pricingStage,
                      scannedCount, candidateCount, scannerResults.count { it.eligibleConfidence && it.hasEstimate && it.basis == EstimateBasis.CURRENT },
                      if (resultFreshness == "All listings") visibleScannerGroups.count { group -> group.any { it.eligibleConfidence && it.hasEstimate && it.basis == EstimateBasis.CURRENT } }
                      else selectResults(scannerResults, currentCriteria).filter { it.eligibleConfidence && it.hasEstimate && it.basis == EstimateBasis.CURRENT }
                        .map { it.amazon.asin }.distinct().size,
                      searchMessage, scanSummaryExpanded, { scanSummaryExpanded = !scanSummaryExpanded },
                      ScanRuntime.activeDealTarget, ScanRuntime.targetQualified, ScanRuntime.activeScanLimit,
                      ScanRuntime.activeScanRound, ScanRuntime.compactReverseSummary)
                  } else if (searchMessage.isNotBlank()) {
                    Text(searchMessage, style = MaterialTheme.typography.bodySmall)
                  }

                  HorizontalDivider()
                  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    CompactHeader("Search Results", resultsExpanded, { resultsExpanded = !resultsExpanded },
                      "${visibleScannerGroups.size} products", Modifier.weight(1f))
                    TextButton(onClick = { confirmAction = "results" }, enabled = !scanning && scannerResults.isNotEmpty()) { Text("Clear") }
                  }
                  if (resultsExpanded && scannerResults.isNotEmpty()) {
                    Text("${visibleScannerResults.map { listingKey(it.ebay) }.distinct().size} unique eBay listings · ${visibleScannerResults.size} comparisons",
                      style = MaterialTheme.typography.labelSmall)
                    Row(verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                      Text("${minOf(resultDisplayLimit, visibleScannerGroups.size)}/${visibleScannerGroups.size} products · ${visibleScannerResults.count { it.eligibleConfidence && it.sellerEligibility.clear && it.hasEstimate && it.basis == EstimateBasis.CURRENT }} clear · ${visibleScannerResults.count { it.eligibleConfidence && it.sellerEligibility.approvalRequired && it.hasEstimate && it.basis == EstimateBasis.CURRENT }} approval required · ${visibleScannerResults.count { (!it.eligibleConfidence || it.basis != EstimateBasis.CURRENT) && it.hasEstimate }} review · ${visibleScannerResults.count { !it.hasEstimate }} research",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                      HelpTip("Result sorting", "Results are grouped by Amazon ASIN. The first comparison follows your selected sort; expand Other eBay listings to inspect alternatives. Changing filters or sorting does not rerun a scan. Target mode counts qualifying unique listings, including labeled approval-required opportunities; unknown eligibility is review only. Profit / pack ranks per sellable pack; Total lot profit uses cash surplus after the entire purchase.")
                      Box {
                        TextButton(onClick = { sortMenuExpanded = true }) { Text("Sort / Show ▼") }
                        DropdownMenu(sortMenuExpanded, { sortMenuExpanded = false }) {
                          listOf("All listings", "First seen only", "Returning only").forEach { choice ->
                            DropdownMenuItem(text = { Text(if (resultFreshness == choice) "✓ $choice" else choice) },
                              onClick = { resultFreshness = choice; resultDisplayLimit = RESULT_DISPLAY_STEP; sortMenuExpanded = false })
                          }
                          HorizontalDivider()
                          ScannerSort.values().forEach { option ->
                            DropdownMenuItem(text = {
                              Text(when (option) {
                                ScannerSort.PROFIT -> "Profit / pack"
                                ScannerSort.TOTAL_LOT_PROFIT -> "Total lot profit"
                                ScannerSort.REVIEW_SCORE -> "Review Score"
                                ScannerSort.RANK -> "Main Amazon Rank"
                                ScannerSort.NAME -> "Name"
                                ScannerSort.BUYING_PRICE -> "Buying Price"
                                ScannerSort.MARGIN -> "Profit Margin"
                                ScannerSort.ROI -> "ROI"
                                ScannerSort.MATCH_PRIORITY -> "Match Priority"
                              })
                            }, onClick = {
                              if (scannerSort == option) {
                                scannerSortDescending = !scannerSortDescending
                              } else {
                                scannerSort = option
                                scannerSortDescending = option != ScannerSort.NAME &&
                                  option != ScannerSort.RANK
                              }
                              sortMenuExpanded = false
                            })
                          }
                          HorizontalDivider()
                          DropdownMenuItem(text = {
                            Text(if (scannerSortDescending) "Current direction: High to low"
                              else "Current direction: Low to high")
                          }, onClick = {
                            scannerSortDescending = !scannerSortDescending
                            sortMenuExpanded = false
                          })
                        }
                      }
                    }

                    if (resultFreshness != "All listings")
                      Text("$resultFreshness · display filter only", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary)
                    visibleScannerGroups.take(resultDisplayLimit).forEach { group ->
                      val asin = group.first().amazon.asin
                      key(asin) {
                        val groupExpanded = expandedListingGroups[asin] == true
                        val shown = if (groupExpanded) group else group.take(1)
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                          shown.forEachIndexed { index, result ->
                            val resultKey = listingKey(result.ebay) + "|" + result.amazon.asin
                            key(resultKey) {
                              val candidate = result.toSavedDeal()
                              ScannerResultCard(
                                result = result,
                                saved = isDuplicate(candidate),
                                onSave = { saveScanDeal(candidate) },
                                defaultPeriod = historyPeriod,
                                targetPerPack = if (useMinimumProfit) finiteNumber(minimumScannerProfit) ?: 0.0 else currentTarget ?: 0.0,
                                targetLotProfit = currentCriteria.lotProfitThreshold().takeIf { useMinimumLotProfit },
                                expanded = expandedResults[resultKey] == true,
                                onExpand = { expandedResults[resultKey] = expandedResults[resultKey] != true },
                                onUse = {
                                  openCalculator()
                                  val plan = result.quantityPlan
                                  dealName = result.amazon.title + (plan?.let { " — per ${it.amazonUnits}-pack (allocated cost)" } ?: "")
                                  val costShare = plan?.let { it.amazonUnits.toDouble() / it.ebayUnits } ?: 1.0
                                  ebayPrice = (result.ebay.price * costShare).toString()
                                  amazonPrice = (result.sellingPrice / result.sales).toString()
                                  shipping = (((result.ebay.shipping ?: 0.0) + (result.ebay.importCost ?: 0.0)) * costShare).toString()
                                  val transferableRate = result.feePercent.coerceIn(0.0, 100.0)
                                  feePercent = transferableRate.toString()
                                  val transferredReferral = (result.sellingPrice / result.sales) * transferableRate / 100.0
                                  val fixedFeeRemainder = (result.estimatedFee / result.sales - transferredReferral).coerceAtLeast(0.0)
                                  calculatorFbaQuote = result.activeFeeQuote
                                  calculatorFeeMessage = "Amazon FBA fees at the scanned selling price."
                                  otherCosts = (result.otherCosts / result.sales + if (calculatorFbaQuote == null) fixedFeeRemainder else 0.0).toString()
                                  ebayUrl = result.ebay.url
                                  amazonUrl = result.amazon.url
                                  selectedAmazonAsin = result.amazon.asin
                                  amazonPriceResult = if (result.basis == EstimateBasis.HISTORICAL) null else result.pricing
                                  dealCategory = result.category
                                  if (plan != null) {
                                    notes = "Quantity-adjusted estimate per Amazon pack: one eBay lot of ${plan.ebayUnits} units " +
                                      "costs ${money(result.buyingTotal)} including shipping, " +
                                      "${plan.amazonUnits} units per Amazon pack, ${plan.sellablePacks} complete packs, " +
                                      "${plan.leftovers} leftover units retain ${money(result.leftoverInventoryCost)} of the cost. " +
                                      "Cash surplus after full lot cost: ${money(result.cashSurplus)}. No additional lot assumed. " +
                                      "Verify retail packaging."
                                    amazonPriceMessage = "Hypothetical per-pack selling price and allocated costs copied to calculator."
                                  } else {
                                    if (notes.startsWith("Quantity-adjusted estimate") || notes.startsWith("Historical ")) notes = ""
                                    amazonPriceMessage = "Scanner offer price copied to calculator."
                                  }
                                  if (result.basis == EstimateBasis.HISTORICAL) {
                                    notes = "Historical ${result.historyPeriod.label} median scenario, not a current offer or completed sale. " +
                                      (if (plan != null) notes else "")
                                    amazonPriceMessage = "Historical scenario copied; live selling price is not assumed."
                                  }
                                  saveMessage = if (result.basis == EstimateBasis.HISTORICAL) "Historical scenario copied. Price recovery and sales are not guaranteed."
                                    else if (plan != null) "Quantity-adjusted per-pack estimate copied. Verify the " +
                                    "unit, count, packaging and applicable costs before relying on it."
                                    else "Selected ${result.matchConfidence.label.lowercase(Locale.US)} priority result. Verify the exact product before relying on the estimate."
                                }
                              )
                            }
                            if (index == 0 && group.size > 1) {
                              FinderCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 3.dp)) {
                                  CompactHeader("Other eBay listings", groupExpanded,
                                    { expandedListingGroups[asin] = !groupExpanded },
                                    "${group.size - 1}")
                                }
                              }
                            }
                          }
                        }
                      }
                    }
                    if (visibleScannerGroups.size > resultDisplayLimit) {
                      OutlinedButton(onClick = { resultDisplayLimit += RESULT_DISPLAY_STEP },
                        modifier = Modifier.fillMaxWidth()) {
                        Text("Show more (+${minOf(RESULT_DISPLAY_STEP, visibleScannerGroups.size - resultDisplayLimit)} products)")
                      }
                    }
                    if (visibleScannerResults.isEmpty()) {
                      Text("Matches were found, but none meet all active filters.")
                    }
                  }

                  if (resultsExpanded && scannerResults.isEmpty()) {
                    Text(if (scanning) "Waiting for matches…" else "No results to display.", style = MaterialTheme.typography.bodySmall)
                  }
                  HorizontalDivider()
                  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    CompactHeader("Search History", historyExpanded, {
                      historyExpanded = !historyExpanded
                      if (historyExpanded) historyDisplayLimit = RESULT_DISPLAY_STEP
                    }, "${scanHistory.size}/$PRODUCT_HISTORY_LIMIT", Modifier.weight(1f))
                    TextButton(onClick = { confirmAction = "history" }, enabled = !scanning && scanHistory.isNotEmpty()) { Text("Clear") }
                  }
                  if (historyExpanded) {
                    if (scanHistory.isEmpty()) Text("No successful product results archived yet.", style = MaterialTheme.typography.bodySmall)
                    scanHistory.take(historyDisplayLimit).forEach { entry ->
                      key(entry.key) {
                        val candidate = entry.toSavedDeal()
                        ArchivedProductCard(entry, historyEntryExpanded[entry.key] == true,
                          { historyEntryExpanded[entry.key] = historyEntryExpanded[entry.key] != true },
                          saved = isDuplicate(candidate), onSave = { saveScanDeal(candidate) }, defaultPeriod = historyPeriod)
                      }
                    }
                    if (scanHistory.size > historyDisplayLimit) {
                      OutlinedButton(onClick = { historyDisplayLimit += RESULT_DISPLAY_STEP }, modifier = Modifier.fillMaxWidth()) {
                        Text("Show more (+${minOf(RESULT_DISPLAY_STEP, scanHistory.size - historyDisplayLimit)})")
                      }
                    }
                  }

                      }
                      FlipFinderPage.PRODUCTS -> {

                  // -----------------------------------------------------
                  // AMAZON CATALOG SEARCH
                  // -----------------------------------------------------
                  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    CompactHeader("Amazon Product Search", amazonSearchExpanded,
                      { amazonSearchExpanded = !amazonSearchExpanded },
                      if (amazonSearching) "Searching…" else "${amazonProducts.size}", Modifier.weight(1f))
                    TextButton(onClick = { confirmAction = "amazonSearch" },
                      enabled = !scanning && !amazonSearching && !amazonPriceLoading && !priceDataBusy &&
                        (amazonProducts.isNotEmpty() || amazonSearchQuery.isNotBlank() || amazonSearchMessage.isNotBlank())) {
                      Text("Clear")
                    }
                  }
                  if (amazonSearchExpanded) {
                  OutlinedTextField(amazonSearchQuery, { amazonSearchQuery = it },
                    label = { Text("Amazon product name or keyword") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    trailingIcon = {
                      if (amazonSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { amazonSearchQuery = "" }) {
                          Icon(Icons.Filled.Close, contentDescription = "Clear Amazon keyword")
                        }
                      }
                    })
                  Button(
                    onClick = {
                      val query = amazonSearchQuery.trim()
                      if (query.isBlank()) {
                        amazonSearchMessage = "Enter a product name or keyword."
                      } else {
                        amazonSearching = true
                        amazonProducts = emptyList()
                        manualOffers.clear()
                        manualOfferMessages.clear()
                        amazonSearchMessage = "Searching Amazon catalog..."
                        scope.launch {
                          try {
                            amazonProducts = searchAmazon(query, onWait = { amazonSearchMessage = it })
                            amazonSearchMessage = if (amazonProducts.isEmpty())
                              "No Amazon products found."
                              else "${amazonProducts.size} Amazon products found."
                          } catch (e: CancellationException) {
                            throw e
                          } catch (e: Exception) {
                            amazonSearchMessage = "Amazon search failed: ${e.message}"
                          } finally {
                            amazonSearching = false
                          }
                        }
                      }
                    },
                    enabled = !amazonSearching && !scanning && !amazonPriceLoading && !priceDataBusy,
                    modifier = Modifier.fillMaxWidth()
                  ) {
                    Text(if (amazonSearching) "Searching..." else "Search Amazon")
                  }
                  if (amazonSearchMessage.isNotBlank()) Text(amazonSearchMessage)
                  amazonProducts.distinctBy { it.asin }.forEach { product ->
                    key(product.asin) {
                      var graphExpanded by rememberSaveable { mutableStateOf(false) }
                      var offersExpanded by rememberSaveable { mutableStateOf(false) }
                      val pricing = manualOffers[product.asin]
                      FinderCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                          Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            if (product.imageUrl.isNotBlank()) AsyncImage(model=product.imageUrl,contentDescription=product.title,modifier=Modifier.size(52.dp))
                            Column(Modifier.weight(1f)) {
                              Text(product.title,style=MaterialTheme.typography.titleSmall)
                              AmazonRankLines(product)
                            }
                          }
                          CopyIdentifierLine("ASIN", validHistoryAsin(product.asin).orEmpty())
                          Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            ProductLink("Amazon",product.url)
                            TextButton(onClick = {
                              openCalculator()
                              dealName = product.title
                              amazonUrl = product.url
                              selectedAmazonAsin = product.asin
                              amazonPrice = ""
                              amazonPriceResult = null
                              amazonPriceMessage = "Product selected. Tap Get Amazon Prices."
                              amazonSearchMessage = "Amazon product selected."
                            },enabled=!amazonPriceLoading) { Text("Use in calculator") }
                          }
                          HorizontalDivider()
                          CompactHeader("Historical Data",graphExpanded,{ graphExpanded = !graphExpanded })
                          if (graphExpanded) PriceHistoryPanel(product.asin, historyPeriod)
                          HorizontalDivider()
                          CompactHeader("Amazon pricing snapshot (SP-API)",offersExpanded,{
                            offersExpanded = !offersExpanded
                            if (offersExpanded && pricing == null) loadManualOffers(product)
                          }, if (pricing != null) "${pricing.offerCount} returned" else "")
                          if (offersExpanded) {
                            val status = manualOfferMessages[product.asin].orEmpty()
                            if (status.isNotBlank()) Text(status,style=MaterialTheme.typography.bodySmall)
                            if (pricing != null) ReturnedOffers(pricing)
                            TextButton(onClick={ loadManualOffers(product) },
                              enabled=!amazonPriceLoading && !scanning && !amazonSearching && !priceDataBusy) {
                              Text(if (manualLoadingAsin == product.asin) "Loading…" else if (pricing == null) "Load offers" else "Refresh offers")
                            }
                          }
                        }
                      }
                    }
                  }
                  }

                      }
                      FlipFinderPage.TOOLS -> {

                  // -----------------------------------------------------
                  // PROFIT CALCULATOR
                  // -----------------------------------------------------
                  CompactHeader("Profit Calculator", calculatorExpanded,
                    { calculatorExpanded = !calculatorExpanded }, if (amazonPriceLoading) "Loading price…" else "")
                  if (calculatorExpanded) {
                  OutlinedTextField(dealName, { dealName = it },
                    label = { Text("Product name") }, modifier = Modifier.fillMaxWidth())
                  Text("Product category")
                  CategoryPicker(dealCategory, { dealCategory = it })
                  MoneyInput("eBay buying price (\$)", ebayPrice) { ebayPrice = it }
                  MoneyInput("Amazon selling price (\$)", amazonPrice) { amazonPrice = it }

                  if (selectedAmazonAsin.isNotBlank()) {
                    Text("Selected Amazon ASIN: $selectedAmazonAsin")
                    Button(
                      onClick = {
                        val requestedAsin = selectedAmazonAsin
                        amazonPriceLoading = true
                        amazonPriceMessage = "Checking Amazon New offers..."
                        scope.launch {
                          try {
                            val result = fetchAmazonPrice(requestedAsin) { amazonPriceMessage = it }
                            val observedProduct = amazonProducts.firstOrNull { it.asin == requestedAsin }
                            if (observedProduct != null) manualOffers[requestedAsin] = result
                            if (recordHistory) {
                              val retention = if (retainLifetime) null else 365
                              val failure = withContext(Dispatchers.IO) {
                                runCatching { PriceObservationStore(context).use { db ->
                                  db.recordSnapshot(requestedAsin.uppercase(Locale.US), result, observedProduct, retention)
                                } }.exceptionOrNull()
                              }
                              if (failure != null) priceDataMessage = "Local history could not be recorded."
                            }
                            MarketUi.revision++
                            if (selectedAmazonAsin == requestedAsin) {
                              amazonPriceResult = result
                              val lowest = result.lowestOffer
                              if (lowest == null) {
                                amazonPrice = ""
                                amazonPriceMessage = "No current valid New offer returned."
                              } else {
                                amazonPrice = "%.2f".format(Locale.US, lowest.totalPrice)
                                amazonPriceMessage = "Amazon pricing loaded. Select an offer below."
                              }
                            }
                          } catch (e: CancellationException) {
                            throw e
                          } catch (e: Exception) {
                            if (selectedAmazonAsin == requestedAsin) {
                              amazonPriceMessage = "Amazon price lookup failed: ${e.message}"
                            }
                          } finally {
                            amazonPriceLoading = false
                          }
                        }
                      },
                      enabled = !amazonPriceLoading && !scanning && !amazonSearching && !priceDataBusy,
                      modifier = Modifier.fillMaxWidth()
                    ) {
                      Text(if (amazonPriceLoading) "Getting Amazon Prices..." else "Get Amazon Prices")
                    }
                    if (amazonPriceMessage.isNotBlank()) Text(amazonPriceMessage)
                    amazonPriceResult?.let { result ->
                      FinderCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                          Text("AMAZON OFFER OPTIONS", style = MaterialTheme.typography.titleMedium)
                          val lowest = result.lowestOffer
                          if (lowest != null) {
                            Text("Lowest New Offer — ${lowest.fulfillment}",
                              style = MaterialTheme.typography.titleSmall)
                            Text("Item: ${money(lowest.listingPrice)}")
                            Text("Shipping: ${money(lowest.shipping)}")
                            Text("Total: ${money(lowest.totalPrice)}")
                            Button(onClick = {
                              amazonPrice = "%.2f".format(Locale.US, lowest.totalPrice)
                              amazonPriceMessage = "Calculator set to Lowest New Offer (${lowest.fulfillment})."
                            }, modifier = Modifier.fillMaxWidth()) { Text("Use Lowest New Offer") }
                          }
                          val fba = result.nextLowestFba
                          if (fba != null) {
                            HorizontalDivider()
                            Text("Next Lowest FBA Offer", style = MaterialTheme.typography.titleSmall)
                            Text("Item: ${money(fba.listingPrice)}")
                            Text("Shipping: ${money(fba.shipping)}")
                            Text("Total: ${money(fba.totalPrice)}")
                            Button(onClick = {
                              amazonPrice = "%.2f".format(Locale.US, fba.totalPrice)
                              amazonPriceMessage = "Calculator set to Next Lowest FBA Offer."
                            }, modifier = Modifier.fillMaxWidth()) { Text("Use Next Lowest FBA Offer") }
                          } else if (lowest?.fulfillment == "FBA") {
                            Text("The lowest New offer is already FBA. No additional FBA offer is needed.")
                          }
                          result.featuredPrice?.let { Text("Featured offer reference: ${money(it)}") }
                          Text("Offers returned: ${result.offerCount}")
                          Text("Amazon offer prices can change and may vary by customer, location, and availability.")
                        }
                      }
                    }
                  } else {
                    Text("Select an Amazon catalog product to enable live pricing.")
                  }

                  MoneyInput("Shipping cost (\$)", shipping) { shipping = it }
                  MoneyInput("Amazon fee (%) · manual override", feePercent) {
                    feePercent = it; calculatorFbaQuote = null; calculatorFeeMessage = "Manual fee estimate"
                  }
                  if (selectedAmazonAsin.isNotBlank()) {
                    Button(enabled = !calculatorFeeLoading && currentAmazon != null && currentAmazon > 0.0 &&
                      currentAmazon <= 1000000.0 && !scanning, onClick = {
                      val asin = selectedAmazonAsin
                      val price = currentAmazon ?: return@Button
                      calculatorFeeLoading = true
                      calculatorFeeMessage = "Requesting Amazon FBA fees…"
                      scope.launch {
                        try {
                          val quote = getFbaFeeBatch(listOf(asin to price)).singleOrNull()
                            ?: throw IllegalStateException("No usable FBA fee estimate")
                          if (selectedAmazonAsin == asin && nonnegative(amazonPrice)?.let { feeCents(it) } == feeCents(price)) {
                            calculatorFbaQuote = quote
                            feePercent = (quote.total / quote.price * 100.0).coerceIn(0.0, 100.0).toString()
                            calculatorFeeMessage = "Amazon FBA fees: ${money(quote.total)}"
                          }
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { calculatorFeeMessage = "FBA lookup failed: ${e.message}" }
                        finally { calculatorFeeLoading = false }
                      }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Get Amazon FBA fees") }
                  }
                  if (staleCalculatorFba) Text("Selling price or ASIN changed. Refresh Amazon fees or enter a manual fee.", color = MaterialTheme.colorScheme.error)
                  if (calculatorFeeMessage.isNotBlank()) Text(calculatorFeeMessage, style = MaterialTheme.typography.bodySmall)
                  if (calculatorFbaQuote == null) Text("Manual fee percentage may omit FBA costs.", style = MaterialTheme.typography.labelSmall)
                  activeCalculatorFba?.let { quote ->
                    quote.referral?.let { DetailLine("Referral fee", money(it)) }
                    quote.fulfillment?.let { DetailLine("FBA fulfillment fee", money(it)) }
                  }
                  MoneyInput("Other costs (\$)", otherCosts) { otherCosts = it }
                  OutlinedTextField(ebayUrl, { ebayUrl = it },
                    label = { Text("eBay listing URL (optional)") }, modifier = Modifier.fillMaxWidth())
                  OutlinedTextField(amazonUrl, { amazonUrl = it },
                    label = { Text("Amazon product URL (optional)") }, modifier = Modifier.fillMaxWidth())
                  OutlinedTextField(notes, { notes = it },
                    label = { Text("Deal notes (optional)") }, modifier = Modifier.fillMaxWidth())
                  Text("Inventory status")
                  StatusPicker(dealStatus, { dealStatus = it })

                  if (calculatorValid) {
                    FinderCard(Modifier.fillMaxWidth()) {
                      Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Estimated profit: ${money(calculatorDeal.profit)}")
                        Text("Profit margin: ${percent(calculatorDeal.margin)}")
                        Text("ROI: ${percent(calculatorDeal.roi)}")
                        Text("Opportunity score: ${calculatorDeal.score}/100")
                        MoneyInput("Desired profit target (\$)", targetProfit) { targetProfit = it }
                        if (currentTarget != null) {
                          Text("Maximum eBay buying price: " +
                            money(calculatorDeal.maximumBuyingPrice(currentTarget)))
                        }
                        Text("Scores are estimates and do not guarantee a sale or profit.")
                      }
                    }
                  }
                  Button(onClick = {
                    if (dealName.isBlank() || !calculatorValid) {
                      saveMessage = "Enter a product name, valid nonnegative prices and costs, and a fee of 0–100%."
                    } else if (isDuplicate(calculatorDeal)) {
                      saveMessage = "This deal already exists. Duplicate not added."
                    } else {
                      persist(savedDeals + calculatorDeal)
                      saveMessage = "Deal saved."
                    }
                  }, modifier = Modifier.fillMaxWidth()) { Text("Save Deal") }
                  if (saveMessage.isNotBlank()) Text(saveMessage)
                  }

                  // -----------------------------------------------------
                  // BULK DEAL ENTRY
                  // -----------------------------------------------------
                  HorizontalDivider()
                  CompactHeader("Bulk Deal Entry", bulkExpanded, { bulkExpanded = !bulkExpanded })
                  if (bulkExpanded) {
                  Text("One deal per line:\nName | Category | eBay price | Amazon price | Shipping | Fee % | Other costs")
                  OutlinedTextField(bulkText, { bulkText = it },
                    label = { Text("Paste multiple deals here") },
                    modifier = Modifier.fillMaxWidth(), minLines = 4)
                  Button(onClick = {
                    var added = 0
                    var skipped = 0
                    val newDeals = savedDeals.toMutableList()
                    bulkText.lines().filter { it.isNotBlank() }.forEach { line ->
                      val parts = line.split("|").map { it.trim() }
                      if (parts.size >= 7) {
                        val category = productCategories.firstOrNull { it.equals(parts[1], true) } ?: "Other"
                        val buy = nonnegative(parts[2])
                        val sale = nonnegative(parts[3])
                        val ship = nonnegative(parts[4].ifBlank { "0" })
                        val fee = validFee(parts[5].ifBlank { "15" })
                        val extra = nonnegative(parts[6].ifBlank { "0" })
                        if (parts[0].isNotBlank() && buy != null && sale != null &&
                          ship != null && fee != null && extra != null) {
                          val candidate = Deal(parts[0], buy, sale, ship, fee, extra, category)
                          val duplicate = newDeals.any {
                            it.name.trim().equals(candidate.name.trim(), true) &&
                              it.ebayPrice == candidate.ebayPrice &&
                              it.amazonPrice == candidate.amazonPrice
                          }
                          if (!duplicate) {
                            newDeals.add(candidate)
                            added++
                          } else skipped++
                        } else skipped++
                      } else skipped++
                    }
                    persist(newDeals)
                    bulkMessage = "$added deals added. $skipped lines skipped."
                    bulkText = ""
                  }, modifier = Modifier.fillMaxWidth()) { Text("Add Bulk Deals") }
                  if (bulkMessage.isNotBlank()) Text(bulkMessage)
                  }

                      }
                      FlipFinderPage.SAVED -> {

                  // -----------------------------------------------------
                  // DASHBOARD AND CSV EXPORT
                  // -----------------------------------------------------
                  CompactHeader("Dashboard", dashboardExpanded, { dashboardExpanded = !dashboardExpanded }, "${savedDeals.size} deals")
                  if (dashboardExpanded) {
                  val pricedDeals = savedDeals.filter { it.estimateAvailable && !it.compositeEstimateNeedsRecheck() }
                  val totalProfit = pricedDeals.sumOf { it.profit }
                  val averageProfit = if (pricedDeals.isNotEmpty()) totalProfit / pricedDeals.size else 0.0
                  val bestDeal = pricedDeals.maxByOrNull { it.profit }
                  Card {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                      Text("Saved deals: ${savedDeals.size}")
                      if (pricedDeals.size < savedDeals.size) Text("${savedDeals.size - pricedDeals.size} unpriced or quantity-review deals excluded from profit estimates.")
                      Text("Average estimated profit: ${money(averageProfit)}")
                      Text("Potential total profit: ${money(totalProfit)}")
                      Text("Best deal: ${bestDeal?.name ?: "None"}")
                      if (bestDeal != null) Text("Best deal profit: ${money(bestDeal.profit)}")
                      Text("Potential profit is an estimate, not money already earned.")
                      HorizontalDivider()
                      Text("Inventory by status", style = MaterialTheme.typography.titleMedium)
                      inventoryStatuses.forEach { status ->
                        Text("$status: ${savedDeals.count { it.status == status }}")
                      }
                    }
                  }
                  Button(onClick = {
                    val header = listOf("Name", "Category", "eBay Price", "Amazon Price",
                      "Shipping", "Fee Percent", "Other Costs", "Profit", "Margin", "ROI",
                      "Score", "Status", "eBay URL", "Amazon URL", "Notes")
                      .joinToString(",") { csvCell(it) }
                    val rows = savedDeals.joinToString("\n") { d ->
                      val usableEstimate = d.estimateAvailable && !d.compositeEstimateNeedsRecheck()
                      listOf(d.name, d.category, d.ebayPrice.toString(), if (usableEstimate) d.amazonPrice.toString() else "",
                        d.shipping.toString(), if (usableEstimate) d.feePercent.toString() else "", if (usableEstimate) d.otherCosts.toString() else "",
                        if (usableEstimate) "%.2f".format(Locale.US, d.profit) else "", if (usableEstimate) "%.2f".format(Locale.US, d.margin) else "",
                        if (usableEstimate) "%.2f".format(Locale.US, d.roi) else "", if (usableEstimate) d.score.toString() else "", d.status,
                        d.ebayUrl, d.amazonUrl, d.notes + if (d.compositeEstimateNeedsRecheck()) "\nIdentity or quantity estimate requires recheck." else "").joinToString(",") { csvCell(it) }
                    }
                    csvContent = header + "\n" + rows
                    csvLauncher.launch("FlipFinder_Deals.csv")
                  }, modifier = Modifier.fillMaxWidth()) { Text("Export Deals to CSV Spreadsheet") }
                  if (exportMessage.isNotBlank()) Text(exportMessage)
                  }

                  // -----------------------------------------------------
                  // SAVED DEALS
                  // -----------------------------------------------------
                  HorizontalDivider()
                  CompactHeader("Saved Deals", savedExpanded, { savedExpanded = !savedExpanded }, "${savedDeals.size} deals")
                  if (savedExpanded) {
                  CompactHeader("Filters & sort", savedFiltersExpanded, { savedFiltersExpanded = !savedFiltersExpanded })
                  if (savedFiltersExpanded) {
                  MoneyInput("Minimum profit filter (\$)", filterMinimumProfit) { filterMinimumProfit = it }
                  MoneyInput("Minimum ROI filter (%)", filterMinimumROI) { filterMinimumROI = it }
                  Text("Category filter")
                  CategoryPicker(filterCategory, { filterCategory = it }, listOf("All Categories") + productCategories)
                  Button(onClick = { sortDescending = !sortDescending },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (sortDescending) "Sort: Highest Profit First" else "Sort: Lowest Profit First")
                  }
                  }
                  Text("${filteredDeals.size} of ${savedDeals.size} deals", style = MaterialTheme.typography.labelSmall)
                  filteredDeals.forEach { deal ->
                    key(deal.sourceKey, deal.name, deal.ebayUrl, deal.amazonUrl, deal.ebayPrice, deal.amazonPrice) {
                    FinderCard(Modifier.fillMaxWidth()) {
                      Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        var detailsOpen by remember(deal.sourceKey, deal.name, deal.ebayUrl) { mutableStateOf(false) }
                        val savedAsin = remember(deal.amazonUrl, deal.sourceKey) {
                          resolvedHistoryAsin(amazonUrl = deal.amazonUrl, sourceKey = deal.sourceKey)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                          if (deal.confidenceAtScan.isNotBlank()) Text(deal.confidenceAtScan,
                            color = when (deal.confidenceAtScan) {
                              "High" -> Color(0xFF4ADE80); "Medium" -> Color(0xFFFBBF24); else -> MaterialTheme.colorScheme.error
                            }, style = MaterialTheme.typography.labelMedium)
                          Spacer(Modifier.weight(1f))
                          Text(deal.status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          if (deal.imageUrl.isNotBlank()) AsyncImage(model = deal.imageUrl, contentDescription = deal.name, modifier = Modifier.size(52.dp))
                          Column(Modifier.weight(1f)) {
                            Text(deal.name, style = MaterialTheme.typography.titleSmall)
                            Text(listOfNotNull(deal.rankAtScan?.let { "#${String.format(Locale.US, "%,d", it)} at scan" }, deal.category).joinToString(" · "),
                              style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                          }
                        }
                        CopyIdentifierLine("ASIN", savedAsin.orEmpty())
                        if (deal.scarcityAtScan.isNotBlank()) Text(deal.scarcityAtScan + " · at scan", color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelSmall)
                        if (deal.compositeEstimateNeedsRecheck())
                          Text("Old identity or quantity estimate · recheck exact listing", color = Color(0xFFFBBF24))
                        else if (deal.estimateAvailable) {
                          DetailLine(if (deal.quantityLabel.isNotBlank()) "Net / Amazon pack" else "Estimated net profit", money(deal.profit), true,
                            if (deal.profit > 0) Color(0xFF4ADE80) else MaterialTheme.colorScheme.error)
                          Text("Margin ${percent(deal.margin)} · ROI ${percent(deal.roi)}", style = MaterialTheme.typography.bodySmall)
                        } else Text("Unpriced · watching only", color = Color(0xFFFBBF24))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.small).padding(9.dp)) {
                            Text("eBay · saved cost", style = MaterialTheme.typography.labelMedium)
                            Text(money(deal.ebayPrice + deal.shipping), style = MaterialTheme.typography.titleMedium)
                          }
                          Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceContainerLowest, MaterialTheme.shapes.small).padding(9.dp)) {
                            Text("Amazon · saved price", style = MaterialTheme.typography.labelMedium)
                            Text(if (deal.estimateAvailable && !deal.compositeEstimateNeedsRecheck()) money(deal.amazonPrice) else "Unavailable", style = MaterialTheme.typography.titleMedium)
                          }
                        }
                        if (deal.quantityLabel.isNotBlank()) {
                          Text(deal.quantityLabel, style = MaterialTheme.typography.labelSmall)
                          deal.lotCostAtScan?.let { DetailLine("Full lot cost at scan", money(it)) }
                          if (!deal.compositeEstimateNeedsRecheck())
                            deal.lotCashAtScan?.let { DetailLine("Full lot cash at scan", money(it), color = if (it > 0) Color(0xFF4ADE80) else MaterialTheme.colorScheme.error) }
                          Text("Packaging review required", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFBBF24))
                        }
                        StoredHistoricalDataSection(
                          savedAsin, historyPeriod,
                          "Add the exact Amazon.com product link in Deal details → Edit. A full product URL with its ASIN is needed; shortened links are not resolved automatically.")
                        CompactHeader("Deal details", detailsOpen, { detailsOpen = !detailsOpen })
                        if (detailsOpen) {
                        ProductLink("Open eBay listing", deal.ebayUrl)
                        ProductLink("Open Amazon product", deal.amazonUrl)
                        if (deal.notes.isNotBlank()) Text("Notes: ${deal.notes}")
                        Text("Update inventory status")
                        StatusPicker(deal.status) { newStatus ->
                          val index = savedDeals.indexOf(deal)
                          if (index >= 0) {
                            val updated = savedDeals.toMutableList()
                            updated[index] = deal.copy(status = newStatus)
                            persist(updated)
                          }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          Button(onClick = {
                            editingDeal = deal
                            editName = deal.name
                            editCategory = deal.category
                            editEbay = deal.ebayPrice.toString()
                            editAmazon = if (deal.estimateAvailable) deal.amazonPrice.toString() else ""
                            editShipping = deal.shipping.toString()
                            editFee = if (deal.estimateAvailable) deal.feePercent.toString() else ""
                            editOther = if (deal.estimateAvailable) deal.otherCosts.toString() else ""
                            editEbayUrl = deal.ebayUrl
                            editAmazonUrl = deal.amazonUrl
                            editNotes = deal.notes
                            editStatus = deal.status
                            editMessage = ""
                          }) { Text("Edit") }
                          OutlinedButton(onClick = { deleteDeal = deal }) { Text("Delete") }
                        }
                        }
                      }
                    }
                  }
                  }
                  if (savedDeals.isEmpty()) {
                    Text("No saved deals yet. Save a search result, history result or calculator deal.")
                  }
                  }
                      } // Saved page
                    } // Page selection
                  } // Scrollable content
                } // SelectionContainer
              } // SaveableStateProvider
            } // Weighted content box
            FlipFinderBottomBar(activePage, scanning, networkPaused) { openPage(it) }
          } // Fixed header + content + navigation
        } // Content color provider

        if (managePresets) {
          AlertDialog(onDismissRequest = { managePresets = false }, title = { Text("Saved searches") },
            text = {
              Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (presets.isEmpty()) Text("No saved searches yet.")
                presets.forEach { preset ->
                  FinderCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(8.dp)) {
                      Text(preset.name, style = MaterialTheme.typography.titleSmall)
                      Text(preset.settings.optString("productSearch").ifBlank { "Automatic search" },
                        style = MaterialTheme.typography.labelSmall)
                      Row {
                        TextButton(onClick = { applyPreset(preset); managePresets = false }, enabled = !scanning) { Text("Load") }
                        TextButton(onClick = { managePresets = false; openPresetAction("rename", preset) }) { Text("Rename") }
                        TextButton(onClick = { managePresets = false; openPresetAction("duplicate", preset) }) { Text("Copy") }
                      }
                      Row {
                        TextButton(onClick = { managePresets = false; openPresetAction("update", preset) }, enabled = !scanning) { Text("Update settings") }
                        TextButton(onClick = { managePresets = false; openPresetAction("delete", preset) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                      }
                    }
                  }
                }
              }
            }, confirmButton = { TextButton(onClick = { managePresets = false }) { Text("Done") } })
        }
        if (presetAction.isNotBlank()) {
          val action = presetAction
          val target = presetTarget
          val named = action in listOf("create", "rename", "duplicate")
          AlertDialog(onDismissRequest = { presetAction = ""; presetTarget = null },
            title = { Text(when (action) {
              "rename" -> "Rename search"; "duplicate" -> "Copy search"; "update" -> "Update saved search?"
              "delete" -> "Delete saved search?"; else -> "Save search preset"
            }) },
            text = {
              Column {
                if (named) OutlinedTextField(presetName, { presetName = it.take(80); presetError = "" },
                  label = { Text("Search name") }, singleLine = true)
                else Text(if (action == "update") "Replace ${target?.name.orEmpty()} with your current search settings?"
                  else "Delete ${target?.name.orEmpty()}? Your deals will not be affected.")
                if (presetError.isNotBlank()) Text(presetError, color = MaterialTheme.colorScheme.error)
              }
            },
            confirmButton = {
              TextButton(enabled = !scanning, onClick = {
                val name = presetName.trim()
                val duplicate = presets.any { it.name.equals(name, true) && !(action == "rename" && it.id == target?.id) }
                if (named && (name.isBlank() || duplicate)) {
                  presetError = if (name.isBlank()) "Enter a name." else "Choose a unique name."
                } else {
                  when (action) {
                    "create", "duplicate" -> {
                      val created = SearchPreset(java.util.UUID.randomUUID().toString(), name,
                        if (action == "duplicate" && target != null) JSONObject(target.settings.toString()) else capturePreset())
                      persistPresets(presets + created)
                      if (action == "create") {
                        activePresetId = created.id; presetPrefs.edit().putString("active", created.id).apply()
                      }
                    }
                    "rename" -> if (target != null) persistPresets(presets.map { if (it.id == target.id) it.copy(name = name) else it })
                    "update" -> if (target != null) {
                      persistPresets(presets.map { if (it.id == target.id) it.copy(settings = capturePreset()) else it })
                      activePresetId = target.id; presetPrefs.edit().putString("active", target.id).apply()
                    }
                    "delete" -> if (target != null) {
                      persistPresets(presets.filterNot { it.id == target.id })
                      if (activePresetId == target.id) {
                        activePresetId = ""; presetPrefs.edit().remove("active").apply()
                      }
                    }
                  }
                  presetAction = ""; presetTarget = null
                }
              }) { Text(if (action == "delete") "Delete" else "Save") }
            }, dismissButton = { TextButton(onClick = { presetAction = ""; presetTarget = null }) { Text("Cancel") } })
        }
        if (settingsOpen) {
          AlertDialog(onDismissRequest = { settingsOpen = false },
            title = { Text("Settings") },
            text = {
              Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                CompactDropdown(accentName, accentOptions, { value ->
                  accentName = value
                  themePrefs.edit().putString("accent", value).apply()
                })
                OutlinedButton(onClick = { settingsOpen = false; confirmAction = "discovery" },
                  enabled = !scanning, modifier = Modifier.fillMaxWidth()) { Text("Reset discovery memory") }
                HorizontalDivider()
                KeepaConnectionSettings()
                HorizontalDivider()
                Text("Historical data", style = MaterialTheme.typography.titleMedium)
                Text("Historical period", style = MaterialTheme.typography.labelMedium)
                HistoryTabs(historyPeriod) { historyPeriod = it }
                Text("Keepa charts are loaded on demand. Older imported or recorded observations, if any, are separate from the Keepa chart.",
                  style = MaterialTheme.typography.labelSmall)
                CompactCheck("Retain older local observations beyond one year", retainLifetime, { retainLifetime = it },
                  enabled = !scanning && !amazonPriceLoading && !priceDataBusy)
                OutlinedButton(onClick = { settingsOpen = false; confirmAction = "prices" },
                  enabled = !scanning && !amazonSearching && !amazonPriceLoading && !priceDataBusy,
                  modifier = Modifier.fillMaxWidth()) {
                  Text("Clear old local price history")
                }
                if (priceDataMessage.isNotBlank()) Text(priceDataMessage, style = MaterialTheme.typography.bodySmall)
              }
            },
            confirmButton = { TextButton(onClick = { settingsOpen = false }) { Text("Done") } })
        }

        importProduct?.let { product ->
          AlertDialog(onDismissRequest = { if (!priceDataBusy) importProduct = null },
            title = { Text("Import history · ${product.asin}") },
            text = {
              Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text("Paste authorized US history for this exact ASIN and its current main category. Use total USD prices including shipping. Blank or - means unavailable; no values are inferred.",style=MaterialTheme.typography.bodySmall)
                Text("timestamp,amazon,fba,fbm,rank,lowest",style=MaterialTheme.typography.labelMedium)
                Text("Timestamp: YYYY-MM-DD (UTC) or ISO date/time ending Z. Lowest is optional, but needed for historical profit calculations.",style=MaterialTheme.typography.labelSmall)
                if (!retainLifetime) Text("Only the last 365 days are retained.",style=MaterialTheme.typography.labelSmall)
                OutlinedTextField(importText,{ importText=it },modifier=Modifier.fillMaxWidth(),minLines=4,maxLines=8,
                  label={ Text("CSV data") },enabled=!priceDataBusy)
                if (importMessage.isNotBlank()) Text(importMessage,style=MaterialTheme.typography.bodySmall)
              }
            },
            confirmButton = {
              TextButton(enabled=!priceDataBusy && !scanning && importText.isNotBlank(),onClick={
                val data=importText
                val retention=if (retainLifetime) null else 365
                priceDataBusy=true
                scope.launch {
                  try {
                    val count = withContext(Dispatchers.IO) {
                      val events = parseMarketImport(data,product)
                      val cutoff = retention?.let { System.currentTimeMillis()-it.toLong()*DAY_MS } ?: 0L
                      val kept = events.filter { it.timestamp >= cutoff }
                      PriceObservationStore(context).use { it.writeEvents(product.asin.uppercase(Locale.US),kept,retention) }
                      kept.map { it.timestamp }.distinct().size
                    }
                    val prior = withContext(Dispatchers.IO) { PriceObservationStore(context).use { it.prior(product.asin.uppercase(Locale.US),retention) } }
                    ScanRuntime.scannerResults=ScanRuntime.scannerResults.map { row ->
                      if (row.amazon.asin.equals(product.asin,true)) row.copy(historicalPrices=prior) else row
                    }
                    MarketUi.revision++
                    importMessage="Imported $count retained timestamp(s)."
                  } catch (e: CancellationException) { throw e }
                  catch (e: Exception) { importMessage=e.message ?: "Import failed." }
                  finally { priceDataBusy=false }
                }
              }) { Text(if (priceDataBusy) "Importing…" else "Import") }
            },dismissButton={ TextButton(onClick={ importProduct=null },enabled=!priceDataBusy) { Text("Close") } })
        }

        if (confirmAction.isNotBlank()) {
          val action = confirmAction
          val title = when (action) {
            "results" -> "Clear search results?"
            "history" -> "Clear search history?"
            "amazonSearch" -> "Clear Amazon product search?"
            "discovery" -> "Reset discovery memory?"
            else -> "Clear observed price history?"
          }
          val message = when (action) {
            "results" -> "Current results will be removed. Saved deals, search history and discovery memory will be kept."
            "history" -> "Archived product results will be removed. Current results, price observations, saved deals and discovery memory will be kept."
            "amazonSearch" -> "The search keywords and current Amazon product results will be cleared. Your calculator, saved deals, search history and Keepa connection will be kept."
            "discovery" -> "Keyword rotation, exploration pages and discovery memory will reset. Retained search history and saved deals can still identify previously seen listings. Existing results and price history will be kept."
            else -> "All locally recorded or imported price and rank observations will be erased. Saved deals and search history will be kept. Historical opportunities will be removed from current results."
          }
          AlertDialog(onDismissRequest = {
            confirmAction = ""
            if (action == "prices") settingsOpen = true
          }, title = { Text(title) },
            text = { Text(message) }, confirmButton = {
              TextButton(onClick = {
                confirmAction = ""
                if (!ScanRuntime.scanning) when (action) {
                  "results" -> { ScanRuntime.clearResults(); expandedResults.clear(); expandedListingGroups.clear(); resultDisplayLimit = RESULT_DISPLAY_STEP }
                  "history" -> { ScanRuntime.clearHistory(context); historyEntryExpanded.clear() }
                  "amazonSearch" -> {
                    if (!amazonSearching && !amazonPriceLoading && !priceDataBusy) {
                      amazonSearchQuery = ""
                      amazonProducts = emptyList()
                      amazonSearchMessage = ""
                      manualOffers.clear()
                      manualOfferMessages.clear()
                      manualLoadingAsin = ""
                    }
                  }
                  "discovery" -> { discoveryPrefs(context).edit().clear().apply()
                    ReverseCatalogCache.clear() }
                  "prices" -> {
                    settingsOpen = true
                    if (!amazonSearching && !amazonPriceLoading && !priceDataBusy) {
                      priceDataMessage = ""
                      priceDataBusy = true
                      scope.launch {
                        try {
                          withContext(Dispatchers.IO) { PriceObservationStore(context).use { db -> db.clear() } }
                          ScanRuntime.scannerResults = ScanRuntime.scannerResults.map { it.copy(historicalPrices = emptyList()) }
                          MarketUi.revision++
                          priceDataMessage = "Observed price history cleared."
                        } catch (e: Exception) {
                          priceDataMessage = "Could not clear price history: ${e.javaClass.simpleName}"
                        } finally { priceDataBusy = false }
                      }
                    }
                  }
                  else -> Unit
                }
              }) { Text("Confirm") }
            }, dismissButton = { TextButton(onClick = {
              confirmAction = ""
              if (action == "prices") settingsOpen = true
            }) { Text("Cancel") } })
        }

        // -----------------------------------------------------
        // EDIT DEAL DIALOG
        // -----------------------------------------------------
        if (editingDeal != null) {
          AlertDialog(
            onDismissRequest = { editingDeal = null },
            title = { Text("Edit Deal") },
            text = {
              Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(editName, { editName = it }, label = { Text("Product name") })
                CategoryPicker(editCategory, { editCategory = it })
                MoneyInput("eBay price", editEbay) { editEbay = it }
                MoneyInput("Amazon price", editAmazon) { editAmazon = it }
                MoneyInput("Shipping", editShipping) { editShipping = it }
                MoneyInput("Fee percent", editFee) { editFee = it }
                MoneyInput("Other costs", editOther) { editOther = it }
                OutlinedTextField(editEbayUrl, { editEbayUrl = it }, label = { Text("eBay URL") })
                OutlinedTextField(editAmazonUrl, { editAmazonUrl = it }, label = { Text("Amazon URL") })
                OutlinedTextField(editNotes, { editNotes = it }, label = { Text("Notes") })
                StatusPicker(editStatus, { editStatus = it })
                if (editMessage.isNotBlank()) Text(editMessage)
              }
            },
            confirmButton = {
              TextButton(onClick = {
                val old = editingDeal
                val index = savedDeals.indexOf(old)
                val buy = nonnegative(editEbay)
                val sale = nonnegative(editAmazon)
                val ship = nonnegative(editShipping)
                val fee = validFee(editFee)
                val extra = nonnegative(editOther)
                if (old != null && index >= 0 && editName.isNotBlank() &&
                  buy != null && sale != null && ship != null &&
                  fee != null && extra != null) {
                  val updated = savedDeals.toMutableList()
                  updated[index] = Deal(editName, buy, sale, ship, fee, extra,
                    editCategory, editEbayUrl, editAmazonUrl, editNotes, editStatus,
                    sourceKey = if (editEbayUrl == old.ebayUrl && editAmazonUrl == old.amazonUrl) old.sourceKey else "", estimateAvailable = true,
                    imageUrl = old.imageUrl.takeIf { editAmazonUrl == old.amazonUrl }.orEmpty(),
                    rankAtScan = old.rankAtScan.takeIf { editAmazonUrl == old.amazonUrl },
                    confidenceAtScan = old.confidenceAtScan.takeIf { editEbayUrl == old.ebayUrl && editAmazonUrl == old.amazonUrl }.orEmpty(),
                    basisAtScan = old.basisAtScan.takeIf { buy == old.ebayPrice && sale == old.amazonPrice && ship == old.shipping && fee == old.feePercent && extra == old.otherCosts }.orEmpty(),
                    quantityLabel = old.quantityLabel.takeIf { editEbayUrl == old.ebayUrl && editAmazonUrl == old.amazonUrl }.orEmpty(),
                    lotCostAtScan = old.lotCostAtScan.takeIf { buy == old.ebayPrice && ship == old.shipping && editEbayUrl == old.ebayUrl },
                    lotCashAtScan = old.lotCashAtScan.takeIf { buy == old.ebayPrice && sale == old.amazonPrice && ship == old.shipping && fee == old.feePercent && extra == old.otherCosts && editEbayUrl == old.ebayUrl && editAmazonUrl == old.amazonUrl },
                    scarcityAtScan = old.scarcityAtScan.takeIf { editEbayUrl == old.ebayUrl && editAmazonUrl == old.amazonUrl }.orEmpty())
                  persist(updated)
                  editingDeal = null
                } else {
                  editMessage = "Enter a product name and valid nonnegative prices and costs. Fee must be 0–100%."
                }
              }) { Text("Save Changes") }
            },
            dismissButton = { TextButton(onClick = { editingDeal = null }) { Text("Cancel") } }
          )
        }

        // -----------------------------------------------------
        // DELETE DEAL DIALOG
        // -----------------------------------------------------
        if (deleteDeal != null) {
          AlertDialog(
            onDismissRequest = { deleteDeal = null },
            title = { Text("Delete Deal?") },
            text = { Text("Are you sure you want to delete ${deleteDeal?.name}?") },
            confirmButton = {
              TextButton(onClick = {
                val updated = savedDeals.toMutableList()
                updated.remove(deleteDeal)
                persist(updated)
                deleteDeal = null
              }) { Text("Confirm Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteDeal = null }) { Text("Cancel") } }
          )
        }
      }
    }
  }
  private fun showCrashDiagnostic(report: String) {
    val padding = (20 * resources.displayMetrics.density).toInt()
    val container = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(android.graphics.Color.WHITE)
      setPadding(padding, padding * 2, padding, padding * 2)
    }
    container.addView(TextView(this).apply {
      text = "FlipFinder startup diagnostic"
      textSize = 21f
      setTextColor(android.graphics.Color.BLACK)
    })
    container.addView(TextView(this).apply {
      text = "The previous session ended unexpectedly. Your saved deals and settings have not been cleared. Copy the report below if you need help."
      textSize = 15f
      setTextColor(android.graphics.Color.BLACK)
      setPadding(0, padding / 2, 0, padding / 2)
    })
    container.addView(TextView(this).apply {
      text = report
      textSize = 12f
      setTextColor(android.graphics.Color.BLACK)
      setTextIsSelectable(true)
    })
    container.addView(AndroidButton(this).apply {
      text = "Try opening FlipFinder again"
      setOnClickListener { CrashDiagnostics.clear(this@MainActivity); recreate() }
    })
    val scroll = ScrollView(this).apply {
      setBackgroundColor(android.graphics.Color.WHITE)
      addView(container)
    }
    setContentView(scroll)
  }
}
