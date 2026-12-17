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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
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
private val scanSizes = listOf(10, 20, 30, 50)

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
    val model: String,
    val listingId: String = ""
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
    val margin: Double,
    val feePercent: Double,
    val otherCosts: Double,
    val roi: Double,
    val category: String,
    val matchReason: String,
    val matchConfidence: MatchConfidence
)

enum class MatchConfidence(val label: String, val priority: Int) {
    HIGH("High", 3), MEDIUM("Medium", 2), LOW("Low", 1)
}

private data class Match(
    val product: AmazonProduct,
    val reason: String,
    val confidence: MatchConfidence,
    val score: Double
)
private data class ScanCandidate(val listing: EbayListing, val category: String)

enum class ScannerSort {
    PROFIT, RANK, NAME, BUYING_PRICE, MARGIN, ROI, MATCH_PRIORITY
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

private fun normalized(value: String): String =
    value.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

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

private fun isFactoryNew(listing: EbayListing): Boolean =
    listing.condition.trim().lowercase(Locale.US) in setOf(
        "new", "brand new", "new with tags", "new with box", "brand new with tags"
    )

private fun listingKey(listing: EbayListing): String =
    listing.listingId.ifBlank {
        listing.url.substringBefore('?').ifBlank {
            normalized(listing.title) + "|" + listing.price + "|" + listing.shipping
        }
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
                throw IllegalStateException("Server returned HTTP $code")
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

suspend fun searchEbay(query: String, limit: Int = 10): List<EbayListing> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val json = workerGet("search?q=$encoded&limit=${limit.coerceIn(1, 50)}", 20000)
    val items = json.optJSONArray("itemSummaries") ?: JSONArray()
    val results = mutableListOf<EbayListing>()
    for (i in 0 until items.length()) {
        val item = items.optJSONObject(i) ?: continue
        val priceObject = item.optJSONObject("price") ?: continue
        val price = nonnegative(priceObject.optString("value")) ?: continue
        val currency = priceObject.optString("currency", "")
        val shippingOptions = item.optJSONArray("shippingOptions")
        var shipping: Double? = null
        var shippingText = "Shipping unknown"
        if (shippingOptions != null && shippingOptions.length() > 0) {
            val cost = shippingOptions.optJSONObject(0)?.optJSONObject("shippingCost")
            if (cost != null && cost.optString("currency", currency) == currency) {
                shipping = nonnegative(cost.optString("value"))
                if (shipping != null) {
                    shippingText = "$currency " + "%.2f".format(Locale.US, shipping)
                }
            }
        }
        val identifiers = mutableListOf<String>()
        canonicalGtin(item.optString("gtin", ""))?.let { identifiers.add(it) }
        val gtins = item.optJSONArray("gtins") ?: JSONArray()
        for (j in 0 until gtins.length()) {
            canonicalGtin(gtins.optString(j))?.let { identifiers.add(it) }
        }
        for (aspect in listOf("UPC", "EAN", "GTIN")) {
            canonicalGtin(ebayAspect(item, aspect))?.let { identifiers.add(it) }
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
                model = ebayAspect(item, "Model").ifBlank { ebayAspect(item, "MPN") },
                listingId = item.optString("itemId", "")
            )
        )
    }
    return results
}

suspend fun searchAmazon(query: String): List<AmazonProduct> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val json = workerGet("amazon-search?q=$encoded")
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
            ?: item.optString("title", "Amazon product")
        val brand = summary?.optString("brand", "")?.takeIf { it.isNotBlank() }
            ?: item.optString("brand", "")
        val model = summary?.optString("modelNumber", "")?.takeIf { it.isNotBlank() }
            ?: summary?.optString("partNumber", "") ?: ""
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
        var rank: Int? = null
        var rankCategory = ""
        val salesRanks = item.optJSONArray("salesRanks") ?: JSONArray()
        for (j in 0 until salesRanks.length()) {
            val group = salesRanks.optJSONObject(j) ?: continue
            val classification = group.optJSONArray("classificationRanks") ?: JSONArray()
            if (classification.length() > 0) {
                val rankItem = classification.optJSONObject(0)
                val value = rankItem?.optInt("rank", -1) ?: -1
                if (value > 0) {
                    rank = value
                    rankCategory = rankItem?.optString("title", "") ?: ""
                    break
                }
            }
            val display = group.optJSONArray("displayGroupRanks") ?: JSONArray()
            if (rank == null && display.length() > 0) {
                val rankItem = display.optJSONObject(0)
                val value = rankItem?.optInt("rank", -1) ?: -1
                if (value > 0) {
                    rank = value
                    rankCategory = rankItem?.optString("title", "") ?: ""
                }
            }
        }
        products.add(
            AmazonProduct(title, asin, brand, "https://www.amazon.com/dp/$asin",
                imageUrl, jsonIdentifiers(item), model, rank, rankCategory)
        )
    }
    return products.distinctBy { it.asin }
}

// Flexible matching: title differences alone do not disqualify candidates.
// Confidence is a heuristic, not a verified product identity.
private val titleNoise = setOf(
    "new", "brand", "sealed", "factory", "authentic", "genuine", "original",
    "retail", "shipping", "free", "sale", "the", "a", "an", "and", "of",
    "for", "with", "in", "on", "by", "from", "to", "item", "product",
    "fast", "nib", "bnib", "unused", "condition"
)

private fun titleWords(value: String): Set<String> =
    value.lowercase(Locale.US).split(Regex("[^a-z0-9]+"))
        .filter { it.isNotBlank() }.toSet()

private fun meaningfulTitle(value: String): Set<String> =
    titleWords(value).filter { it.length >= 2 && it !in titleNoise }.toSet()

