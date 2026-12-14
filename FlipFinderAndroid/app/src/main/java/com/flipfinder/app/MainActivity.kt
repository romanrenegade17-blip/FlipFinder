
package com.flipfinder.app

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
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
import org.json.JSONArray
import org.json.JSONObject

data class Deal(
    val name: String,
    val ebayPrice: Double,
    val amazonPrice: Double,
    val shipping: Double,
    val feePercent: Double,
    val otherCosts: Double
) {
    val profit: Double
        get() = amazonPrice - ebayPrice - shipping -
            (amazonPrice * feePercent / 100.0) - otherCosts
}

fun loadDeals(context: Context): List<Deal> {
    val preferences = context.getSharedPreferences(
        "FlipFinderDeals", Context.MODE_PRIVATE
    )
    val json = preferences.getString("deals", "[]") ?: "[]"
    val deals = mutableListOf<Deal>()

    try {
        val array = JSONArray(json)
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            deals.add(
                Deal(
                    item.optString("name"),
                    item.optDouble("ebayPrice"),
                    item.optDouble("amazonPrice"),
                    item.optDouble("shipping"),
                    item.optDouble("feePercent",
                        if (item.has("fees")) 15.0 else 15.0),
                    item.optDouble("otherCosts")
                )
            )
        }
    } catch (_: Exception) {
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
        array.put(item)
    }

    context.getSharedPreferences(
        "FlipFinderDeals", Context.MODE_PRIVATE
    ).edit().putString("deals", array.toString()).apply()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val context = this@MainActivity

            val categories = listOf(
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

            val selectedCategories = remember {
                mutableStateListOf<String>().apply {
                    addAll(categories)
                }
            }

            val savedDeals = remember {
                mutableStateListOf<Deal>().apply {
                    addAll(loadDeals(context))
                }
            }

            var automaticMode by remember { mutableStateOf(true) }
            var productSearch by remember { mutableStateOf("") }
            var minimumProfit by remember { mutableStateOf("10") }
            var searchMessage by remember { mutableStateOf("") }
            var scanning by remember { mutableStateOf(false) }
            var sortDescending by remember { mutableStateOf(true) }

            var ebayCost by remember { mutableStateOf("") }
            var amazonPrice by remember { mutableStateOf("") }
            var shipping by remember { mutableStateOf("") }
            var feePercent by remember { mutableStateOf("15") }
            var otherCosts by remember { mutableStateOf("") }
            var saveMessage by remember { mutableStateOf("") }

            var editingIndex by remember { mutableStateOf<Int?>(null) }
            var editName by remember { mutableStateOf("") }
            var editEbay by remember { mutableStateOf("") }
            var editAmazon by remember { mutableStateOf("") }
            var editShipping by remember { mutableStateOf("") }
            var editFee by remember { mutableStateOf("15") }
            var editOther by remember { mutableStateOf("") }

            val cost = ebayCost.toDoubleOrNull() ?: 0.0
            val sale = amazonPrice.toDoubleOrNull() ?: 0.0
            val shippingCost = shipping.toDoubleOrNull() ?: 0.0
            val fee = feePercent.toDoubleOrNull() ?: 0.0
            val extra = otherCosts.toDoubleOrNull() ?: 0.0

            val estimatedFees = sale * fee / 100.0
            val profit = sale - cost - shippingCost -
                estimatedFees - extra

            val displayedDeals = if (sortDescending) {
                savedDeals.sortedByDescending { it.profit }
            } else {
                savedDeals.sortedBy { it.profit }
            }

            MaterialTheme {
                Scaffold { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(20.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            "FlipFinder",
                            style = MaterialTheme.typography.headlineLarge
                        )
                        Text("eBay to Amazon Deal Finder")

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 16.dp)
                        )

                        Text(
                            "Product Search",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text("Choose Search Mode")

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = automaticMode,
                                onClick = {
                                    automaticMode = true
                                    searchMessage = ""
                                }
                            )
                            Text(
                                "Automatic Deal Hunting",
                                modifier = Modifier.clickable {
                                    automaticMode = true
                                    searchMessage = ""
                                }
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = !automaticMode,
                                onClick = {
                                    automaticMode = false
                                    searchMessage = ""
                                }
                            )
                            Text(
                                "Specific Product Search",
                                modifier = Modifier.clickable {
                                    automaticMode = false
                                    searchMessage = ""
                                }
                            )
                        }

                        if (!automaticMode) {
                            OutlinedTextField(
                                value = productSearch,
                                onValueChange = { productSearch = it },
                                label = { Text("Enter product or keyword") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = minimumProfit,
                            onValueChange = { minimumProfit = it },
                            label = { Text("Minimum Profit ($)") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(Modifier.height(12.dp))

                        Text(
                            "Choose Product Categories",
                            style = MaterialTheme.typography.titleMedium
                        )

                        val allSelected =
                            selectedCategories.size == categories.size

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                selectedCategories.clear()
                                if (!allSelected) {
                                    selectedCategories.addAll(categories)
                                }
                            }
                        ) {
                            Checkbox(
                                checked = allSelected,
                                onCheckedChange = {
                                    selectedCategories.clear()
                                    if (it) selectedCategories.addAll(categories)
                                }
                            )
                            Text("All Categories")
                        }

                        categories.forEach { category ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (category in selectedCategories) {
                                            selectedCategories.remove(category)
                                        } else {
                                            selectedCategories.add(category)
                                        }
                                    }
                            ) {
                                Checkbox(
                                    checked = category in selectedCategories,
                                    onCheckedChange = {
                                        if (it) selectedCategories.add(category)
                                        else selectedCategories.remove(category)
                                    }
                                )
                                Text(category)
                            }
                        }

                        Button(
                            onClick = {
                                scanning = true
                                searchMessage =
                                    if (!automaticMode && productSearch.isBlank()) {
                                        scanning = false
                                        "Enter a product name first."
                                    } else {
                                        val mode = if (automaticMode) {
                                            "Automatic Deal Hunting"
                                        } else {
                                            "Product: $productSearch"
                                        }

                                        "$mode\n" +
                                        "Categories: ${selectedCategories.size}\n" +
                                        "Minimum profit: $${minimumProfit}\n\n" +
                                        "Live eBay connection is not connected yet."
                                    }
                            },
                            enabled = selectedCategories.isNotEmpty() &&
                                (minimumProfit.toDoubleOrNull() ?: -1.0) >= 0,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Start Scanning")
                        }

                        OutlinedButton(
                            onClick = {
                                scanning = false
                                searchMessage = "Scanning stopped."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Stop Scanning")
                        }

                        if (searchMessage.isNotBlank()) {
                            Text(
                                searchMessage,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 20.dp)
                        )

                        Text(
                            "Profit Calculator",
                            style = MaterialTheme.typography.titleLarge
                        )

                        MoneyInput("eBay Purchase Price ($)", ebayCost) {
                            ebayCost = it
                        }

                        MoneyInput("Amazon Selling Price ($)", amazonPrice) {
                            amazonPrice = it
                        }

                        MoneyInput("Shipping Cost ($)", shipping) {
                            shipping = it
                        }

                        MoneyInput("Amazon Fee (%)", feePercent) {
                            feePercent = it
                        }

                        MoneyInput("Other Costs ($)", otherCosts) {
                            otherCosts = it
                        }

                        Spacer(Modifier.height(12.dp))

                        Text("Estimated Amazon Fees: $${"%.2f".format(estimatedFees)}")
                        Text(
                            "Estimated Total Costs: $${"%.2f".format(cost + shippingCost + estimatedFees + extra)}"
                        )

                        Text(
                            "Estimated Profit: $${"%.2f".format(profit)}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (profit >= 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )

                        Button(
                            onClick = {
                                if (productSearch.isBlank()) {
                                    saveMessage = "Enter a product name before saving."
                                } else if (
                                    ebayCost.toDoubleOrNull() == null ||
                                    amazonPrice.toDoubleOrNull() == null ||
                                    shipping.toDoubleOrNull() == null ||
                                    feePercent.toDoubleOrNull() == null ||
                                    otherCosts.toDoubleOrNull() == null
                                ) {
                                    saveMessage = "Enter valid numbers in all calculator fields."
                                } else {
                                    savedDeals.add(
                                        Deal(
                                            productSearch,
                                            cost,
                                            sale,
                                            shippingCost,
                                            fee,
                                            extra
                                        )
                                    )
                                    saveDeals(context, savedDeals)
                                    saveMessage = "Deal saved successfully!"
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Deal")
                        }

                        if (saveMessage.isNotBlank()) {
                            Text(
                                saveMessage,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 20.dp)
                        )

                        Text(
                            "Saved Deals (${savedDeals.size})",
                            style = MaterialTheme.typography.titleLarge
                        )

                        OutlinedButton(
                            onClick = {
                                sortDescending = !sortDescending
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (sortDescending) {
                                    "Sort: Highest Profit First"
                                } else {
                                    "Sort: Lowest Profit First"
                                }
                            )
                        }

                        if (savedDeals.isEmpty()) {
                            Text("No saved deals yet.")
                        }

                        displayedDeals.forEach { deal ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        deal.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text("eBay Price: $${"%.2f".format(deal.ebayPrice)}")
                                    Text("Amazon Price: $${"%.2f".format(deal.amazonPrice)}")
                                    Text("Shipping: $${"%.2f".format(deal.shipping)}")
                                    Text("Estimated Profit: $${"%.2f".format(deal.profit)}")

                                    Row {
                                        TextButton(
                                            onClick = {
                                                val index = savedDeals.indexOf(deal)
                                                if (index >= 0) {
                                                    editingIndex = index
                                                    editName = deal.name
                                                    editEbay = deal.ebayPrice.toString()
                                                    editAmazon = deal.amazonPrice.toString()
                                                    editShipping = deal.shipping.toString()
                                                    editFee = deal.feePercent.toString()
                                                    editOther = deal.otherCosts.toString()
                                                }
                                            }
                                        ) {
                                            Text("Edit Deal")
                                        }

                                        TextButton(
                                            onClick = {
                                                savedDeals.remove(deal)
                                                saveDeals(context, savedDeals)
                                            }
                                        ) {
                                            Text("Delete Deal")
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(20.dp))
                        Text(
                            "Live eBay product searching will be connected separately."
                        )
                    }
                }

                if (editingIndex != null) {
                    AlertDialog(
                        onDismissRequest = { editingIndex = null },
                        title = { Text("Edit Saved Deal") },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(
                                    rememberScrollState()
                                )
                            ) {
                                OutlinedTextField(
                                    value = editName,
                                    onValueChange = { editName = it },
                                    label = { Text("Product Name") }
                                )
                                MoneyInput("eBay Purchase Price ($)", editEbay) {
                                    editEbay = it
                                }
                                MoneyInput("Amazon Selling Price ($)", editAmazon) {
                                    editAmazon = it
                                }
                                MoneyInput("Shipping Cost ($)", editShipping) {
                                    editShipping = it
                                }
                                MoneyInput("Amazon Fee (%)", editFee) {
                                    editFee = it
                                }
                                MoneyInput("Other Costs ($)", editOther) {
                                    editOther = it
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val index = editingIndex
                                    val e = editEbay.toDoubleOrNull()
                                    val a = editAmazon.toDoubleOrNull()
                                    val s = editShipping.toDoubleOrNull()
                                    val f = editFee.toDoubleOrNull()
                                    val o = editOther.toDoubleOrNull()

                                    if (
                                        index != null &&
                                        editName.isNotBlank() &&
                                        e != null && a != null &&
                                        s != null && f != null && o != null &&
                                        e >= 0 && a >= 0 && s >= 0 &&
                                        f >= 0 && o >= 0
                                    ) {
                                        savedDeals[index] = Deal(
                                            editName, e, a, s, f, o
                                        )
                                        saveDeals(context, savedDeals)
                                        editingIndex = null
                                    }
                                }
                            ) {
                                Text("Save Changes")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { editingIndex = null }
                            ) {
                                Text("Cancel")
                            }
                        }
                    )
                }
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
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal
        ),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    )
}
