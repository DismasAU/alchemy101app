package io.github.dismasau.alchemy101.ui.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import io.github.dismasau.alchemy101.data.local.GoalEntity
import io.github.dismasau.alchemy101.data.repo.GoalRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.ui.common.AmountField
import io.github.dismasau.alchemy101.ui.common.energyText
import io.github.dismasau.alchemy101.ui.common.parseAmount
import io.github.dismasau.alchemy101.ui.common.trimmed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class GoalForm(
    val unit: EnergyUnit = EnergyUnit.KCAL,
    val energy: String = "",
    val protein: String = "",
    val carbs: String = "",
    val fat: String = "",
) {
    val energyValue get() = parseAmount(energy)?.takeIf { it > 0 }
    val proteinValue get() = parseAmount(protein)
    val valid
        get() = energyValue != null && proteinValue != null &&
            (carbs.isBlank() || parseAmount(carbs) != null) &&
            (fat.isBlank() || parseAmount(fat) != null)
}

@HiltViewModel
class GoalsViewModel @Inject constructor(
    private val goals: GoalRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _form = MutableStateFlow(GoalForm())
    val form: StateFlow<GoalForm> = _form

    init {
        viewModelScope.launch {
            val unit = settings.energyUnit.first()
            val goal = goals.latest()
            _form.value = GoalForm(
                unit = unit,
                energy = goal?.let { Math.round(unit.fromKj(it.energyKj)).toString() }.orEmpty(),
                protein = goal?.proteinG?.trimmed().orEmpty(),
                carbs = goal?.carbsG?.trimmed().orEmpty(),
                fat = goal?.fatG?.trimmed().orEmpty(),
            )
        }
    }

    fun edit(change: (GoalForm) -> GoalForm) = _form.update(change)

    /** New targets apply from today; earlier days keep the targets they had. */
    fun save(onDone: () -> Unit) {
        val form = _form.value
        if (!form.valid) return
        viewModelScope.launch {
            goals.save(
                GoalEntity(
                    effectiveFrom = LocalDate.now(),
                    energyKj = form.unit.toKj(form.energyValue!!),
                    proteinG = form.proteinValue!!,
                    carbsG = parseAmount(form.carbs),
                    fatG = parseAmount(form.fat),
                ),
            )
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsScreen(onBack: () -> Unit, viewModel: GoalsViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val other = if (form.unit == EnergyUnit.KJ) EnergyUnit.KCAL else EnergyUnit.KJ

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Daily goals") },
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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AmountField(
                value = form.energy,
                onValueChange = { text -> viewModel.edit { it.copy(energy = text) } },
                label = "Energy",
                suffix = form.unit.label,
                modifier = Modifier.fillMaxWidth(),
            )
            form.energyValue?.let { value ->
                Text(
                    "That is ${energyText(form.unit.toKj(value), other)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AmountField(
                value = form.protein,
                onValueChange = { text -> viewModel.edit { it.copy(protein = text) } },
                label = "Protein",
                suffix = "g",
                modifier = Modifier.fillMaxWidth(),
            )
            AmountField(
                value = form.carbs,
                onValueChange = { text -> viewModel.edit { it.copy(carbs = text) } },
                label = "Carbs (optional)",
                suffix = "g",
                modifier = Modifier.fillMaxWidth(),
            )
            AmountField(
                value = form.fat,
                onValueChange = { text -> viewModel.edit { it.copy(fat = text) } },
                label = "Fat (optional)",
                suffix = "g",
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "New targets apply from today. Earlier days keep the targets they had.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { viewModel.save(onBack) },
                enabled = form.valid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text("Save goals", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
