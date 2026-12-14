package io.github.dismasau.alchemy101.ui.recipe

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.local.RecipeSummary
import io.github.dismasau.alchemy101.data.repo.DiaryRepository
import io.github.dismasau.alchemy101.data.repo.Portion
import io.github.dismasau.alchemy101.data.repo.RecipeRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.Nutrients
import io.github.dismasau.alchemy101.ui.common.AmountField
import io.github.dismasau.alchemy101.ui.common.NutrientRow
import io.github.dismasau.alchemy101.ui.common.parseAmount
import io.github.dismasau.alchemy101.ui.common.trimmed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class LogRecipeUiState(val summary: RecipeSummary, val unit: EnergyUnit)

@HiltViewModel
class LogRecipeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    recipes: RecipeRepository,
    private val diary: DiaryRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val recipeId: Long = checkNotNull(savedStateHandle["recipeId"])
    private val date: LocalDate = LocalDate.parse(checkNotNull(savedStateHandle.get<String>("date")))
    val slot: MealSlot = MealSlot.valueOf(checkNotNull(savedStateHandle.get<String>("slot")))

    val state: StateFlow<LogRecipeUiState?> =
        combine(recipes.observe(recipeId), settings.energyUnit) { summary, unit ->
            summary?.let { LogRecipeUiState(it, unit) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Servings by default; grams of the finished dish when the recipe has a cooked weight. */
    val byWeight = MutableStateFlow(false)
    val quantity = MutableStateFlow("1")

    private val _logged = MutableStateFlow(false)
    val logged: StateFlow<Boolean> = _logged

    fun setByWeight(value: Boolean) {
        if (byWeight.value == value) return
        byWeight.value = value
        quantity.value = if (value) "100" else "1"
    }

    fun log() {
        val amount = parseAmount(quantity.value)?.takeIf { it > 0 } ?: return
        viewModelScope.launch {
            if (diary.logRecipe(date, slot, recipeId, byWeight.value, amount) != null) _logged.value = true
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogRecipeScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onLogged: () -> Unit,
    viewModel: LogRecipeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val byWeightChosen by viewModel.byWeight.collectAsStateWithLifecycle()
    val quantityText by viewModel.quantity.collectAsStateWithLifecycle()
    val logged by viewModel.logged.collectAsStateWithLifecycle()
    val currentOnLogged by rememberUpdatedState(onLogged)
    LaunchedEffect(logged) { if (logged) currentOnLogged() }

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
                    IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit recipe") }
                },
            )
        },
    ) { padding ->
        val current = state ?: return@Scaffold
        val summary = current.summary
        val recipe = summary.recipe
        val canWeigh = recipe.cookedWeightGrams != null
        val byWeight = byWeightChosen && canWeigh
        val quantity = parseAmount(quantityText)?.takeIf { it > 0 }
        val portion = quantity?.let { Portion.ofRecipe(summary, byWeight, it) }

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
                Text(recipe.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val each = summary.servingGrams()?.let { " · ${it.trimmed()} g each" }.orEmpty()
                Text(
                    "Recipe · makes ${recipe.servingsYield.trimmed()} servings$each",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (canWeigh) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !byWeight,
                        onClick = { viewModel.setByWeight(false) },
                        label = { Text("Servings") },
                    )
                    FilterChip(
                        selected = byWeight,
                        onClick = { viewModel.setByWeight(true) },
                        label = { Text("Grams") },
                    )
                }
            }

            AmountField(
                value = quantityText,
                onValueChange = { viewModel.quantity.value = it },
                label = if (byWeight) "Amount" else "Number of servings",
                suffix = if (byWeight) "g" else "servings",
                isError = quantity == null,
                modifier = Modifier.fillMaxWidth(),
            )

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            portion == null -> "Enter an amount"
                            byWeight -> "In ${portion.quantity.trimmed()} g"
                            else -> "In ${portion.quantity.trimmed()} ${if (portion.quantity == 1.0) "serving" else "servings"}" +
                                portion.grams?.let { " (${it.trimmed()} g)" }.orEmpty()
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NutrientRow(portion?.nutrients ?: Nutrients.ZERO, current.unit)
                }
            }

            recipe.notes?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Button(
                onClick = viewModel::log,
                enabled = portion != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text("Add to ${viewModel.slot.label}", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
