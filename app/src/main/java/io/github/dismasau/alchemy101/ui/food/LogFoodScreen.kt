package io.github.dismasau.alchemy101.ui.food

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.local.ServingEntity
import io.github.dismasau.alchemy101.data.repo.DiaryRepository
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.NutritionMath
import io.github.dismasau.alchemy101.ui.common.AmountField
import io.github.dismasau.alchemy101.ui.common.NutrientRow
import io.github.dismasau.alchemy101.ui.common.parseAmount
import io.github.dismasau.alchemy101.ui.common.trimmed
import io.github.dismasau.alchemy101.ui.common.whole
import io.github.dismasau.alchemy101.ui.common.weightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class LogUiState(
    val food: FoodEntity,
    val servings: List<ServingEntity>,
    val unit: EnergyUnit,
)

@HiltViewModel
class LogFoodViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val foods: FoodRepository,
    private val diary: DiaryRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val foodId: Long = checkNotNull(savedStateHandle["foodId"])
    private val date: LocalDate = LocalDate.parse(checkNotNull(savedStateHandle.get<String>("date")))
    val slot: MealSlot = MealSlot.valueOf(checkNotNull(savedStateHandle.get<String>("slot")))

    val state: StateFlow<LogUiState?> =
        combine(foods.observeFood(foodId), foods.observeServings(foodId), settings.energyUnit) { food, servings, unit ->
            food?.let { LogUiState(it, servings, unit) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null means weighing in grams/ml rather than using a named serving. */
    val servingId = MutableStateFlow<Long?>(null)
    val quantity = MutableStateFlow("100")

    init {
        // Default to the food's first named serving when it has one.
        viewModelScope.launch {
            foods.servings(foodId).firstOrNull()?.let { selectServing(it.id) }
        }
    }

    fun selectServing(id: Long?) {
        if (servingId.value == id) return
        servingId.value = id
        quantity.value = if (id == null) "100" else "1"
    }

    fun log(onDone: () -> Unit) {
        val current = state.value ?: return
        val amount = parseAmount(quantity.value)?.takeIf { it > 0 } ?: return
        val serving = current.servings.firstOrNull { it.id == servingId.value }
        viewModelScope.launch {
            diary.logFood(date, slot, current.food, serving, amount)
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogFoodScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onLogged: () -> Unit,
    viewModel: LogFoodViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val servingId by viewModel.servingId.collectAsStateWithLifecycle()
    val quantityText by viewModel.quantity.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add to ${viewModel.slot.label}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit food") }
                },
            )
        },
    ) { padding ->
        val current = state ?: return@Scaffold
        val food = current.food
        val unitLabel = weightUnit(food.isLiquid)
        val serving = current.servings.firstOrNull { it.id == servingId }
        val quantity = parseAmount(quantityText)?.takeIf { it > 0 }
        val grams = quantity?.let { NutritionMath.servingGrams(serving?.grams ?: 1.0, it) }

        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text(food.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                food.brand?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (food.source == FoodSource.OFF && !food.verified) {
                // Crowd-sourced numbers are sometimes wrong, so show them the way the
                // label prints them for a quick check before logging.
                Card(
                    onClick = onEdit,
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("From Open Food Facts: check it against the label", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Per 100 $unitLabel: ${food.energyKj.whole()} kJ · protein ${food.protein.trimmed()} g · " +
                                "carbs ${food.carbs.trimmed()} g · fat ${food.fat.trimmed()} g",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text("Tap to correct it.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                current.servings.forEach { option ->
                    FilterChip(
                        selected = servingId == option.id,
                        onClick = { viewModel.selectServing(option.id) },
                        label = { Text("${option.label} (${option.grams.trimmed()} $unitLabel)") },
                    )
                }
                FilterChip(
                    selected = serving == null,
                    onClick = { viewModel.selectServing(null) },
                    label = { Text(if (food.isLiquid) "Millilitres" else "Grams") },
                )
            }

            AmountField(
                value = quantityText,
                onValueChange = { viewModel.quantity.value = it },
                label = if (serving == null) "Amount" else "Number of servings",
                suffix = serving?.label ?: unitLabel,
                isError = quantity == null,
                modifier = Modifier.fillMaxWidth(),
            )

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (grams == null) "Enter an amount" else "In ${grams.trimmed()} $unitLabel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NutrientRow(NutritionMath.forGrams(food.per100(), grams ?: 0.0), current.unit)
                }
            }

            Button(
                onClick = { viewModel.log(onLogged) },
                enabled = quantity != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text("Add to ${viewModel.slot.label}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