private fun knownValue(value: String): String {
    val n = normalized(value)
    return if (n in setOf("", "na", "none", "unknown", "notapplicable",
            "doesnotapply", "notspecified", "unbranded", "generic")) "" else n
}

private fun containsPhrase(title: String, phrase: String): Boolean {
    val words = titleWords(phrase)
    return words.isNotEmpty() && titleWords(title).containsAll(words)
}

private fun modelCodes(title: String): Set<String> =
    titleWords(title).filter { token ->
        token.length >= 4 && token.count { it.isDigit() } >= 2 &&
            !token.matches(Regex("(19|20)[0-9]{2}")) &&
            !token.matches(Regex("[0-9]+(gb|tb|mb|hz|khz|mhz|ghz|mm|cm|ml|oz|w|v|mah|in|p|k)"))
    }.toSet()

private fun packCount(title: String): Int? {
    val lower = title.lowercase(Locale.US)
    val before = Regex("\\b([0-9]{1,3})\\s*[- ]?\\s*(?:pack|count|ct|pcs|pieces|pk)\\b")
    val after = Regex("\\b(?:pack|lot|set)\\s+of\\s+([0-9]{1,3})\\b")
    return (before.find(lower) ?: after.find(lower))
        ?.groupValues?.getOrNull(1)?.toIntOrNull()
}

private fun accessoryOrBundle(title: String): Set<String> {
    val words = titleWords(title)
    return words.intersect(setOf("replacement", "compatible", "accessory", "adapter",
        "cover", "case", "bundle", "lot", "refill", "parts", "shell"))
}

private fun variantConflict(a: String, b: String): Boolean {
    val countA = packCount(a)
    val countB = packCount(b)
    if (countA != null && countB != null && countA != countB) return true
    if ((countA ?: 1) > 1 && countB == null) return true
    if ((countB ?: 1) > 1 && countA == null) return true

    // Prevent common accessory, replacement and bundle mismatches.
    if (accessoryOrBundle(a) != accessoryOrBundle(b)) return true

    val colorWords = setOf("black", "white", "red", "blue", "green", "pink",
        "purple", "yellow", "orange", "gray", "grey", "brown", "silver", "gold")
    val colorsA = titleWords(a).intersect(colorWords)
    val colorsB = titleWords(b).intersect(colorWords)
    if (colorsA.isNotEmpty() && colorsB.isNotEmpty() &&
        colorsA.intersect(colorsB).isEmpty()) return true

    val codesA = modelCodes(a)
    val codesB = modelCodes(b)
    if (codesA.isNotEmpty() && codesB.isNotEmpty() &&
        codesA.intersect(codesB).isEmpty()) return true
    return false
}

