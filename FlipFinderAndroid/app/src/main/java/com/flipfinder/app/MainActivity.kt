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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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

val productCategories = listOf(
    "Electronics",
    "Toys & Games",
    "Tools & Home Improvement",
    "Home & Kitchen",
    "Clothing & Shoes",
    "Sports & Outdoors",
    "Collectibles",
    "Automotive",
    "Health & Beauty",
    "Other"
)

val inventoryStatuses = listOf(
    "Watching",
    "Purchased",
    "Listed on Amazon",
    "Sold",
    "Not Profitable"
)

data class EbayListing(
    val title: String,
    val price: Double,
    val currency: String,
    val condition: String,
    val url: String,
    val shipping: String
)

data class AmazonProduct(
    val title: String,
    val asin: String,
    val brand: String,
    val url: String
)

suspend fun searchEbay(query: String): List<EbayListing> =
    withContext(Dispatchers.IO) {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = URL("${WORKER_URL}search?q=$encodedQuery&limit=10")
        val connection = url.openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 20000

            val responseCode = connection.responseCode
            val responseStream =
                if (responseCode in 200..299) connection.inputStream
                else connection.errorStream

            val response = responseStream.bufferedReader().use {
                it.readText()
            }

            if (responseCode !in 200..299) {
                throw Exception("Server returned error $responseCode: $response")
            }

            val json = JSONObject(response)
            val items = json.optJSONArray("itemSummaries") ?: JSONArray()
            val results = mutableListOf<EbayListing>()

            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val priceObject = item.optJSONObject("price") ?: JSONObject()
                val price = priceObject.optString("value").toDoubleOrNull() ?: 0.0
                val currency = priceObject.optString("currency", "USD")

                val shippingOptions =
                    item.optJSONArray("shippingOptions")
                var shippingText = "Shipping not listed"

                if (shippingOptions != null && shippingOptions.length() > 0) {
                    val shippingOption = shippingOptions.optJSONObject(0)
                    val shippingCost =
                        shippingOption?.optJSONObject("shippingCost")
                    if (shippingCost != null) {
                        shippingText =
                            shippingCost.optString("value", "Unknown") +
                                    " " +
                                    shippingCost.optString("currency", currency)
                    }
                }

                results.add(
                    EbayListing(
                        title = item.optString("title", "Untitled listing"),
                        price = price,
                        currency = currency,
                        condition = item.optString("condition", "Not specified"),
                        url = item.optString("itemWebUrl", ""),
                        shipping = shippingText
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

            val responseCode = connection.responseCode
            val responseStream =
                if (responseCode in 200..299) connection.inputStream
                else connection.errorStream

            val response = responseStream.bufferedReader().use {
                it.readText()
            }

            if (responseCode !in 200..299) {
                throw Exception("Amazon server error $responseCode: $response")
            }

            val json = JSONObject(response)

            if (json.optBoolean("success", true).not()) {
                throw Exception(
                    json.optString("error", "Amazon search was unsuccessful.")
                )
            }

            val resultsObject = json.optJSONObject("results") ?: json

            val items =
                resultsObject.optJSONArray("items")
                    ?: json.optJSONArray("items")
                    ?: JSONArray()

            val products = mutableListOf<AmazonProduct>()

            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue

                val asin = item.optString("asin", "").trim()
                if (asin.isBlank()) continue

                val summaries = item.optJSONArray("summaries")
                val summary = summaries?.optJSONObject(0)

                val title = summary?.optString("itemName", "")
                    ?.takeIf { it.isNotBlank() }
                    ?: item.optString("title", "")
                        .takeIf { it.isNotBlank() }
                    ?: item.optString("itemName", "")
                        .takeIf { it.isNotBlank() }
                    ?: "Amazon product"

                val brand = summary?.optString("brand", "")
                    ?.takeIf { it.isNotBlank() }
                    ?: item.optString("brand", "")

                products.add(
                    AmazonProduct(
                        title = title,
                        asin = asin,
                        brand = brand,
                        url = "https://www.amazon.com/dp/$asin"
                    )
                )
            }

            products.distinctBy { it.asin }
        } finally {
            connection.disconnect()
        }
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

    fun maximumBuyingPrice(targetProfit: Double): Double {
        return amazonPrice -
                (amazonPrice * feePercent / 100.0) -
                shipping - otherCosts - targetProfit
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
                name = item.optString("name", ""),
                ebayPrice = item.optDouble("ebayPrice", 0.0),
                amazonPrice = item.optDouble("amazonPrice", 0.0),
                shipping = item.optDouble("shipping", 0.0),
                feePercent = item.optDouble("feePercent", 15.0),
                otherCosts = item.optDouble("otherCosts", 0.0),
                category = item.optString("category", "Other"),
                ebayUrl = item.optString("ebayUrl", ""),
                amazonUrl = item.optString("amazonUrl", ""),
                notes = item.optString("notes", ""),
                status = item.optString("status", "Watching")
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
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
                var automaticMode by remember { mutableStateOf(true) }
                var productSearch by remember { mutableStateOf("") }
                var minimumProfit by remember { mutableStateOf("10") }
                var selectedCategories by remember {
                    mutableStateOf(productCategories.toSet())
                }
                var scanning by remember { mutableStateOf(false) }
                var searchMessage by remember { mutableStateOf("") }
                var liveListings by remember { mutableStateOf(listOf<EbayListing>()) }

                var amazonSearchQuery by remember { mutableStateOf("") }
                var amazonProducts by remember {
                    mutableStateOf(listOf<AmazonProduct>())
                }
                var amazonSearching by remember { mutableStateOf(false) }
                var amazonSearchMessage by remember { mutableStateOf("") }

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

                var filterMinimumProfit by remember { mutableStateOf("0") }
                var filterMinimumROI by remember { mutableStateOf("0") }
                var filterCategory by remember { mutableStateOf("All Categories") }
                var sortDescending by remember { mutableStateOf(true) }
                var targetProfit by remember { mutableStateOf("10") }

                var bulkText by remember { mutableStateOf("") }
                var bulkMessage by remember { mutableStateOf("") }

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
                    name = dealName,
                    ebayPrice = currentEbay,
                    amazonPrice = currentAmazon,
                    shipping = currentShipping,
                    feePercent = currentFee,
                    otherCosts = currentOther,
                    category = dealCategory,
                    ebayUrl = ebayUrl,
                    amazonUrl = amazonUrl,
                    notes = notes,
                    status = dealStatus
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

                Column(
                    modifier = Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("FlipFinder", style = MaterialTheme.typography.headlineLarge)
                    Text("Resale opportunity calculator and deal tracker")
                    HorizontalDivider()

                    Text("DEAL SCANNER", style = MaterialTheme.typography.titleLarge)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = automaticMode,
                            onClick = { automaticMode = true }
                        )
                        Text("Automatic category mode")
                        Spacer(Modifier.width(8.dp))
                        RadioButton(
                            selected = !automaticMode,
                            onClick = { automaticMode = false }
                        )
                        Text("Keyword search")
                    }

                    if (!automaticMode) {
                        OutlinedTextField(
                            value = productSearch,
                            onValueChange = { productSearch = it },
                            label = { Text("Product name or keyword") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Text("Choose categories")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = selectedCategories.size == productCategories.size,
                            onCheckedChange = {
                                selectedCategories =
                                    if (it) productCategories.toSet() else emptySet()
                            }
                        )
                        Text("Select all categories")
                    }

                    productCategories.forEach { category ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = category in selectedCategories,
                                onCheckedChange = { checked ->
                                    selectedCategories =
                                        if (checked) selectedCategories + category
                                        else selectedCategories - category
                                }
                            )
                            Text(category)
                        }
                    }

                    MoneyInput("Minimum desired profit ($)", minimumProfit) {
                        minimumProfit = it
                    }

                    Button(
                        onClick = {
                            if (scanning) {
                                scanning = false
                                searchMessage = "Search stopped."
                            } else {
                                val queries = if (automaticMode) {
                                    selectedCategories.toList()
                                } else {
                                    listOf(productSearch.trim())
                                }

                                if (queries.isEmpty() ||
                                    queries.any { it.isBlank() }
                                ) {
                                    searchMessage =
                                        "Select at least one category or enter a keyword."
                                } else {
                                    scanning = true
                                    liveListings = emptyList()
                                    searchMessage = "Searching eBay..."

                                    scope.launch {
                                        try {
                                            val allResults = mutableListOf<EbayListing>()
                                            for (query in queries.take(10)) {
                                                if (!scanning) break
                                                allResults.addAll(searchEbay(query))
                                            }
                                            liveListings = allResults.distinctBy { it.url }
                                            searchMessage =
                                                "${liveListings.size} eBay listings found. " +
                                                "Amazon prices have not yet been matched."
                                        } catch (e: Exception) {
                                            searchMessage =
                                                "Search failed: ${e.message ?: "Unknown error"}"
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

                    if (liveListings.isNotEmpty()) {
                        Text("LIVE EBAY RESULTS", style = MaterialTheme.typography.titleLarge)
                        liveListings.forEach { listing ->
                            Card {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        listing.title,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        "Price: ${listing.currency} " +
                                                "%.2f".format(Locale.US, listing.price)
                                    )
                                    Text("Condition: ${listing.condition}")
                                    Text("Shipping: ${listing.shipping}")
                                    if (listing.url.isNotBlank()) {
                                        Text("eBay listing: ${listing.url}")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            dealName = listing.title
                                            ebayPrice = listing.price.toString()
                                            ebayUrl = listing.url
                                            shipping = "0"
                                            dealCategory =
                                                selectedCategories.firstOrNull() ?: "Other"
                                            searchMessage =
                                                "Listing copied to the calculator. " +
                                                "Enter its Amazon selling price to calculate profit."
                                        }
                                    ) {
                                        Text("Use in Calculator")
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()

                    Text(
                        "AMAZON PRODUCT SEARCH",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        "Search Amazon's catalog for a matching product. " +
                                "Selecting a result fills in the product name and Amazon link."
                    )

                    OutlinedTextField(
                        value = amazonSearchQuery,
                        onValueChange = { amazonSearchQuery = it },
                        label = { Text("Amazon product name or keyword") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Button(
                        onClick = {
                            if (amazonSearching) {
                                amazonSearchMessage = "Please wait for the current search to finish."
                            } else if (amazonSearchQuery.isBlank()) {
                                amazonSearchMessage = "Enter a product name or keyword."
                            } else {
                                amazonSearching = true
                                amazonProducts = emptyList()
                                amazonSearchMessage = "Searching Amazon catalog..."

                                scope.launch {
                                    try {
                                        val results = searchAmazon(amazonSearchQuery.trim())
                                        amazonProducts = results
                                        amazonSearchMessage =
                                            if (results.isEmpty()) {
                                                "No Amazon products found. Try another search."
                                            } else {
                                                "${results.size} Amazon catalog products found. " +
                                                        "Select a product below."
                                            }
                                    } catch (e: Exception) {
                                        amazonSearchMessage =
                                            "Amazon search failed: ${e.message ?: "Unknown error"}"
                                    } finally {
                                        amazonSearching = false
                                    }
                                }
                            }
                        },
                        enabled = !amazonSearching,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (amazonSearching) "Searching Amazon..."
                            else "Search Amazon"
                        )
                    }

                    if (amazonSearchMessage.isNotBlank()) {
                        Text(amazonSearchMessage)
                    }

                    amazonProducts.forEach { product ->
                        Card {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    product.title,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text("ASIN: ${product.asin}")

                                if (product.brand.isNotBlank()) {
                                    Text("Brand: ${product.brand}")
                                }

                                Text("Amazon link: ${product.url}")

                                OutlinedButton(
                                    onClick = {
                                        dealName = product.title
                                        amazonUrl = product.url
                                        amazonSearchMessage =
                                            "Amazon product selected. Enter or verify its current selling price in the calculator."
                                    }
                                ) {
                                    Text("Use This Amazon Product")
                                }
                            }
                        }
                    }

                    HorizontalDivider()
                    Text("PROFIT CALCULATOR", style = MaterialTheme.typography.titleLarge)

                    OutlinedTextField(
                        value = dealName,
                        onValueChange = { dealName = it },
                        label = { Text("Product name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Product category")
                    CategoryPicker(dealCategory, { dealCategory = it })
                    MoneyInput("eBay buying price ($)", ebayPrice) { ebayPrice = it }
                    MoneyInput("Amazon selling price ($)", amazonPrice) { amazonPrice = it }
                    MoneyInput("Shipping cost ($)", shipping) { shipping = it }
                    MoneyInput("Amazon fee (%)", feePercent) { feePercent = it }
                    MoneyInput("Other costs ($)", otherCosts) { otherCosts = it }

                    OutlinedTextField(
                        value = ebayUrl,
                        onValueChange = { ebayUrl = it },
                        label = { Text("eBay listing URL (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = amazonUrl,
                        onValueChange = { amazonUrl = it },
                        label = { Text("Amazon product URL (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Deal notes (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Inventory status")
                    StatusPicker(dealStatus, { dealStatus = it })

                    if (amazonPrice.toDoubleOrNull() != null) {
                        Card {
                            Column(Modifier.padding(12.dp)) {
                                Text("Estimated profit: $${"%.2f".format(calculatorDeal.profit)}")
                                Text("Profit margin: ${"%.1f".format(calculatorDeal.margin)}%")
                                Text("ROI: ${"%.1f".format(calculatorDeal.roi)}%")
                                Text("Opportunity score: ${calculatorDeal.score}/100")
                                MoneyInput("Desired profit target ($)", targetProfit) {
                                    targetProfit = it
                                }
                                Text(
                                    "Maximum eBay buying price: " +
                                            "$${"%.2f".format(calculatorDeal.maximumBuyingPrice(currentTarget))}"
                                )
                                Text(
                                    "Scores are estimates and do not guarantee a sale or profit."
                                )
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
                                    saveMessage = "This deal already exists. Duplicate not added."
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

                    HorizontalDivider()
                    Text("BULK DEAL ENTRY", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "One deal per line:\n" +
                                "Name | Category | eBay price | Amazon price | Shipping | Fee % | Other costs"
                    )
                    OutlinedTextField(
                        value = bulkText,
                        onValueChange = { bulkText = it },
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
                                        it.equals(parts[1], ignoreCase = true)
                                    } ?: "Other"
                                    val candidate = Deal(
                                        name = parts[0],
                                        ebayPrice = parts[2].toDoubleOrNull() ?: -1.0,
                                        amazonPrice = parts[3].toDoubleOrNull() ?: -1.0,
                                        shipping = parts[4].toDoubleOrNull() ?: 0.0,
                                        feePercent = parts[5].toDoubleOrNull() ?: 15.0,
                                        otherCosts = parts[6].toDoubleOrNull() ?: 0.0,
                                        category = category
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

                    HorizontalDivider()
                    Text("DASHBOARD", style = MaterialTheme.typography.titleLarge)

                    val totalProfit = savedDeals.sumOf { it.profit }
                    val averageProfit =
                        if (savedDeals.isNotEmpty()) totalProfit / savedDeals.size else 0.0
                    val bestDeal = savedDeals.maxByOrNull { it.profit }

                    Card {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Saved deals: ${savedDeals.size}")
                            Text("Average estimated profit: $${"%.2f".format(averageProfit)}")
                            Text("Potential total profit: $${"%.2f".format(totalProfit)}")
                            Text("Best deal: ${bestDeal?.name ?: "None"}")
                            if (bestDeal != null) {
                                Text("Best deal profit: $${"%.2f".format(bestDeal.profit)}")
                            }
                            Text("Potential profit is an estimate, not money already earned.")
                            HorizontalDivider()
                            Text("Inventory by status", style = MaterialTheme.typography.titleMedium)
                            inventoryStatuses.forEach { status ->
                                Text("$status: ${savedDeals.count { it.status == status }}")
                            }
                        }
                    }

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
                                Text("Estimated profit: $${"%.2f".format(deal.profit)}")
                                Text("Margin: ${"%.1f".format(deal.margin)}%")
                                Text("ROI: ${"%.1f".format(deal.roi)}%")
                                Text("Opportunity score: ${deal.score}/100")

                                val meetsTargets =
                                    deal.profit >= (minimumProfit.toDoubleOrNull() ?: 10.0) &&
                                            deal.roi >= (filterMinimumROI.toDoubleOrNull() ?: 0.0)
                                Text(
                                    if (meetsTargets) "Meets your scanner profit and ROI targets"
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
                                    OutlinedButton(onClick = { deleteDeal = deal }) {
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

                if (editingDeal != null) {
                    AlertDialog(
                        onDismissRequest = { editingDeal = null },
                        title = { Text("Edit Deal") },
                        text = {
                            Column(
                                modifier = Modifier.heightIn(max = 500.dp)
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
                                        name = editName,
                                        ebayPrice = buy,
                                        amazonPrice = sale,
                                        shipping = editShipping.toDoubleOrNull() ?: 0.0,
                                        feePercent = editFee.toDoubleOrNull() ?: 15.0,
                                        otherCosts = editOther.toDoubleOrNull() ?: 0.0,
                                        category = editCategory,
                                        ebayUrl = editEbayUrl,
                                        amazonUrl = editAmazonUrl,
                                        notes = editNotes,
                                        status = editStatus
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
