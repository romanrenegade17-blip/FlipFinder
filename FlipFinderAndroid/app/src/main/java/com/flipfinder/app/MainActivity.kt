
package com.flipfinder.app

import android.os.Bundle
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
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

            var scanning by remember { mutableStateOf(false) }
            var ebayCost by remember { mutableStateOf("") }
            var amazonPrice by remember { mutableStateOf("") }
            var shipping by remember { mutableStateOf("") }
            var feePercent by remember { mutableStateOf("15") }
            var otherCosts by remember { mutableStateOf("") }

            val cost = ebayCost.toDoubleOrNull() ?: 0.0
            val sale = amazonPrice.toDoubleOrNull() ?: 0.0
            val shippingCost = shipping.toDoubleOrNull() ?: 0.0
            val fee = feePercent.toDoubleOrNull() ?: 0.0
            val extra = otherCosts.toDoubleOrNull() ?: 0.0

            val estimatedFees = sale * fee / 100.0
            val profit = sale - cost - shippingCost - estimatedFees - extra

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

                        Spacer(Modifier.height(20.dp))

                        Text(
                            "Choose Product Categories",
                            style = MaterialTheme.typography.titleLarge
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

                        Spacer(Modifier.height(20.dp))

                        Button(
                            onClick = { scanning = !scanning },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = selectedCategories.isNotEmpty()
                        ) {
                            Text(
                                if (scanning) "Stop Scanning"
                                else "Start Scanning"
                            )
                        }

                        Text(
                            if (scanning) "Scanner interface active"
                            else "${selectedCategories.size} categories selected"
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 20.dp)
                        )

                        Text(
                            "Profit Calculator",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Spacer(Modifier.height(12.dp))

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

                        Spacer(Modifier.height(16.dp))

                        Text("Estimated Amazon Fees: $${"%.2f".format(estimatedFees)}")
                        Text(
                            "Estimated Total Costs: $${"%.2f".format(cost + shippingCost + estimatedFees + extra)}"
                        )

                        Spacer(Modifier.height(8.dp))

                        Text(
                            "Estimated Profit: $${"%.2f".format(profit)}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (profit >= 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )

                        Text(
                            "This is an estimate. Actual marketplace fees and costs may vary."
                        )

                        Spacer(Modifier.height(20.dp))

                        Text(
                            "Potential Deals",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            "Live eBay product searching will be connected separately."
                        )
                    }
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
