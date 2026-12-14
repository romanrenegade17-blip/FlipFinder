package com.flipfinder.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var scanning by remember { mutableStateOf(false) }

            MaterialTheme {
                Scaffold { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "FlipFinder",
                            style = MaterialTheme.typography.headlineLarge
                        )

                        Text("eBay to Amazon Deal Finder")

                        Spacer(Modifier.height(24.dp))

                        Button(
                            onClick = { scanning = !scanning },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (scanning) "Stop Scanning" else "Start Scanning")
                        }

                        Spacer(Modifier.height(16.dp))

                        Text(
                            if (scanning) "Scanner interface active" 
                            else "Ready to find profitable products"
                        )

                        Spacer(Modifier.height(24.dp))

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
