
package com.flipfinder.app

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private const val WORKER_URL =
    "https://flipfinder-api.timsgleasman.workers.dev/"

private const val AMAZON_FEE_PERCENT = 15.0
private const val SCAN_LIMIT = 10

val productCategories = listOf(
    "Electronics", "Toys & Games", "Tools & Home Improvement",
    "Home & Kitchen", "Clothing & Shoes", "Sports & Outdoors",
    "Collectibles", "Automotive", "Health & Beauty", "Other"
)

val inventoryStatuses = listOf(
    "Watching", "Purchased", "Listed on Amazon", "Sold", "Not Profitable"
)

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
    val model: String
)

data class AmazonProduct(
    val title: String,
    val asin: String,
    val brand: String,
    val url: String,
    val imageUrl: String,
    val identifiers: List<String>,
    val model: String,
    val rank: Int?,
    val rankCategory: String
)

data class AmazonOffer(
    val fulfillment: String,
    val listingPrice: Double,
    val shipping: Double,
    val totalPrice: Double,
    val currency: String
)

data class AmazonPriceResult(
    val lowestOffer: AmazonOffer?,
    val nextLowestFba: AmazonOffer?,
    val featuredPrice: Double?,
    val offerCount: Int
)

data class ScannerDeal(
    val ebay: EbayListing,
    val amazon: AmazonProduct,
    val pricing: AmazonPriceResult,
    val buyingTotal: Double,
    val sellingPrice: Double,
    val estimatedFee: Double,
    val profit: Double,
    val margin: Double
)

enum class ScannerSort {
    PROFIT, RANK, NAME, BUYING_PRICE, MARGIN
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
    val status: String = "Watching"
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

private fun normalized(value: String): String =
    value.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]"), "")

private fun jsonIdentifiers(item: JSONObject): List<String> {
    val found = mutableListOf<String>()
    val groups = item.optJSONArray("identifiers") ?: JSONArray()

    for (i in 0 until groups.length()) {
        val group = groups.optJSONObject(i) ?: continue
        val values = group.optJSONArray("identifiers") ?: continue

        for (j in 0 until values.length()) {
            val identifier = values.optJSONObject(j)
                ?.optString("identifier", "")
                ?.filter { it.isDigit() }
                ?: continue

            if (identifier.length >= 8) found.add(identifier)
        }
    }

    return found.distinct()
}

private fun ebayAspect(item: JSONObject, requested: String): String {
    val aspects = item.optJSONArray("localizedAspects") ?: JSONArray()

    for (i in 0 until aspects.length()) {
        val aspect = aspects.optJSONObject(i) ?: continue
        if (aspect.optString("name").equals(requested, true)) {
            return aspect.optString("value", "")
        }
    }
    return ""
}

suspend fun searchEbay(query: String): List<EbayListing> =
    withContext(Dispatchers.IO) {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = URL("${WORKER_URL}search?q=$encodedQuery&limit=10")
        val connection = url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 20000

            val code = connection.responseCode
            val stream = if (code in 200..299)
                connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }

            if (code !in 200..299) {
                throw Exception("eBay server error $code: $response")
            }

            val json = JSONObject(response)
            val items = json.optJSONArray("itemSummaries") ?: JSONArray()
            val results = mutableListOf<EbayListing>()

            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val priceObject = item.optJSONObject("price") ?: JSONObject()
                val price = priceObject.optString("value").toDoubleOrNull() ?: 0.0
                val currency = priceObject.optString("currency", "USD")

                val shippingOptions = item.optJSONArray("shippingOptions")
                var shipping: Double? = null
                var shippingText = "Shipping unknown"

                if (shippingOptions != null && shippingOptions.length() > 0) {
                    val option = shippingOptions.optJSONObject(0)
                    val cost = option?.optJSONObject("shippingCost")

                    if (cost != null) {
                        shipping = cost.optString("value").toDoubleOrNull()
                        if (shipping != null) {
                            shippingText = "$currency " +
                                "%.2f".format(Locale.US, shipping)
                        }
                    }
                }

                val identifiers = mutableListOf<String>()
                val gtin = item.optString("gtin", "")
                    .filter { it.isDigit() }

                if (gtin.length >= 8) identifiers.add(gtin)

                val gtins = item.optJSONArray("gtins") ?: JSONArray()
                for (j in 0 until gtins.length()) {
                    val value = gtins.optString(j).filter { it.isDigit() }
                    if (value.length >= 8) identifiers.add(value)
                }

                results.add(
                    EbayListing(
                        title = item.optString("title", "Untitled listing"),
                        price = price,
                        currency = currency,
                        condition = item.optString("condition", "Not specified"),
                        url = item.optString("itemWebUrl", ""),
                        shipping = shipping,
                        shippingText = shippingText,
                        identifiers = identifiers.distinct(),
                        brand = ebayAspect(item, "Brand"),
                        model = ebayAspect(item, "Model")
                            .ifBlank { ebayAspect(item, "MPN") }
                    )
                )
            }

            results
        } finally {
            connection.disconnect()
        }
    }

suspend fun searchAmazon(query: String): List<AmazonProduct> =
    withContext(Dispatchers.IO) {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = URL("${WORKER_URL}amazon-search?q=$encodedQuery")
        val connection = url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 25000

            val code = connection.responseCode
            val stream = if (code in 200..299)
                connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }

            if (code !in 200..299) {
                throw Exception("Amazon server error $code: $response")
            }

            val json = JSONObject(response)
            if (!json.optBoolean("success", true)) {
                throw Exception(json.optString("error", "Amazon search failed."))
            }

            val resultsObject = json.optJSONObject("results") ?: json
            val items = resultsObject.optJSONArray("items")
                ?: json.optJSONArray("items") ?: JSONArray()

            val products = mutableListOf<AmazonProduct>()

            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val asin = item.optString("asin", "").trim()
                if (asin.isBlank()) continue

                val summary = item.optJSONArray("summaries")?.optJSONObject(0)
                val title = summary?.optString("itemName", "")
                    ?.takeIf { it.isNotBlank() }
                    ?: item.optString("title", "Amazon product")

                val brand = summary?.optString("brand", "")
                    ?.takeIf { it.isNotBlank() }
                    ?: item.optString("brand", "")

                val model = summary?.optString("modelNumber", "")
                    ?.takeIf { it.isNotBlank() }
                    ?: summary?.optString("partNumber", "")
                    ?: ""

                var imageUrl = ""
                val imageGroups = item.optJSONArray("images") ?: JSONArray()

                if (imageGroups.length() > 0) {
                    val imageList = imageGroups.optJSONObject(0)
                        ?.optJSONArray("images") ?: JSONArray()

                    for (j in 0 until imageList.length()) {
                        val image = imageList.optJSONObject(j) ?: continue
                        val variant = image.optString("variant", "")
                        val link = image.optString("link", "")

                        if (link.isNotBlank()) {
                            imageUrl = link
                            if (variant.equals("MAIN", true)) break
                        }
                    }
                }

                var rank: Int? = null
                var rankCategory = ""
                val salesRanks = item.optJSONArray("salesRanks") ?: JSONArray()

                for (j in 0 until salesRanks.length()) {
                    val group = salesRanks.optJSONObject(j) ?: continue
                    val classification =
                        group.optJSONArray("classificationRanks") ?: JSONArray()

                    if (classification.length() > 0) {
                        val rankItem = classification.optJSONObject(0)
                        val value = rankItem?.optInt("rank", -1) ?: -1

                        if (value > 0) {
                            rank = value
                            rankCategory = rankItem?.optString("title", "")
                                ?: ""
                            break
                        }
                    }

                    val display =
                        group.optJSONArray("displayGroupRanks") ?: JSONArray()

                    if (rank == null && display.length() > 0) {
                        val rankItem = display.optJSONObject(0)
                        val value = rankItem?.optInt("rank", -1) ?: -1

                        if (value > 0) {
                            rank = value
                            rankCategory = rankItem?.optString("title", "")
                                ?: ""
                        }
                    }
                }

                products.add(
                    AmazonProduct(
                        title = title,
                        asin = asin,
                        brand = brand,
                        url = "https://www.amazon.com/dp/$asin",
                        imageUrl = imageUrl,
                        identifiers = jsonIdentifiers(item),
                        model = model,
                        rank = rank,
                        rankCategory = rankCategory
                    )
                )
            }

            products.distinctBy { it.asin }
        } finally {
            connection.disconnect()
        }
    }

