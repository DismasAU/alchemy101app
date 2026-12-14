package io.github.dismasau.alchemy101.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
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
                "Energy",
                "Energy is stored in kilojoules, as printed on Australian labels, and includes " +
                    "dietary fibre. Calories are calculated at 4.184 kJ each.",
            )
        }
    }
}

@Composable
private fun Section(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
