package io.github.dismasau.alchemy101.ui.more

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.BuildConfig
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.ui.common.EnergyUnitToggle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MoreViewModel @Inject constructor(private val settings: SettingsRepository) : ViewModel() {
    val unit: StateFlow<EnergyUnit> =
        settings.energyUnit.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnergyUnit.KCAL)

    fun setUnit(unit: EnergyUnit) {
        viewModelScope.launch { settings.setEnergyUnit(unit) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(onGoals: () -> Unit, onAbout: () -> Unit, viewModel: MoreViewModel = hiltViewModel()) {
    val unit by viewModel.unit.collectAsStateWithLifecycle()

    Scaffold(topBar = { TopAppBar(title = { Text("More") }) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            ListItem(
                headlineContent = { Text("Daily goals") },
                supportingContent = { Text("Calorie and protein targets") },
                trailingContent = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                modifier = Modifier.clickable(onClick = onGoals),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListItem(
                headlineContent = { Text("Energy unit") },
                supportingContent = {
                    EnergyUnitToggle(
                        selected = unit,
                        onSelect = viewModel::setUnit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ListItem(
                headlineContent = { Text("About") },
                supportingContent = { Text("Version ${BuildConfig.VERSION_NAME} · data sources") },
                trailingContent = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                modifier = Modifier.clickable(onClick = onAbout),
            )
        }
    }
}