/*
 * Conservative matching:
 * 1. Exact UPC/EAN/GTIN match.
 * 2. Otherwise, exact normalized title plus matching brand.
 * 3. Otherwise, exact model plus matching brand.
 *
 * Similar titles alone are not accepted.
 */
private fun findConfidentMatch(
    ebay: EbayListing,
    products: List<AmazonProduct>
): AmazonProduct? {
    val ebayIds = ebay.identifiers.toSet()

    if (ebayIds.isNotEmpty()) {
        val identifierMatch = products.firstOrNull { product ->
            product.identifiers.any { it in ebayIds }
        }
        if (identifierMatch != null) return identifierMatch
    }

    val ebayTitle = normalized(ebay.title)
    val ebayBrand = normalized(ebay.brand)
    val ebayModel = normalized(ebay.model)

    if (ebayTitle.isNotBlank() && ebayBrand.isNotBlank()) {
        val exactTitleMatch = products.firstOrNull { product ->
            normalized(product.title) == ebayTitle &&
                normalized(product.brand) == ebayBrand
        }
        if (exactTitleMatch != null) return exactTitleMatch
    }

    if (ebayModel.isNotBlank() && ebayBrand.isNotBlank()) {
        return products.firstOrNull { product ->
            normalized(product.model) == ebayModel &&
                normalized(product.brand) == ebayBrand
        }
    }

    return null
}

/*
 * Retrieves Amazon New offers.
 * If the lowest offer is FBM, the next-lowest FBA offer is also returned.
 */
suspend fun fetchAmazonPrice(asin: String): AmazonPriceResult =
    withContext(Dispatchers.IO) {
        val encodedAsin = URLEncoder.encode(asin, "UTF-8")
        val url = URL("${WORKER_URL}amazon-price?asin=$encodedAsin")
        val connection = url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 25000

            val code = connection.responseCode
            val stream = if (code in 200..299)
                connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }

            if (code !in 200..299) {
                throw Exception("Amazon pricing error $code: $response")
            }

            val root = JSONObject(response)
            val responses = root.optJSONArray("responses")
                ?: throw Exception("Amazon returned no pricing response.")

            if (responses.length() == 0) {
                throw Exception("Amazon returned an empty pricing response.")
            }

            val first = responses.optJSONObject(0) ?: JSONObject()
            val statusCode = first.optJSONObject("status")
                ?.optInt("statusCode", 0) ?: 0

            if (statusCode !in 200..299) {
                throw Exception("Amazon pricing request failed. Status: $statusCode")
            }

            val body = first.optJSONObject("body")
                ?: throw Exception("Amazon pricing response had no body.")

            val offers = mutableListOf<AmazonOffer>()
            val groups = body.optJSONArray("lowestPricedOffers") ?: JSONArray()

            for (i in 0 until groups.length()) {
                val group = groups.optJSONObject(i) ?: continue
                val offerList = group.optJSONArray("offers") ?: continue

                for (j in 0 until offerList.length()) {
                    val offer = offerList.optJSONObject(j) ?: continue

                    val raw = offer.optString(
                        "fulfillmentType",
                        offer.optString("fulfillmentChannel", "")
                    )

                    val fulfillment = when {
                        raw.contains("AFN", true) ||
                            raw.contains("AMAZON", true) ||
                            raw.contains("FBA", true) -> "FBA"

                        raw.contains("MFN", true) ||
                            raw.contains("MERCHANT", true) ||
                            raw.contains("FBM", true) -> "FBM"

                        else -> "Unknown"
                    }

                    val listingObject =
                        offer.optJSONObject("listingPrice") ?: continue
                    val listing = listingObject.optDouble("amount", -1.0)
                    if (listing < 0) continue

                    val currency =
                        listingObject.optString("currencyCode", "USD")

                    val shippingOptions =
                        offer.optJSONArray("shippingOptions")

                    var shipping = 0.0
                    if (shippingOptions != null &&
                        shippingOptions.length() > 0
                    ) {
                        val shippingPrice = shippingOptions
                            .optJSONObject(0)
                            ?.optJSONObject("price")

                        if (shippingPrice != null) {
                            shipping = shippingPrice.optDouble("amount", 0.0)
                        }
                    }

                    offers.add(
                        AmazonOffer(
                            fulfillment,
                            listing,
                            shipping,
                            listing + shipping,
                            currency
                        )
                    )
                }
            }

            val sorted = offers.sortedBy { it.totalPrice }
            val lowest = sorted.firstOrNull()

            val nextFba = if (lowest?.fulfillment == "FBM") {
                sorted.firstOrNull { it.fulfillment == "FBA" }
            } else null

            var featuredPrice: Double? = null
            val featured = body.optJSONArray("featuredBuyingOptions")
                ?: JSONArray()

            for (i in 0 until featured.length()) {
                val option = featured.optJSONObject(i) ?: continue
                val segments =
                    option.optJSONArray("segmentedFeaturedOffers") ?: continue

                for (j in 0 until segments.length()) {
                    val segment = segments.optJSONObject(j) ?: continue
                    val priceSegments =
                        segment.optJSONArray("featuredOfferSegments")
                            ?: continue

                    for (k in 0 until priceSegments.length()) {
                        val priceSegment =
                            priceSegments.optJSONObject(k) ?: continue

                        val amount = priceSegment
                            .optJSONObject("listingPrice")
                            ?.optDouble("amount", -1.0) ?: -1.0

                        if (amount >= 0) {
                            featuredPrice = amount
                            break
                        }
                    }
                    if (featuredPrice != null) break
                }
                if (featuredPrice != null) break
            }

            if (lowest == null) {
                throw Exception("Amazon did not return any New offers.")
            }

            AmazonPriceResult(lowest, nextFba, featuredPrice, offers.size)
        } finally {
            connection.disconnect()
        }
    }

