package io.github.dismasau.alchemy101.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.dismasau.alchemy101.BuildConfig
import io.github.dismasau.alchemy101.data.afcd.AfcdDatabase

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section(
                "Alchemy 101",
                "Version ${BuildConfig.VERSION_NAME}. A personal calorie and macro tracker. " +
                    "Everything you log stays on this phone.",
            )
            Section(
                "Australian Food Composition Database",
                "Generic Australian foods come from the Australian Food Composition Database, " +
                    "${AfcdDatabase.RELEASE}, published by Food Standards Australia New Zealand " +
                    "(FSANZ) at foodstandards.gov.au and used under a Creative Commons Attribution " +
                    "licence. Values were converted to this app's format; liquids are shown per " +
                    "100 ml. FSANZ does not endorse this app.",
            )
            Section(
                "Open Food Facts",
                "Packaged products are looked up by barcode, or by name when you ask, on " +
                    "Open Food Facts (openfoodfacts.org). Its database is made available under " +
                    "the Open Database Licence (ODbL) v1.0, and its contents under the Database " +
                    "Contents Licence. The data is entered by volunteers, so check it against " +
                    "the label. Only the barcode or search words are sent; nothing about you " +
                    "or what you log.",
            )
            Section(
                "Barcode scanning",
                "Barcodes are read on this phone with Google ML Kit. Camera images are not " +
                    "stored or sent anywhere.",
            )
            Section(
                "Energy",
                "Energy is stored in kilojoules, as printed on Australian labels, and includes " +
                    "dietary fibre. Calories are calculated at 4.184 kJ each.",
            )
        }
    }
}

@Composable
private fun Section(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