private fun findConfidentMatch(ebay: EbayListing, products: List<AmazonProduct>): Match? {
    val ebayIds = ebay.identifiers.toSet()
    val ebayBrand = knownValue(ebay.brand)
    val ebayModel = knownValue(ebay.model)
    val ebayWords = meaningfulTitle(ebay.title)
    if (ebayWords.isEmpty() && ebayIds.isEmpty()) return null

    val scored = products.distinctBy { it.asin }.mapNotNull { product ->
        val brand = knownValue(product.brand)
        val model = knownValue(product.model)
        val productIds = product.identifiers.toSet()
        val sameGtin = ebayIds.intersect(productIds).isNotEmpty()

        // Never override contradictory known product identifiers.
        if (ebayIds.isNotEmpty() && productIds.isNotEmpty() && !sameGtin)
            return@mapNotNull null
        if (ebayBrand.isNotBlank() && brand.isNotBlank() && ebayBrand != brand)
            return@mapNotNull null
        if (ebayModel.isNotBlank() && model.isNotBlank() && ebayModel != model)
            return@mapNotNull null
        if (variantConflict(ebay.title, product.title)) return@mapNotNull null

        val productWords = meaningfulTitle(product.title)
        val shared = ebayWords.intersect(productWords).size
        val totalWords = ebayWords.size + productWords.size
        val similarity = if (totalWords > 0) 2.0 * shared / totalWords else 0.0
        val shorter = minOf(ebayWords.size, productWords.size)
        val coverage = if (shorter > 0) shared.toDouble() / shorter else 0.0

        val brandEvidence = brand.isNotBlank() &&
            (ebayBrand == brand || containsPhrase(ebay.title, product.brand)) ||
            ebayBrand.isNotBlank() && containsPhrase(product.title, ebay.brand)
        val explicitModel = ebayModel.isNotBlank() && model.isNotBlank() &&
            ebayModel == model
        val sharedCodes = modelCodes(ebay.title).intersect(modelCodes(product.title))
        val modelEvidence = explicitModel || sharedCodes.isNotEmpty() ||
            (ebayModel.isNotBlank() && containsPhrase(product.title, ebay.model)) ||
            (model.isNotBlank() && containsPhrase(ebay.title, product.model))
        val exactTitle = normalized(ebay.title) == normalized(product.title)

        val score = (similarity * 0.7 + coverage * 0.3 +
            (if (brandEvidence) 0.20 else 0.0) +
            (if (modelEvidence) 0.35 else 0.0) +
            (if (sameGtin) 2.0 else 0.0))

        when {
            sameGtin -> Match(product, "Matching barcode / GTIN", MatchConfidence.HIGH, score)

            exactTitle && brandEvidence && explicitModel ->
                Match(product, "Exact title, brand and model", MatchConfidence.HIGH, score)

            brandEvidence && modelEvidence && shared >= 2 ->
                Match(product, "Matching brand and model clues", MatchConfidence.MEDIUM, score)

            exactTitle && shared >= 2 ->
                Match(product, "Exact title; identifier not confirmed", MatchConfidence.MEDIUM, score)

            brandEvidence && shared >= 3 && similarity >= 0.52 && coverage >= 0.60 ->
                Match(product, "Brand and strongly similar title", MatchConfidence.MEDIUM, score)

            modelEvidence && shared >= 2 && coverage >= 0.45 ->
                Match(product, "Possible model match; verify exact product", MatchConfidence.LOW, score)

            shared >= 3 && similarity >= 0.38 && coverage >= 0.55 ->
                Match(product, "Similar title only; verify exact product", MatchConfidence.LOW, score)

            else -> null
        }
    }.sortedWith(compareByDescending<Match> { it.confidence.priority }
        .thenByDescending { it.score })

    val best = scored.firstOrNull() ?: return null
    val second = scored.getOrNull(1)

    // Do not label ambiguous candidates as high/medium priority.
    if (second != null && best.confidence == second.confidence &&
        best.score - second.score < 0.10) {
        return best.copy(confidence = MatchConfidence.LOW,
            reason = "Multiple similar Amazon candidates; verify the exact ASIN")
    }
    return best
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

suspend fun fetchAmazonPrice(asin: String): AmazonPriceResult {
    val encodedAsin = URLEncoder.encode(asin, "UTF-8")
    val root = workerGet("amazon-price?asin=$encodedAsin")
    val responses = root.optJSONArray("responses")
        ?: throw IllegalStateException("Amazon returned no pricing response.")
    val first = responses.optJSONObject(0)
        ?: throw IllegalStateException("Amazon returned an empty pricing response.")
    val statusCode = first.optJSONObject("status")?.optInt("statusCode", 0) ?: 0
    if (statusCode !in 200..299) {
        throw IllegalStateException("Amazon pricing request failed. Status: $statusCode")
    }
    val body = first.optJSONObject("body")
        ?: throw IllegalStateException("Amazon pricing response had no body.")
    val offers = mutableListOf<AmazonOffer>()
    val groups = body.optJSONArray("lowestPricedOffers") ?: JSONArray()
    for (i in 0 until groups.length()) {
        val offerList = groups.optJSONObject(i)?.optJSONArray("offers") ?: continue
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
            val listing = nonnegative(listingObject.optString("amount")) ?: continue
            val currency = listingObject.optString("currencyCode", "")
            if (currency != "USD") continue
            val shippingOptions = offer.optJSONArray("shippingOptions")
            var shipping = 0.0
            if (shippingOptions != null && shippingOptions.length() > 0) {
                val shippingPrice = shippingOptions.optJSONObject(0)?.optJSONObject("price")
                if (shippingPrice != null) {
                    if (shippingPrice.optString("currencyCode", currency) != currency) continue
                    shipping = nonnegative(shippingPrice.optString("amount")) ?: continue
                }
            }
            offers.add(AmazonOffer(fulfillment, listing, shipping, listing + shipping, currency))
        }
    }
    val sorted = offers.sortedBy { it.totalPrice }
    val lowest = sorted.firstOrNull()
        ?: throw IllegalStateException("Amazon did not return any valid USD New offers.")
    val nextFba = if (lowest.fulfillment == "FBM")
        sorted.firstOrNull { it.fulfillment == "FBA" } else null
    var featuredPrice: Double? = null
    val featured = body.optJSONArray("featuredBuyingOptions") ?: JSONArray()
    for (i in 0 until featured.length()) {
        val segments = featured.optJSONObject(i)?.optJSONArray("segmentedFeaturedOffers") ?: continue
        for (j in 0 until segments.length()) {
            val priceSegments = segments.optJSONObject(j)?.optJSONArray("featuredOfferSegments") ?: continue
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
    return AmazonPriceResult(lowest, nextFba, featuredPrice, offers.size)
}

fun loadDeals(context: Context): MutableList<Deal> {
    val prefs = context.getSharedPreferences("FlipFinderDeals", Context.MODE_PRIVATE)
    val array = JSONArray(prefs.getString("deals", "[]") ?: "[]")
    val deals = mutableListOf<Deal>()
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        deals.add(Deal(
            item.optString("name", ""), item.optDouble("ebayPrice", 0.0),
            item.optDouble("amazonPrice", 0.0), item.optDouble("shipping", 0.0),
            item.optDouble("feePercent", 15.0), item.optDouble("otherCosts", 0.0),
            item.optString("category", "Other"), item.optString("ebayUrl", ""),
            item.optString("amazonUrl", ""), item.optString("notes", ""),
            item.optString("status", "Watching")
        ))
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

@Composable
fun ScannerResultCard(result: ScannerDeal, expanded: Boolean, onExpand: () -> Unit, onUse: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (result.amazon.imageUrl.isNotBlank()) {
                    AsyncImage(model = result.amazon.imageUrl,
                        contentDescription = result.amazon.title, modifier = Modifier.size(76.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(result.amazon.title, style = MaterialTheme.typography.titleSmall)
                    Text("Estimated net profit: ${money(result.profit)}",
                        color = if (result.profit >= 0) Color(0xFF16833B)
                            else MaterialTheme.colorScheme.error)
                    Text("Margin: ${percent(result.margin)} · ROI: ${percent(result.roi)}")
                    Text(if (result.amazon.rank != null)
                        "Amazon rank: ${result.amazon.rank}" +
                            if (result.amazon.rankCategory.isNotBlank()) " (${result.amazon.rankCategory})" else ""
                        else "Rank unavailable")
                    Text(
                        "${result.matchConfidence.label} match priority",
                        color = when (result.matchConfidence) {
                            MatchConfidence.HIGH -> Color(0xFF16833B)
                            MatchConfidence.MEDIUM -> Color(0xFFB26A00)
                            MatchConfidence.LOW -> MaterialTheme.colorScheme.error
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(result.matchReason, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onExpand) { Text(if (expanded) "▲" else "▼") }
            }
            if (expanded) {
                HorizontalDivider()
                Text("EBAY LISTING", style = MaterialTheme.typography.titleSmall)
                Text(result.ebay.title)
                Text("Condition: ${result.ebay.condition}")
                Text("Search category: ${result.category}")
                Text("eBay item price: ${money(result.ebay.price)}")
                Text("eBay shipping: ${result.ebay.shippingText}")
                Text("Total buying cost: ${money(result.buyingTotal)}")
                ProductLink("Open eBay listing", result.ebay.url)
                HorizontalDivider()
                Text("POTENTIAL AMAZON MATCH", style = MaterialTheme.typography.titleSmall)
                if (result.matchConfidence != MatchConfidence.HIGH) {
                    Text("Review required: profit is only hypothetical until you verify this ASIN.",
                        color = MaterialTheme.colorScheme.error)
                }
                Text(result.amazon.title)
                Text("ASIN: ${result.amazon.asin}")
                if (result.amazon.brand.isNotBlank()) Text("Brand: ${result.amazon.brand}")
                if (result.amazon.model.isNotBlank()) Text("Model: ${result.amazon.model}")
                ProductLink("Open Amazon product", result.amazon.url)
                result.pricing.lowestOffer?.let { lowest ->
                    Text("Lowest New offer — ${lowest.fulfillment}")
                    Text("Offer item price: ${money(lowest.listingPrice)}")
                    Text("Offer shipping: ${money(lowest.shipping)}")
                    Text("Offer total: ${money(lowest.totalPrice)}")
                }
                result.pricing.nextLowestFba?.let { fba ->
                    Text("Next Lowest FBA Offer: ${money(fba.totalPrice)}")
                }
                HorizontalDivider()
                Text("ESTIMATED PROFIT BREAKDOWN", style = MaterialTheme.typography.titleSmall)
                Text("Amazon selling price: ${money(result.sellingPrice)}")
                Text("eBay item and shipping: ${money(result.buyingTotal)}")
                Text("Estimated Amazon fee (${percent(result.feePercent)}): ${money(result.estimatedFee)}")
                Text("Other estimated costs: ${money(result.otherCosts)}")
                Text("Estimated net profit: ${money(result.profit)}")
                Text("Estimated profit margin: ${percent(result.margin)}")
                Text("Estimated ROI: ${percent(result.roi)}")
                Text("Offers returned: ${result.pricing.offerCount}")
                Text("Confirm the exact size, quantity, edition, condition and eligibility before relying " +
                    "on a match. Offer prices and actual fees can change. Include applicable taxes, fulfillment " +
                    "and other costs in your estimate.")
                Button(onClick = onUse, modifier = Modifier.fillMaxWidth()) {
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
                var savedDeals by remember { mutableStateOf(loadDeals(context).toList()) }

                // Scanner controls
                var automaticMode by remember { mutableStateOf(true) }
                var productSearch by remember { mutableStateOf("") }
                var selectedCategories by remember { mutableStateOf(productCategories.toSet()) }
                var scanning by remember { mutableStateOf(false) }
                var stopRequested by remember { mutableStateOf(false) }
                var searchMessage by remember { mutableStateOf("") }
                var scannerResults by remember { mutableStateOf(listOf<ScannerDeal>()) }
                val expandedResults = remember { mutableStateMapOf<String, Boolean>() }
                var scanLimit by remember { mutableStateOf(10) }
                var scanSizeMenu by remember { mutableStateOf(false) }
                var scannedCount by remember { mutableStateOf(0) }
                var candidateCount by remember { mutableStateOf(0) }
                var scannerFee by remember { mutableStateOf(AMAZON_FEE_PERCENT.toString()) }
                var scannerOtherCosts by remember { mutableStateOf("0") }

                var ebayPriceRange by remember { mutableStateOf(0f..500f) }
                var useMinimumProfit by remember { mutableStateOf(false) }
                var minimumScannerProfit by remember { mutableStateOf("10") }
                var useMinimumMargin by remember { mutableStateOf(false) }
                var minimumScannerMargin by remember { mutableStateOf("20") }
                var requireBothFilters by remember { mutableStateOf(true) }

                var scannerSort by remember { mutableStateOf(ScannerSort.PROFIT) }
                var scannerSortDescending by remember { mutableStateOf(true) }
                var sortMenuExpanded by remember { mutableStateOf(false) }

                // Manual Amazon search and price lookup
                var amazonSearchQuery by remember { mutableStateOf("") }
                var amazonProducts by remember { mutableStateOf(listOf<AmazonProduct>()) }
                var amazonSearching by remember { mutableStateOf(false) }
                var amazonSearchMessage by remember { mutableStateOf("") }
                var selectedAmazonAsin by remember { mutableStateOf("") }
                var amazonPriceLoading by remember { mutableStateOf(false) }
                var amazonPriceMessage by remember { mutableStateOf("") }
                var amazonPriceResult by remember { mutableStateOf<AmazonPriceResult?>(null) }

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

                fun isDuplicate(candidate: Deal): Boolean = savedDeals.any {
                    it.name.trim().equals(candidate.name.trim(), true) &&
                        it.ebayPrice == candidate.ebayPrice &&
                        it.amazonPrice == candidate.amazonPrice
                }

                val currentEbay = nonnegative(ebayPrice)
                val currentAmazon = nonnegative(amazonPrice)
                val currentShipping = nonnegative(shipping)
                val currentFee = validFee(feePercent)
                val currentOther = nonnegative(otherCosts)
                val currentTarget = finiteNumber(targetProfit)
                val calculatorValid = currentEbay != null && currentAmazon != null &&
                    currentShipping != null && currentFee != null && currentOther != null

                val calculatorDeal = Deal(
                    dealName, currentEbay ?: 0.0, currentAmazon ?: 0.0,
                    currentShipping ?: 0.0, currentFee ?: AMAZON_FEE_PERCENT,
                    currentOther ?: 0.0, dealCategory, ebayUrl, amazonUrl, notes, dealStatus
                )

                val filteredDeals = savedDeals.filter { deal ->
                    deal.profit >= (finiteNumber(filterMinimumProfit) ?: 0.0) &&
                        deal.roi >= (finiteNumber(filterMinimumROI) ?: 0.0) &&
                        (filterCategory == "All Categories" || deal.category == filterCategory)
                }.let {
                    if (sortDescending) it.sortedByDescending { d -> d.profit }
                    else it.sortedBy { d -> d.profit }
                }

                val visibleScannerResults = scannerResults.filter { result ->
                    val pricePass = result.ebay.price >= ebayPriceRange.start &&
                        result.ebay.price <= ebayPriceRange.endInclusive
                    val profitPass = result.profit >= (finiteNumber(minimumScannerProfit) ?: 0.0)
                    val marginPass = result.margin >= (finiteNumber(minimumScannerMargin) ?: 0.0)
                    val filterPass = when {
                        useMinimumProfit && useMinimumMargin ->
                            if (requireBothFilters) profitPass && marginPass else profitPass || marginPass
                        useMinimumProfit -> profitPass
                        useMinimumMargin -> marginPass
                        else -> true
                    }
                    pricePass && filterPass
                }.let { results ->
                    when (scannerSort) {
                        ScannerSort.PROFIT -> if (scannerSortDescending)
                            results.sortedByDescending { it.profit } else results.sortedBy { it.profit }
                        ScannerSort.RANK -> {
                            // Unknown ranks remain last in either direction.
                            val ranked = results.filter { it.amazon.rank != null }
                            val ordered = if (scannerSortDescending)
                                ranked.sortedByDescending { it.amazon.rank }
                                else ranked.sortedBy { it.amazon.rank }
                            ordered + results.filter { it.amazon.rank == null }
                        }
                        ScannerSort.NAME -> if (scannerSortDescending)
                            results.sortedByDescending { it.amazon.title.lowercase(Locale.US) }
                            else results.sortedBy { it.amazon.title.lowercase(Locale.US) }
                        ScannerSort.BUYING_PRICE -> if (scannerSortDescending)
                            results.sortedByDescending { it.buyingTotal }
                            else results.sortedBy { it.buyingTotal }
                        ScannerSort.MARGIN -> if (scannerSortDescending)
                            results.sortedByDescending { it.margin } else results.sortedBy { it.margin }
                        ScannerSort.ROI -> if (scannerSortDescending)
                            results.sortedByDescending { it.roi } else results.sortedBy { it.roi }
                        ScannerSort.MATCH_PRIORITY -> if (scannerSortDescending)
                            results.sortedWith(compareByDescending<ScannerDeal> { it.matchConfidence.priority }
                                .thenByDescending { it.profit })
                            else results.sortedWith(compareBy<ScannerDeal> { it.matchConfidence.priority }
                                .thenByDescending { it.profit })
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
                        RadioButton(automaticMode, { automaticMode = true }, enabled = !scanning)
                        Text("Automatic category")
                        Spacer(Modifier.width(8.dp))
                        RadioButton(!automaticMode, { automaticMode = false }, enabled = !scanning)
                        Text("Keyword")
                    }

                    if (!automaticMode) {
                        OutlinedTextField(productSearch, { productSearch = it },
                            label = { Text("Product name or keyword") },
                            modifier = Modifier.fillMaxWidth(), enabled = !scanning)
                    } else {
                        Text("Choose categories")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(selectedCategories.size == productCategories.size, {
                                selectedCategories = if (it) productCategories.toSet() else emptySet()
                            }, enabled = !scanning)
                            Text("Select all categories")
                        }
                        productCategories.forEach { category ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(category in selectedCategories, { checked ->
                                    selectedCategories = if (checked) selectedCategories + category
                                        else selectedCategories - category
                                }, enabled = !scanning)
                                Text(category)
                            }
                        }
                    }

                    Text("Maximum eBay listings to check", style = MaterialTheme.typography.titleMedium)
                    Box {
                        OutlinedButton(onClick = { scanSizeMenu = true }, enabled = !scanning) {
                            Text("$scanLimit listings")
                        }
                        DropdownMenu(scanSizeMenu, { scanSizeMenu = false }) {
                            scanSizes.forEach { size ->
                                DropdownMenuItem(text = { Text("$size listings") }, onClick = {
                                    scanLimit = size
                                    scanSizeMenu = false
                                })
                            }
                        }
                    }
                    Text("Category searches share the scan limit. Actual listing counts depend on the server.")

                    HorizontalDivider()
                    Text("eBay buying price range", style = MaterialTheme.typography.titleMedium)
                    Text("${money(ebayPriceRange.start.toDouble())} – ${money(ebayPriceRange.endInclusive.toDouble())}")
                    RangeSlider(value = ebayPriceRange, onValueChange = { ebayPriceRange = it },
                        valueRange = 0f..500f, steps = 99)
                    Text("Price range applies to the eBay item price, before shipping. You can adjust it after a scan.")

                    HorizontalDivider()
                    Text("Scanner cost estimates", style = MaterialTheme.typography.titleMedium)
                    MoneyInput("Estimated Amazon fee (%)", scannerFee, !scanning) { scannerFee = it }
                    MoneyInput("Other estimated costs per item (\$)", scannerOtherCosts, !scanning) {
                        scannerOtherCosts = it
                    }
                    Text("The default 15% is an estimate, not an actual fee quote. Enter any additional costs. " +
                        "Only clearly New eBay items with known shipping and USD offers are checked.")

                    HorizontalDivider()
                    Text("Profit filters", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(useMinimumProfit, { useMinimumProfit = it })
                        Text("Require minimum net profit")
                    }
                    if (useMinimumProfit) MoneyInput("Minimum net profit (\$)", minimumScannerProfit) {
                        minimumScannerProfit = it
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(useMinimumMargin, { useMinimumMargin = it })
                        Text("Require minimum profit margin")
                    }
                    if (useMinimumMargin) MoneyInput("Minimum profit margin (%)", minimumScannerMargin) {
                        minimumScannerMargin = it
                    }
                    if (useMinimumProfit && useMinimumMargin) {
                        Text("When both filters are enabled:")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(requireBothFilters, { requireBothFilters = true })
                            Text("Require both")
                            Spacer(Modifier.width(12.dp))
                            RadioButton(!requireBothFilters, { requireBothFilters = false })
                            Text("Require either")
                        }
                    }
                    Text("If neither filter is enabled, no minimum profit or margin threshold is applied.")
                    Text("Matches are color coded: High, Medium and Low. Low confidence is a lead for manual review, not a confirmed match.")

                    Button(
                        onClick = {
                            if (scanning) {
                                stopRequested = true
                                searchMessage = "Stopping after the current request..."
                            } else {
                                // Capture the selected settings so changes cannot affect a running scan.
                                val mode = automaticMode
                                val queries = if (mode) productCategories.filter { it in selectedCategories }
                                    else listOf(productSearch.trim())
                                val limit = scanLimit
                                val feeRate = validFee(scannerFee)
                                val extraCosts = nonnegative(scannerOtherCosts)
                                if (queries.isEmpty() || queries.any { it.isBlank() }) {
                                    searchMessage = "Select at least one category or enter a keyword."
                                } else if (feeRate == null || extraCosts == null) {
                                    searchMessage = "Enter a fee from 0–100% and nonnegative other costs."
                                } else {
                                    scanning = true
                                    stopRequested = false
                                    scannerResults = emptyList()
                                    expandedResults.clear()
                                    scannedCount = 0
                                    candidateCount = 0
                                    searchMessage = "Searching eBay..."

                                    scope.launch {
                                        var checked = 0
                                        var noShipping = 0
                                        var notNew = 0
                                        var wrongCurrency = 0
                                        var noMatch = 0
                                        var pricingErrors = 0
                                        var categoryErrors = 0
                                        var lastError = ""
                                        try {
                                            val groups = mutableListOf<List<ScanCandidate>>()
                                            // One request per category, then round-robin sampling.
                                            // For a single keyword, ask for the selected scan size.
                                            val perQuery = if (queries.size == 1) limit else
                                                maxOf(10, (limit + queries.size - 1) / queries.size)
                                            for ((index, query) in queries.withIndex()) {
                                                if (stopRequested) break
                                                searchMessage = "Searching eBay: $query (${index + 1}/${queries.size})"
                                                try {
                                                    val found = searchEbay(query, perQuery)
                                                    if (stopRequested) break
                                                    val category = if (mode) query else "Other"
                                                    groups.add(found.map { ScanCandidate(it, category) })
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (e: Exception) {
                                                    categoryErrors++
                                                    lastError = e.message.orEmpty().take(160)
                                                }
                                            }

                                            val candidates = balancedCandidates(groups, limit)
                                            candidateCount = candidates.size

                                            for (candidate in candidates) {
                                                if (stopRequested) break
                                                val listing = candidate.listing
                                                checked++
                                                scannedCount = checked
                                                searchMessage = "Checking $checked of ${candidates.size}: ${listing.title}"
                                                if (!isFactoryNew(listing)) {
                                                    notNew++
                                                    continue
                                                }
                                                if (listing.currency != "USD") {
                                                    wrongCurrency++
                                                    continue
                                                }
                                                val shippingCost = listing.shipping
                                                if (shippingCost == null) {
                                                    noShipping++
                                                    continue
                                                }

                                                try {
                                                    val products = searchAmazon(listing.title)
                                                    if (stopRequested) break
                                                    val match = findConfidentMatch(listing, products)
                                                    if (match == null) {
                                                        noMatch++
                                                        continue
                                                    }
                                                    val product = match.product
                                                    searchMessage = "Checking Amazon offers ($checked/${candidates.size}): ${product.title}"
                                                    val pricing = fetchAmazonPrice(product.asin)
                                                    if (stopRequested) break
                                                    val offer = pricing.lowestOffer
                                                        ?: throw IllegalStateException("No lowest New offer.")
                                                    if (offer.currency != "USD") {
                                                        wrongCurrency++
                                                        continue
                                                    }
                                                    val buyingTotal = listing.price + shippingCost
                                                    val sellingPrice = offer.totalPrice
                                                    val fee = sellingPrice * feeRate / 100.0
                                                    val profit = sellingPrice - buyingTotal - fee - extraCosts
                                                    val margin = if (sellingPrice > 0.0)
                                                        profit / sellingPrice * 100.0 else 0.0
                                                    val investment = buyingTotal + fee + extraCosts
                                                    val roi = if (investment > 0.0)
                                                        profit / investment * 100.0 else 0.0
                                                    val deal = ScannerDeal(
                                                        listing, product, pricing, buyingTotal, sellingPrice,
                                                        fee, profit, margin, feeRate, extraCosts, roi,
                                                        candidate.category, match.reason, match.confidence
                                                    )
                                                    scannerResults = scannerResults + deal
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (e: Exception) {
                                                    pricingErrors++
                                                    lastError = e.message.orEmpty().take(160)
                                                }
                                            }

                                            searchMessage = (if (stopRequested) "Scan stopped." else "Scan finished.") +
                                                " Checked $checked of ${candidates.size} available eBay listings. " +
                                                "${scannerResults.size} potential matches (" +
                                                "${scannerResults.count { it.matchConfidence == MatchConfidence.HIGH }} high, " +
                                                "${scannerResults.count { it.matchConfidence == MatchConfidence.MEDIUM }} medium, " +
                                                "${scannerResults.count { it.matchConfidence == MatchConfidence.LOW }} low), " +
                                                "$noMatch unmatched, " +
                                                "$notNew non-New or unknown condition, $noShipping unknown shipping, " +
                                                "$wrongCurrency non-USD, $pricingErrors Amazon search/pricing errors, " +
                                                "$categoryErrors eBay search errors." +
                                                if (lastError.isNotBlank()) " Last error: $lastError" else ""
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            searchMessage = "Scan failed: ${e.message ?: "Unknown error"}"
                                        } finally {
                                            scanning = false
                                            stopRequested = false
                                        }
                                    }
                                }
                            }
                        },
                        enabled = if (scanning) !stopRequested else !amazonSearching && !amazonPriceLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(when {
                            stopRequested -> "Stopping..."
                            scanning -> "Stop Scanning"
                            else -> "Start Scanning"
                        })
                    }

                    if (scanning) {
                        if (candidateCount > 0) {
                            LinearProgressIndicator(
                                progress = scannedCount.toFloat() / candidateCount.toFloat(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (searchMessage.isNotBlank()) Text(searchMessage)

                    if (scannerResults.isNotEmpty()) {
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()) {
                            Text("SEARCH RESULTS (${visibleScannerResults.size})",
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f))
                            Box {
                                TextButton(onClick = { sortMenuExpanded = true }) { Text("Sort ▼") }
                                DropdownMenu(sortMenuExpanded, { sortMenuExpanded = false }) {
                                    ScannerSort.values().forEach { option ->
                                        DropdownMenuItem(text = {
                                            Text(when (option) {
                                                ScannerSort.PROFIT -> "Profit"
                                                ScannerSort.RANK -> "Amazon Rank"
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

                        Text("Sorted by ${scannerSort.name.lowercase(Locale.US)}. Sorting does not rerun the scan.")
                        if (scannerSort == ScannerSort.RANK) {
                            Text("Ranks from different Amazon categories are not directly comparable.")
                        }

                        visibleScannerResults.forEach { result ->
                            val resultKey = listingKey(result.ebay)
                            key(resultKey) {
                                ScannerResultCard(
                                    result = result,
                                    expanded = expandedResults[resultKey] == true,
                                    onExpand = { expandedResults[resultKey] = expandedResults[resultKey] != true },
                                    onUse = {
                                        dealName = result.amazon.title
                                        ebayPrice = result.ebay.price.toString()
                                        amazonPrice = result.sellingPrice.toString()
                                        shipping = result.ebay.shipping?.toString() ?: "0"
                                        feePercent = result.feePercent.toString()
                                        otherCosts = result.otherCosts.toString()
                                        ebayUrl = result.ebay.url
                                        amazonUrl = result.amazon.url
                                        selectedAmazonAsin = result.amazon.asin
                                        amazonPriceResult = result.pricing
                                        dealCategory = result.category
                                        amazonPriceMessage = "Scanner offer price copied to calculator."
                                        saveMessage = "Selected ${result.matchConfidence.label.lowercase(Locale.US)} priority result. Verify the exact product before relying on the estimate."
                                    }
                                )
                            }
                        }
                        if (visibleScannerResults.isEmpty()) {
                            Text("No results meet the current price and profitability filters. Try adjusting the filters.")
                        }
                    }

                    // -----------------------------------------------------
                    // AMAZON CATALOG SEARCH
                    // -----------------------------------------------------
                    HorizontalDivider()
                    Text("AMAZON PRODUCT SEARCH", style = MaterialTheme.typography.titleLarge)
                    Text("Search Amazon's catalog manually.")
                    OutlinedTextField(amazonSearchQuery, { amazonSearchQuery = it },
                        label = { Text("Amazon product name or keyword") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(
                        onClick = {
                            val query = amazonSearchQuery.trim()
                            if (query.isBlank()) {
                                amazonSearchMessage = "Enter a product name or keyword."
                            } else {
                                amazonSearching = true
                                amazonProducts = emptyList()
                                amazonSearchMessage = "Searching Amazon catalog..."
                                scope.launch {
                                    try {
                                        amazonProducts = searchAmazon(query)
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
                        enabled = !amazonSearching && !scanning && !amazonPriceLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (amazonSearching) "Searching..." else "Search Amazon")
                    }
                    if (amazonSearchMessage.isNotBlank()) Text(amazonSearchMessage)
                    amazonProducts.forEach { product ->
                        key(product.asin) {
                            Card {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (product.imageUrl.isNotBlank()) {
                                        AsyncImage(model = product.imageUrl, contentDescription = product.title,
                                            modifier = Modifier.size(75.dp))
                                    }
                                    Column(Modifier.weight(1f).padding(start = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(product.title, style = MaterialTheme.typography.titleSmall)
                                        Text("ASIN: ${product.asin}")
                                        Text(if (product.rank != null) "Rank: ${product.rank}" +
                                            if (product.rankCategory.isNotBlank()) " (${product.rankCategory})" else ""
                                            else "Rank unavailable")
                                        ProductLink("Open Amazon product", product.url)
                                        OutlinedButton(onClick = {
                                            dealName = product.title
                                            amazonUrl = product.url
                                            selectedAmazonAsin = product.asin
                                            amazonPrice = ""
                                            amazonPriceResult = null
                                            amazonPriceMessage = "Product selected. Tap Get Amazon Prices."
                                            amazonSearchMessage = "Amazon product selected."
                                        }, enabled = !amazonPriceLoading) {
                                            Text("Use This Amazon Product")
                                        }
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
                                        val result = fetchAmazonPrice(requestedAsin)
                                        if (selectedAmazonAsin == requestedAsin) {
                                            amazonPriceResult = result
                                            val lowest = result.lowestOffer
                                                ?: throw IllegalStateException("No lowest offer returned.")
                                            amazonPrice = "%.2f".format(Locale.US, lowest.totalPrice)
                                            amazonPriceMessage = "Amazon pricing loaded. Select an offer below."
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
                            enabled = !amazonPriceLoading && !scanning && !amazonSearching,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (amazonPriceLoading) "Getting Amazon Prices..." else "Get Amazon Prices")
                        }
                        if (amazonPriceMessage.isNotBlank()) Text(amazonPriceMessage)
                        amazonPriceResult?.let { result ->
                            Card {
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
                    MoneyInput("Amazon fee (%)", feePercent) { feePercent = it }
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
                        Card {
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

                    // -----------------------------------------------------
                    // BULK DEAL ENTRY
                    // -----------------------------------------------------
                    HorizontalDivider()
                    Text("BULK DEAL ENTRY", style = MaterialTheme.typography.titleLarge)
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

                    // -----------------------------------------------------
                    // DASHBOARD AND CSV EXPORT
                    // -----------------------------------------------------
                    HorizontalDivider()
                    Text("DASHBOARD", style = MaterialTheme.typography.titleLarge)
                    val totalProfit = savedDeals.sumOf { it.profit }
                    val averageProfit = if (savedDeals.isNotEmpty()) totalProfit / savedDeals.size else 0.0
                    val bestDeal = savedDeals.maxByOrNull { it.profit }
                    Card {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Saved deals: ${savedDeals.size}")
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
                            listOf(d.name, d.category, d.ebayPrice.toString(), d.amazonPrice.toString(),
                                d.shipping.toString(), d.feePercent.toString(), d.otherCosts.toString(),
                                "%.2f".format(Locale.US, d.profit), "%.2f".format(Locale.US, d.margin),
                                "%.2f".format(Locale.US, d.roi), d.score.toString(), d.status,
                                d.ebayUrl, d.amazonUrl, d.notes).joinToString(",") { csvCell(it) }
                        }
                        csvContent = header + "\n" + rows
                        csvLauncher.launch("FlipFinder_Deals.csv")
                    }, modifier = Modifier.fillMaxWidth()) { Text("Export Deals to CSV Spreadsheet") }
                    if (exportMessage.isNotBlank()) Text(exportMessage)

                    // -----------------------------------------------------
                    // SAVED DEALS
                    // -----------------------------------------------------
                    HorizontalDivider()
                    Text("SAVED DEALS", style = MaterialTheme.typography.titleLarge)
                    MoneyInput("Minimum profit filter (\$)", filterMinimumProfit) { filterMinimumProfit = it }
                    MoneyInput("Minimum ROI filter (%)", filterMinimumROI) { filterMinimumROI = it }
                    Text("Category filter")
                    CategoryPicker(filterCategory, { filterCategory = it }, listOf("All Categories") + productCategories)
                    Button(onClick = { sortDescending = !sortDescending },
                        modifier = Modifier.fillMaxWidth()) {
                        Text(if (sortDescending) "Sort: Highest Profit First" else "Sort: Lowest Profit First")
                    }
                    Text("Showing ${filteredDeals.size} of ${savedDeals.size} deals")
                    filteredDeals.forEach { deal ->
                        Card {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(deal.name, style = MaterialTheme.typography.titleMedium)
                                Text("Category: ${deal.category}")
                                Text("Status: ${deal.status}")
                                Text("Estimated profit: ${money(deal.profit)}")
                                Text("Margin: ${percent(deal.margin)}")
                                Text("ROI: ${percent(deal.roi)}")
                                Text("Opportunity score: ${deal.score}/100")
                                val meetsTargets = deal.profit >= (finiteNumber(minimumScannerProfit) ?: 10.0) &&
                                    deal.roi >= (finiteNumber(filterMinimumROI) ?: 0.0)
                                Text(if (meetsTargets) "Meets your scanner profit and ROI targets"
                                    else "Below your scanner profit or ROI target")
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
                                        editAmazon = deal.amazonPrice.toString()
                                        editShipping = deal.shipping.toString()
                                        editFee = deal.feePercent.toString()
                                        editOther = deal.otherCosts.toString()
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
                    if (savedDeals.isEmpty()) {
                        Text("No saved deals yet. Use the calculator to add your first deal.")
                    }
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
                                        editCategory, editEbayUrl, editAmazonUrl, editNotes, editStatus)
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
}
