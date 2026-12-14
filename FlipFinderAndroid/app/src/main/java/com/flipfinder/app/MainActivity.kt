
package com.flipfinder.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            val allSelected = selectedCategories.size == categories.size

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

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (allSelected) {
                                        selectedCategories.clear()
                                    } else {
                                        selectedCategories.clear()
                                        selectedCategories.addAll(categories)
                                    }
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Checkbox(
                                checked = allSelected,
                                onCheckedChange = { checked ->
                                    selectedCategories.clear()
                                    if (checked) {
                                        selectedCategories.addAll(categories)
                                    }
                                }
                            )
                            Text("All Categories")
                        }

                        HorizontalDivider()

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
                                    .padding(vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = category in selectedCategories,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            selectedCategories.add(category)
                                        } else {
                                            selectedCategories.remove(category)
                                        }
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

                        Spacer(Modifier.height(12.dp))

                        Text(
                            if (scanning) "Scanner interface active"
                            else "${selectedCategories.size} categories selected"
                        )

                        Spacer(Modifier.height(20.dp))

                        Text(
                            "Potential Deals",
                            style = MaterialTheme.typography.titleLarge
                        )

                        Text(
                            "Live product scanning will be connected next.",
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
            }
        }
    }
}