fun loadDeals(context: Context): MutableList<Deal> {
    val prefs = context.getSharedPreferences("FlipFinderDeals", Context.MODE_PRIVATE)
    val array = JSONArray(prefs.getString("deals", "[]") ?: "[]")
    val deals = mutableListOf<Deal>()

    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        deals.add(
            Deal(
                item.optString("name", ""),
                item.optDouble("ebayPrice", 0.0),
                item.optDouble("amazonPrice", 0.0),
                item.optDouble("shipping", 0.0),
                item.optDouble("feePercent", 15.0),
                item.optDouble("otherCosts", 0.0),
                item.optString("category", "Other"),
                item.optString("ebayUrl", ""),
                item.optString("amazonUrl", ""),
                item.optString("notes", ""),
                item.optString("status", "Watching")
            )
        )
    }
    return deals
}

fun saveDeals(context: Context, deals: List<Deal>) {
    val array = JSONArray()

    deals.forEach { deal ->
        val item = JSONObject()
        item.put("name", deal.name)
        item.put("ebayPrice", deal.ebayPrice)
        item.put("amazonPrice", deal.amazonPrice)
        item.put("shipping", deal.shipping)
        item.put("feePercent", deal.feePercent)
        item.put("otherCosts", deal.otherCosts)
        item.put("category", deal.category)
        item.put("ebayUrl", deal.ebayUrl)
        item.put("amazonUrl", deal.amazonUrl)
        item.put("notes", deal.notes)
        item.put("status", deal.status)
        array.put(item)
    }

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
        OutlinedButton(onClick = { expanded = true }) {
            Text(selected)
        }

        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun StatusPicker(selected: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text(selected)
        }

        DropdownMenu(expanded, { expanded = false }) {
            inventoryStatuses.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun MoneyInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
}

private fun money(value: Double): String =
    "$" + "%.2f".format(Locale.US, value)

@Composable
fun ScannerResultCard(
    result: ScannerDeal,
    expanded: Boolean,
    onExpand: () -> Unit,
    onUse: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (result.amazon.imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = result.amazon.imageUrl,
                        contentDescription = result.amazon.title,
                        modifier = Modifier.size(76.dp)
                    )
                }

                Column(Modifier.weight(1f)) {
                    Text(
                        result.amazon.title,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "Estimated net profit: ${money(result.profit)}",
                        color = if (result.profit >= 0)
                            Color(0xFF16833B) else MaterialTheme.colorScheme.error
                    )
                    Text(
                        if (result.amazon.rank != null) {
                            "Amazon rank: ${result.amazon.rank}" +
                                if (result.amazon.rankCategory.isNotBlank())
                                    " (${result.amazon.rankCategory})" else ""
                        } else {
                            "Rank unavailable"
                        }
                    )
                }

                TextButton(onClick = onExpand) {
                    Text(if (expanded) "▲" else "▼")
                }
            }

            if (expanded) {
                HorizontalDivider()

                Text("EBAY LISTING", style = MaterialTheme.typography.titleSmall)
                Text(result.ebay.title)
                Text("Condition: ${result.ebay.condition}")
                Text("eBay item price: ${money(result.ebay.price)}")
                Text("eBay shipping: ${result.ebay.shippingText}")
                Text("Total buying cost: ${money(result.buyingTotal)}")
                if (result.ebay.url.isNotBlank()) Text("eBay URL: ${result.ebay.url}")

                HorizontalDivider()
                Text("MATCHED AMAZON PRODUCT", style = MaterialTheme.typography.titleSmall)
                Text(result.amazon.title)
                Text("ASIN: ${result.amazon.asin}")
                if (result.amazon.brand.isNotBlank()) {
                    Text("Brand: ${result.amazon.brand}")
                }
                Text("Amazon URL: ${result.amazon.url}")
                Text("Amazon selling offer: ${money(result.sellingPrice)}")

                val lowest = result.pricing.lowestOffer
                if (lowest != null) {
                    Text("Lowest New offer: ${lowest.fulfillment}")
                    Text("Offer item price: ${money(lowest.listingPrice)}")
                    Text("Offer shipping: ${money(lowest.shipping)}")
                }

                val fba = result.pricing.nextLowestFba
                if (fba != null) {
                    Text("Next Lowest FBA Offer: ${money(fba.totalPrice)}")
                }

                HorizontalDivider()
                Text("ESTIMATED PROFIT BREAKDOWN", style = MaterialTheme.typography.titleSmall)
                Text("Amazon selling price: ${money(result.sellingPrice)}")
                Text("eBay item and shipping: ${money(result.buyingTotal)}")
                Text("Estimated Amazon fee (15%): ${money(result.estimatedFee)}")
                Text("Estimated net profit: ${money(result.profit)}")
                Text("Estimated profit margin: ${"%.1f".format(Locale.US, result.margin)}%")
                Text("Offers returned: ${result.pricing.offerCount}")
                Text(
                    "Fee estimate uses a flat 15% assumption. Actual Amazon fees " +
                        "depend on product category and other factors. Prices and " +
                        "offers can change."
                )

                Button(
                    onClick = onUse,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Use This Deal in Calculator")
                }
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val context = this

        setContent {
            MaterialTheme {
                val scope = rememberCoroutineScope()

                var savedDeals by remember {
                    mutableStateOf(loadDeals(context).toList())
                }

                // Scanner controls
                var automaticMode by remember { mutableStateOf(true) }
                var productSearch by remember { mutableStateOf("") }
                var selectedCategories by remember {
                    mutableStateOf(productCategories.toSet())
                }
                var scanning by remember { mutableStateOf(false) }
                var searchMessage by remember { mutableStateOf("") }
                var scannerResults by remember {
                    mutableStateOf(listOf<ScannerDeal>())
                }
                val expandedResults = remember {
                    mutableStateMapOf<String, Boolean>()
                }

                var ebayPriceRange by remember {
                    mutableStateOf(0f..500f)
                }
                var useMinimumProfit by remember { mutableStateOf(false) }
                var minimumScannerProfit by remember { mutableStateOf("10") }
                var useMinimumMargin by remember { mutableStateOf(false) }
                var minimumScannerMargin by remember { mutableStateOf("20") }
                var requireBothFilters by remember { mutableStateOf(true) }

                var scannerSort by remember {
                    mutableStateOf(ScannerSort.PROFIT)
                }
                var scannerSortDescending by remember { mutableStateOf(true) }
                var sortMenuExpanded by remember { mutableStateOf(false) }

                // Amazon manual catalog search
                var amazonSearchQuery by remember { mutableStateOf("") }
                var amazonProducts by remember {
                    mutableStateOf(listOf<AmazonProduct>())
                }
                var amazonSearching by remember { mutableStateOf(false) }
                var amazonSearchMessage by remember { mutableStateOf("") }

                // Calculator Amazon pricing
                var selectedAmazonAsin by remember { mutableStateOf("") }
                var amazonPriceLoading by remember { mutableStateOf(false) }
                var amazonPriceMessage by remember { mutableStateOf("") }
                var amazonPriceResult by remember {
                    mutableStateOf<AmazonPriceResult?>(null)
                }

                // Calculator fields
                var dealName by remember { mutableStateOf("") }
                var dealCategory by remember { mutableStateOf("Other") }
                var ebayPrice by remember { mutableStateOf("") }
                var amazonPrice by remember { mutableStateOf("") }
                var shipping by remember { mutableStateOf("0") }
                var feePercent by remember { mutableStateOf("15") }
                var otherCosts by remember { mutableStateOf("0") }
                var ebayUrl by remember { mutableStateOf("") }
                var amazonUrl by remember { mutableStateOf("") }
                var notes by remember { mutableStateOf("") }
                var dealStatus by remember { mutableStateOf("Watching") }
                var saveMessage by remember { mutableStateOf("") }

                // Saved-deal filters
                var filterMinimumProfit by remember { mutableStateOf("0") }
                var filterMinimumROI by remember { mutableStateOf("0") }
                var filterCategory by remember { mutableStateOf("All Categories") }
                var sortDescending by remember { mutableStateOf(true) }
                var targetProfit by remember { mutableStateOf("10") }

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
                var deleteDeal by remember { mutableStateOf<Deal?>(null) }

                // CSV export
                var csvContent by remember { mutableStateOf("") }
                var exportMessage by remember { mutableStateOf("") }

                val csvLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("text/csv")
                ) { uri ->
                    if (uri != null) {
                        try {
                            context.contentResolver.openOutputStream(uri)
                                ?.bufferedWriter()?.use { it.write(csvContent) }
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

                fun isDuplicate(candidate: Deal): Boolean =
                    savedDeals.any {
                        it.name.trim().equals(candidate.name.trim(), true) &&
                            it.ebayPrice == candidate.ebayPrice &&
                            it.amazonPrice == candidate.amazonPrice
                    }

                val currentEbay = ebayPrice.toDoubleOrNull() ?: 0.0
                val currentAmazon = amazonPrice.toDoubleOrNull() ?: 0.0
                val currentShipping = shipping.toDoubleOrNull() ?: 0.0
                val currentFee = feePercent.toDoubleOrNull() ?: 15.0
                val currentOther = otherCosts.toDoubleOrNull() ?: 0.0
                val currentTarget = targetProfit.toDoubleOrNull() ?: 10.0

                val calculatorDeal = Deal(
                    dealName, currentEbay, currentAmazon, currentShipping,
                    currentFee, currentOther, dealCategory, ebayUrl,
                    amazonUrl, notes, dealStatus
                )

                val filteredDeals = savedDeals.filter { deal ->
                    deal.profit >= (filterMinimumProfit.toDoubleOrNull() ?: 0.0) &&
                        deal.roi >= (filterMinimumROI.toDoubleOrNull() ?: 0.0) &&
                        (filterCategory == "All Categories" ||
                            deal.category == filterCategory)
                }.let {
                    if (sortDescending) it.sortedByDescending { d -> d.profit }
                    else it.sortedBy { d -> d.profit }
                }

                val visibleScannerResults = scannerResults.filter { result ->
                    val pricePass = result.ebay.price >= ebayPriceRange.start &&
                        result.ebay.price <= ebayPriceRange.endInclusive

                    val profitPass = result.profit >=
                        (minimumScannerProfit.toDoubleOrNull() ?: 0.0)

                    val marginPass = result.margin >=
                        (minimumScannerMargin.toDoubleOrNull() ?: 0.0)

                    val filterPass = when {
                        useMinimumProfit && useMinimumMargin ->
                            if (requireBothFilters) profitPass && marginPass
                            else profitPass || marginPass

                        useMinimumProfit -> profitPass
                        useMinimumMargin -> marginPass
                        else -> true
                    }

                    pricePass && filterPass
                }.let { results ->
                    when (scannerSort) {
                        ScannerSort.PROFIT ->
                            if (scannerSortDescending)
                                results.sortedByDescending { it.profit }
                            else results.sortedBy { it.profit }

                        ScannerSort.RANK ->
                            if (scannerSortDescending)
                                results.sortedWith(
                                    compareBy<ScannerDeal> {
                                        it.amazon.rank ?: Int.MAX_VALUE
                                    }
                                )
                            else results.sortedByDescending {
                                it.amazon.rank ?: -1
                            }

                        ScannerSort.NAME ->
                            if (scannerSortDescending)
                                results.sortedByDescending {
                                    it.amazon.title.lowercase(Locale.US)
                                }
                            else results.sortedBy {
                                it.amazon.title.lowercase(Locale.US)
                            }

                        ScannerSort.BUYING_PRICE ->
                            if (scannerSortDescending)
                                results.sortedByDescending { it.buyingTotal }
                            else results.sortedBy { it.buyingTotal }

                        ScannerSort.MARGIN ->
                            if (scannerSortDescending)
                                results.sortedByDescending { it.margin }
                            else results.sortedBy { it.margin }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("FlipFinder", style = MaterialTheme.typography.headlineLarge)
                    Text("eBay to Amazon resale research")
                    HorizontalDivider()

                    // -----------------------------------------------------
                    // DEAL SCANNER
                    // -----------------------------------------------------

                    Text("DEAL SCANNER", style = MaterialTheme.typography.titleLarge)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(automaticMode, { automaticMode = true })
                        Text("Automatic category")
                        Spacer(Modifier.width(8.dp))
                        RadioButton(!automaticMode, { automaticMode = false })
                        Text("Keyword")
                    }

                    if (!automaticMode) {
                        OutlinedTextField(
                            productSearch,
                            { productSearch = it },
                            label = { Text("Product name or keyword") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Text("Choose categories")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            selectedCategories.size == productCategories.size,
                            {
                                selectedCategories =
                                    if (it) productCategories.toSet() else emptySet()
                            }
                        )
                        Text("Select all categories")
                    }

                    productCategories.forEach { category ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(category in selectedCategories, { checked ->
                                selectedCategories =
                                    if (checked) selectedCategories + category
                                    else selectedCategories - category
                            })
                            Text(category)
                        }
                    }

                    HorizontalDivider()
                    Text("eBay buying price range", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${money(ebayPriceRange.start.toDouble())} – " +
                            money(ebayPriceRange.endInclusive.toDouble())
                    )

                    RangeSlider(
                        value = ebayPriceRange,
                        onValueChange = { ebayPriceRange = it },
                        valueRange = 0f..500f,
                        steps = 99
                    )
                    Text("Price range applies to the eBay item price, before shipping.")

                    HorizontalDivider()
                    Text("Profit filters", style = MaterialTheme.typography.titleMedium)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(useMinimumProfit, { useMinimumProfit = it })
                        Text("Require minimum net profit")
                    }

                    if (useMinimumProfit) {
                        MoneyInput(
                            "Minimum net profit ($)",
                            minimumScannerProfit
                        ) { minimumScannerProfit = it }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(useMinimumMargin, { useMinimumMargin = it })
                        Text("Require minimum profit margin")
                    }

                    if (useMinimumMargin) {
                        MoneyInput(
                            "Minimum profit margin (%)",
                            minimumScannerMargin
                        ) { minimumScannerMargin = it }
                    }

                    if (useMinimumProfit && useMinimumMargin) {
                        Text("When both filters are enabled:")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(requireBothFilters, {
                                requireBothFilters = true
                            })
                            Text("Require both")
                            Spacer(Modifier.width(12.dp))
                            RadioButton(!requireBothFilters, {
                                requireBothFilters = false
                            })
                            Text("Require either")
                        }
                    }

                    Text(
                        "If neither filter is enabled, no minimum profit or margin " +
                            "threshold is applied."
                    )

                    Button(
                        onClick = {
                            if (scanning) {
                                scanning = false
                                searchMessage = "Stopping after the current request..."
                            } else {
                                val queries = if (automaticMode) {
                                    selectedCategories.toList()
                                } else {
                                    listOf(productSearch.trim())
                                }

                                if (queries.isEmpty() || queries.any { it.isBlank() }) {
                                    searchMessage =
                                        "Select at least one category or enter a keyword."
                                } else {
                                    scanning = true
                                    scannerResults = emptyList()
                                    expandedResults.clear()
                                    searchMessage = "Searching eBay..."

                                    scope.launch {
                                        try {
                                            val listings = mutableListOf<EbayListing>()

                                            for (query in queries) {
                                                if (!scanning) break
                                                val found = searchEbay(query)
                                                listings.addAll(found)

                                                if (listings.size >= SCAN_LIMIT) break
                                            }

                                            val uniqueListings =
                                                listings.distinctBy { it.url }
                                                    .take(SCAN_LIMIT)

                                            if (uniqueListings.isEmpty()) {
                                                searchMessage = "No eBay listings found."
                                            } else {
                                                val matched = mutableListOf<ScannerDeal>()
                                                var checked = 0
                                                var noShipping = 0
                                                var noMatch = 0
                                                var pricingErrors = 0

                                                for (listing in uniqueListings) {
                                                    if (!scanning) break
                                                    checked++

                                                    searchMessage =
                                                        "Checking product $checked of " +
                                                            "${uniqueListings.size}: " +
                                                            "searching Amazon..."

                                                    // Unknown shipping is not assumed to be free.
                                                    if (listing.shipping == null) {
                                                        noShipping++
                                                        continue
                                                    }

                                                    try {
                                                        val candidates =
                                                            searchAmazon(listing.title)

                                                        val product =
                                                            findConfidentMatch(
                                                                listing,
                                                                candidates
                                                            )

                                                        if (product == null) {
                                                            noMatch++
                                                            continue
                                                        }

                                                        searchMessage =
                                                            "Checking Amazon offers for " +
                                                                product.title

                                                        val pricing =
                                                            fetchAmazonPrice(product.asin)

                                                        val offer =
                                                            pricing.lowestOffer
                                                                ?: continue

                                                        val buyingTotal =
                                                            listing.price + listing.shipping

                                                        val sellingPrice =
                                                            offer.totalPrice

                                                        val fee =
                                                            sellingPrice *
                                                                AMAZON_FEE_PERCENT / 100.0

                                                        val profit =
                                                            sellingPrice - buyingTotal - fee

                                                        val margin =
                                                            if (sellingPrice > 0)
                                                                profit / sellingPrice * 100.0
                                                            else 0.0

                                                        matched.add(
                                                            ScannerDeal(
                                                                listing,
                                                                product,
                                                                pricing,
                                                                buyingTotal,
                                                                sellingPrice,
                                                                fee,
                                                                profit,
                                                                margin
                                                            )
                                                        )
                                                    } catch (e: Exception) {
                                                        pricingErrors++
                                                    }
                                                }

                                                scannerResults = matched

                                                searchMessage =
                                                    "Scan finished. Checked $checked eBay " +
                                                        "listings. ${matched.size} confident " +
                                                        "Amazon matches found. " +
                                                        "$noMatch unmatched, $noShipping " +
                                                        "with unknown shipping, " +
                                                        "$pricingErrors pricing/search errors."
                                            }
                                        } catch (e: Exception) {
                                            searchMessage =
                                                "Scan failed: ${e.message ?: "Unknown error"}"
                                        } finally {
                                            scanning = false
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (scanning) "Stop Scanning" else "Start Scanning")
                    }

                    if (searchMessage.isNotBlank()) Text(searchMessage)

                    if (scannerResults.isNotEmpty()) {
                        HorizontalDivider()

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "SEARCH RESULTS (${visibleScannerResults.size})",
                                style = MaterialTheme.typography.titleLarge
                            )

                            Box {
                                TextButton(onClick = {
                                    sortMenuExpanded = true
                                }) {
                                    Text("Sort ▼")
                                }

                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = {
                                        sortMenuExpanded = false
                                    }
                                ) {
                                    ScannerSort.values().forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    when (option) {
                                                        ScannerSort.PROFIT -> "Profit"
                                                        ScannerSort.RANK -> "Amazon Rank"
                                                        ScannerSort.NAME -> "Name"
                                                        ScannerSort.BUYING_PRICE -> "Buying Price"
                                                        ScannerSort.MARGIN -> "Profit Margin"
                                                    }
                                                )
                                            },
                                            onClick = {
                                                if (scannerSort == option) {
                                                    scannerSortDescending =
                                                        !scannerSortDescending
                                                } else {
                                                    scannerSort = option
                                                    scannerSortDescending =
                                                        option != ScannerSort.NAME
                                                }
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }

                                    HorizontalDivider()

                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (scannerSortDescending)
                                                    "Current direction: High to low"
                                                else "Current direction: Low to high"
                                            )
                                        },
                                        onClick = {
                                            scannerSortDescending =
                                                !scannerSortDescending
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text(
                            "Sorted by ${scannerSort.name.lowercase(Locale.US)}. " +
                                "Sorting does not rerun the scan."
                        )

                        visibleScannerResults.forEach { result ->
                            val key = result.ebay.url.ifBlank {
                                result.amazon.asin
                            }

                            ScannerResultCard(
                                result = result,
                                expanded = expandedResults[key] == true,
                                onExpand = {
                                    expandedResults[key] =
                                        expandedResults[key] != true
                                },
                                onUse = {
                                    dealName = result.amazon.title
                                    ebayPrice =
                                        result.ebay.price.toString()
                                    amazonPrice =
                                        result.sellingPrice.toString()
                                    shipping =
                                        result.ebay.shipping?.toString() ?: "0"
                                    feePercent = AMAZON_FEE_PERCENT.toString()
                                    otherCosts = "0"
                                    ebayUrl = result.ebay.url
                                    amazonUrl = result.amazon.url
                                    selectedAmazonAsin = result.amazon.asin
                                    amazonPriceResult = result.pricing
                                    dealCategory =
                                        selectedCategories.firstOrNull() ?: "Other"
                                    amazonPriceMessage =
                                        "Scanner offer price copied to calculator."
                                    searchMessage =
                                        "Selected scanner result. Review the calculator."
                                }
                            )
                        }

                        if (visibleScannerResults.isEmpty()) {
                            Text(
                                "No results meet the current price and profitability " +
                                    "filters. Try adjusting the filters."
                            )
                        }
                    }

                    // -----------------------------------------------------
                    // AMAZON CATALOG SEARCH
                    // -----------------------------------------------------

                    HorizontalDivider()
                    Text("AMAZON PRODUCT SEARCH", style = MaterialTheme.typography.titleLarge)
                    Text("Search Amazon's catalog manually.")

                    OutlinedTextField(
                        amazonSearchQuery,
                        { amazonSearchQuery = it },
                        label = { Text("Amazon product name or keyword") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Button(
                        onClick = {
                            if (amazonSearchQuery.isBlank()) {
                                amazonSearchMessage = "Enter a product name or keyword."
                            } else {
                                amazonSearching = true
                                amazonProducts = emptyList()
                                amazonSearchMessage = "Searching Amazon catalog..."

                                scope.launch {
                                    try {
                                        amazonProducts =
                                            searchAmazon(amazonSearchQuery.trim())

                                        amazonSearchMessage =
                                            if (amazonProducts.isEmpty())
                                                "No Amazon products found."
                                            else "${amazonProducts.size} Amazon products found."
                                    } catch (e: Exception) {
                                        amazonSearchMessage =
                                            "Amazon search failed: ${e.message}"
                                    } finally {
                                        amazonSearching = false
                                    }
                                }
                            }
                        },
                        enabled = !amazonSearching,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (amazonSearching) "Searching..." else "Search Amazon")
                    }

                    if (amazonSearchMessage.isNotBlank()) {
                        Text(amazonSearchMessage)
                    }

                    amazonProducts.forEach { product ->
                        Card {
                            Row(
                                Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (product.imageUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = product.imageUrl,
                                        contentDescription = product.title,
                                        modifier = Modifier.size(75.dp)
                                    )
                                }

                                Column(
                                    Modifier.weight(1f).padding(start = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        product.title,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text("ASIN: ${product.asin}")
                                    if (product.rank != null) {
                                        Text("Rank: ${product.rank}")
                                    } else {
                                        Text("Rank unavailable")
                                    }

                                    OutlinedButton(onClick = {
                                        dealName = product.title
                                        amazonUrl = product.url
                                        selectedAmazonAsin = product.asin
                                        amazonPrice = ""
                                        amazonPriceResult = null
                                        amazonPriceMessage =
                                            "Product selected. Tap Get Amazon Prices."
                                        amazonSearchMessage = "Amazon product selected."
                                    }) {
                                        Text("Use This Amazon Product")
                                    }
                                }
                            }
                        }
                    }

                    // -----------------------------------------------------
                    // PROFIT CALCULATOR
                    // -----------------------------------------------------

                    HorizontalDivider()
                    Text("PROFIT CALCULATOR", style = MaterialTheme.typography.titleLarge)

                    OutlinedTextField(
                        dealName,
                        { dealName = it },
                        label = { Text("Product name") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Product category")
                    CategoryPicker(dealCategory, { dealCategory = it })

                    MoneyInput("eBay buying price ($)", ebayPrice) {
                        ebayPrice = it
                    }
                    MoneyInput("Amazon selling price ($)", amazonPrice) {
                        amazonPrice = it
                    }

                    if (selectedAmazonAsin.isNotBlank()) {
                        Text("Selected Amazon ASIN: $selectedAmazonAsin")

                        Button(
                            onClick = {
                                amazonPriceLoading = true
                                amazonPriceMessage = "Checking Amazon New offers..."

                                scope.launch {
                                    try {
                                        val result =
                                            fetchAmazonPrice(selectedAmazonAsin)

                                        amazonPriceResult = result
                                        val lowest = result.lowestOffer
                                            ?: throw Exception("No lowest offer returned.")

                                        amazonPrice = "%.2f".format(
                                            Locale.US, lowest.totalPrice
                                        )

                                        amazonPriceMessage =
                                            "Amazon pricing loaded. Select an offer below."
                                    } catch (e: Exception) {
                                        amazonPriceMessage =
                                            "Amazon price lookup failed: ${e.message}"
                                    } finally {
                                        amazonPriceLoading = false
                                    }
                                }
                            },
                            enabled = !amazonPriceLoading,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (amazonPriceLoading)
                                    "Getting Amazon Prices..."
                                else "Get Amazon Prices"
                            )
                        }

                        if (amazonPriceMessage.isNotBlank()) {
                            Text(amazonPriceMessage)
                        }

                        amazonPriceResult?.let { result ->
                            Card {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "AMAZON OFFER OPTIONS",
                                        style = MaterialTheme.typography.titleMedium
                                    )

                                    val lowest = result.lowestOffer

                                    if (lowest != null) {
                                        Text(
                                            "Lowest New Offer — ${lowest.fulfillment}",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text("Item: ${money(lowest.listingPrice)}")
                                        Text("Shipping: ${money(lowest.shipping)}")
                                        Text("Total: ${money(lowest.totalPrice)}")

                                        Button(
                                            onClick = {
                                                amazonPrice = "%.2f".format(
                                                    Locale.US, lowest.totalPrice
                                                )
                                                amazonPriceMessage =
                                                    "Calculator set to Lowest New Offer (${lowest.fulfillment})."
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Use Lowest New Offer")
                                        }
                                    }

                                    val fba = result.nextLowestFba

                                    if (fba != null) {
                                        HorizontalDivider()
                                        Text(
                                            "Next Lowest FBA Offer",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text("Item: ${money(fba.listingPrice)}")
                                        Text("Shipping: ${money(fba.shipping)}")
                                        Text("Total: ${money(fba.totalPrice)}")

                                        Button(
                                            onClick = {
                                                amazonPrice = "%.2f".format(
                                                    Locale.US, fba.totalPrice
                                                )
                                                amazonPriceMessage =
                                                    "Calculator set to Next Lowest FBA Offer."
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Use Next Lowest FBA Offer")
                                        }
                                    } else if (lowest?.fulfillment == "FBA") {
                                        Text(
                                            "The lowest New offer is already FBA. " +
                                                "No additional FBA offer is needed."
                                        )
                                    }

                                    result.featuredPrice?.let {
                                        Text("Featured offer reference: ${money(it)}")
                                    }

                                    Text("Offers returned: ${result.offerCount}")
                                    Text(
                                        "Amazon offer prices can change and may vary by " +
                                            "customer, location, and availability."
                                    )
                                }
                            }
                        }
                    } else {
                        Text("Select an Amazon catalog product to enable live pricing.")
                    }

                    MoneyInput("Shipping cost ($)", shipping) { shipping = it }
                    MoneyInput("Amazon fee (%)", feePercent) { feePercent = it }
                    MoneyInput("Other costs ($)", otherCosts) { otherCosts = it }

                    OutlinedTextField(
                        ebayUrl,
                        { ebayUrl = it },
                        label = { Text("eBay listing URL (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        amazonUrl,
                        { amazonUrl = it },
                        label = { Text("Amazon product URL (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        notes,
                        { notes = it },
                        label = { Text("Deal notes (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Inventory status")
                    StatusPicker(dealStatus, { dealStatus = it })

                    if (amazonPrice.toDoubleOrNull() != null) {
                        Card {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text("Estimated profit: ${money(calculatorDeal.profit)}")
                                Text("Profit margin: ${"%.1f".format(calculatorDeal.margin)}%")
                                Text("ROI: ${"%.1f".format(calculatorDeal.roi)}%")
                                Text("Opportunity score: ${calculatorDeal.score}/100")

                                MoneyInput(
                                    "Desired profit target ($)",
                                    targetProfit
                                ) { targetProfit = it }

                                Text(
                                    "Maximum eBay buying price: " +
                                        money(calculatorDeal.maximumBuyingPrice(currentTarget))
                                )
                                Text("Scores are estimates and do not guarantee a sale or profit.")
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (dealName.isBlank() ||
                                ebayPrice.toDoubleOrNull() == null ||
                                amazonPrice.toDoubleOrNull() == null
                            ) {
                                saveMessage =
                                    "Enter a product name and valid buying and selling prices."
                            } else {
                                val candidate = calculatorDeal

                                if (isDuplicate(candidate)) {
                                    saveMessage =
                                        "This deal already exists. Duplicate not added."
                                } else {
                                    persist(savedDeals + candidate)
                                    saveMessage = "Deal saved."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Deal")
                    }

                    if (saveMessage.isNotBlank()) Text(saveMessage)

                    // -----------------------------------------------------
                    // BULK DEAL ENTRY
                    // -----------------------------------------------------

                    HorizontalDivider()
                    Text("BULK DEAL ENTRY", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "One deal per line:\n" +
                            "Name | Category | eBay price | Amazon price | Shipping | Fee % | Other costs"
                    )

                    OutlinedTextField(
                        bulkText,
                        { bulkText = it },
                        label = { Text("Paste multiple deals here") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4
                    )

                    Button(
                        onClick = {
                            var added = 0
                            var skipped = 0
                            val newDeals = savedDeals.toMutableList()

                            bulkText.lines().filter { it.isNotBlank() }.forEach { line ->
                                val parts = line.split("|").map { it.trim() }

                                if (parts.size >= 7) {
                                    val category = productCategories.firstOrNull {
                                        it.equals(parts[1], true)
                                    } ?: "Other"

                                    val candidate = Deal(
                                        parts[0],
                                        parts[2].toDoubleOrNull() ?: -1.0,
                                        parts[3].toDoubleOrNull() ?: -1.0,
                                        parts[4].toDoubleOrNull() ?: 0.0,
                                        parts[5].toDoubleOrNull() ?: 15.0,
                                        parts[6].toDoubleOrNull() ?: 0.0,
                                        category
                                    )

                                    val duplicate = newDeals.any {
                                        it.name.trim().equals(candidate.name.trim(), true) &&
                                            it.ebayPrice == candidate.ebayPrice &&
                                            it.amazonPrice == candidate.amazonPrice
                                    }

                                    if (candidate.name.isNotBlank() &&
                                        candidate.ebayPrice >= 0 &&
                                        candidate.amazonPrice >= 0 &&
                                        !duplicate
                                    ) {
                                        newDeals.add(candidate)
                                        added++
                                    } else skipped++
                                } else skipped++
                            }

                            persist(newDeals)
                            bulkMessage = "$added deals added. $skipped lines skipped."
                            bulkText = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Add Bulk Deals")
                    }

                    if (bulkMessage.isNotBlank()) Text(bulkMessage)

                    // -----------------------------------------------------
                    // DASHBOARD
                    // -----------------------------------------------------

                    HorizontalDivider()
                    Text("DASHBOARD", style = MaterialTheme.typography.titleLarge)

                    val totalProfit = savedDeals.sumOf { it.profit }
                    val averageProfit =
                        if (savedDeals.isNotEmpty())
                            totalProfit / savedDeals.size else 0.0
                    val bestDeal = savedDeals.maxByOrNull { it.profit }

                    Card {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Saved deals: ${savedDeals.size}")
                            Text("Average estimated profit: ${money(averageProfit)}")
                            Text("Potential total profit: ${money(totalProfit)}")
                            Text("Best deal: ${bestDeal?.name ?: "None"}")

                            if (bestDeal != null) {
                                Text("Best deal profit: ${money(bestDeal.profit)}")
                            }

                            Text("Potential profit is an estimate, not money already earned.")
                            HorizontalDivider()
                            Text("Inventory by status", style = MaterialTheme.typography.titleMedium)

                            inventoryStatuses.forEach { status ->
                                Text("$status: ${savedDeals.count { it.status == status }}")
                            }
                        }
                    }

                    // -----------------------------------------------------
                    // CSV EXPORT
                    // -----------------------------------------------------

                    Button(
                        onClick = {
                            val header = listOf(
                                "Name", "Category", "eBay Price", "Amazon Price",
                                "Shipping", "Fee Percent", "Other Costs", "Profit",
                                "Margin", "ROI", "Score", "Status",
                                "eBay URL", "Amazon URL", "Notes"
                            ).joinToString(",") { csvCell(it) }

                            val rows = savedDeals.joinToString("\n") { d ->
                                listOf(
                                    d.name, d.category, d.ebayPrice.toString(),
                                    d.amazonPrice.toString(), d.shipping.toString(),
                                    d.feePercent.toString(), d.otherCosts.toString(),
                                    "%.2f".format(Locale.US, d.profit),
                                    "%.2f".format(Locale.US, d.margin),
                                    "%.2f".format(Locale.US, d.roi),
                                    d.score.toString(), d.status, d.ebayUrl,
                                    d.amazonUrl, d.notes
                                ).joinToString(",") { csvCell(it) }
                            }

                            csvContent = header + "\n" + rows
                            csvLauncher.launch("FlipFinder_Deals.csv")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Export Deals to CSV Spreadsheet")
                    }

                    if (exportMessage.isNotBlank()) Text(exportMessage)

                    // -----------------------------------------------------
                    // SAVED DEALS
                    // -----------------------------------------------------

                    HorizontalDivider()
                    Text("SAVED DEALS", style = MaterialTheme.typography.titleLarge)

                    MoneyInput("Minimum profit filter ($)", filterMinimumProfit) {
                        filterMinimumProfit = it
                    }
                    MoneyInput("Minimum ROI filter (%)", filterMinimumROI) {
                        filterMinimumROI = it
                    }

                    Text("Category filter")
                    CategoryPicker(
                        filterCategory,
                        { filterCategory = it },
                        listOf("All Categories") + productCategories
                    )

                    Button(
                        onClick = { sortDescending = !sortDescending },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (sortDescending) "Sort: Highest Profit First"
                            else "Sort: Lowest Profit First"
                        )
                    }

                    Text("Showing ${filteredDeals.size} of ${savedDeals.size} deals")

                    filteredDeals.forEach { deal ->
                        Card {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(deal.name, style = MaterialTheme.typography.titleMedium)
                                Text("Category: ${deal.category}")
                                Text("Status: ${deal.status}")
                                Text("Estimated profit: ${money(deal.profit)}")
                                Text("Margin: ${"%.1f".format(deal.margin)}%")
                                Text("ROI: ${"%.1f".format(deal.roi)}%")
                                Text("Opportunity score: ${deal.score}/100")

                                val meetsTargets =
                                    deal.profit >=
                                        (minimumScannerProfit.toDoubleOrNull() ?: 10.0) &&
                                        deal.roi >=
                                        (filterMinimumROI.toDoubleOrNull() ?: 0.0)

                                Text(
                                    if (meetsTargets)
                                        "Meets your scanner profit and ROI targets"
                                    else "Below your scanner profit or ROI target"
                                )

                                if (deal.ebayUrl.isNotBlank()) Text("eBay: ${deal.ebayUrl}")
                                if (deal.amazonUrl.isNotBlank()) Text("Amazon: ${deal.amazonUrl}")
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
                                        editAmazon = deal.amazonPrice.toString()
                                        editShipping = deal.shipping.toString()
                                        editFee = deal.feePercent.toString()
                                        editOther = deal.otherCosts.toString()
                                        editEbayUrl = deal.ebayUrl
                                        editAmazonUrl = deal.amazonUrl
                                        editNotes = deal.notes
                                        editStatus = deal.status
                                    }) {
                                        Text("Edit")
                                    }

                                    OutlinedButton(onClick = {
                                        deleteDeal = deal
                                    }) {
                                        Text("Delete")
                                    }
                                }
                            }
                        }
                    }

                    if (savedDeals.isEmpty()) {
                        Text("No saved deals yet. Use the calculator to add your first deal.")
                    }
                }

                // ---------------------------------------------------------
                // EDIT DEAL DIALOG
                // ---------------------------------------------------------

                if (editingDeal != null) {
                    AlertDialog(
                        onDismissRequest = { editingDeal = null },
                        title = { Text("Edit Deal") },
                        text = {
                            Column(
                                Modifier.heightIn(max = 500.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    editName, { editName = it },
                                    label = { Text("Product name") }
                                )
                                CategoryPicker(editCategory, { editCategory = it })
                                MoneyInput("eBay price", editEbay) { editEbay = it }
                                MoneyInput("Amazon price", editAmazon) { editAmazon = it }
                                MoneyInput("Shipping", editShipping) { editShipping = it }
                                MoneyInput("Fee percent", editFee) { editFee = it }
                                MoneyInput("Other costs", editOther) { editOther = it }

                                OutlinedTextField(
                                    editEbayUrl, { editEbayUrl = it },
                                    label = { Text("eBay URL") }
                                )
                                OutlinedTextField(
                                    editAmazonUrl, { editAmazonUrl = it },
                                    label = { Text("Amazon URL") }
                                )
                                OutlinedTextField(
                                    editNotes, { editNotes = it },
                                    label = { Text("Notes") }
                                )
                                StatusPicker(editStatus, { editStatus = it })
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val old = editingDeal
                                val index = savedDeals.indexOf(old)
                                val buy = editEbay.toDoubleOrNull()
                                val sale = editAmazon.toDoubleOrNull()

                                if (old != null && index >= 0 &&
                                    editName.isNotBlank() && buy != null && sale != null
                                ) {
                                    val updated = savedDeals.toMutableList()
                                    updated[index] = Deal(
                                        editName, buy, sale,
                                        editShipping.toDoubleOrNull() ?: 0.0,
                                        editFee.toDoubleOrNull() ?: 15.0,
                                        editOther.toDoubleOrNull() ?: 0.0,
                                        editCategory, editEbayUrl, editAmazonUrl,
                                        editNotes, editStatus
                                    )

                                    persist(updated)
                                    editingDeal = null
                                }
                            }) {
                                Text("Save Changes")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { editingDeal = null }) {
                                Text("Cancel")
                            }
                        }
                    )
                }

                // ---------------------------------------------------------
                // DELETE DEAL DIALOG
                // ---------------------------------------------------------

                if (deleteDeal != null) {
                    AlertDialog(
                        onDismissRequest = { deleteDeal = null },
                        title = { Text("Delete Deal?") },
                        text = {
                            Text("Are you sure you want to delete ${deleteDeal?.name}?")
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val updated = savedDeals.toMutableList()
                                updated.remove(deleteDeal)
                                persist(updated)
                                deleteDeal = null
                            }) {
                                Text("Confirm Delete")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { deleteDeal = null }) {
                                Text("Cancel")
                            }
                        }
                    )
                }
            }
        }
    }
}
