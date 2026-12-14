package io.github.dismasau.alchemy101.ui.meal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.local.SavedMealEntity
import io.github.dismasau.alchemy101.data.local.SavedMealItemEntity
import io.github.dismasau.alchemy101.data.local.ServingEntity
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.data.repo.Portion
import io.github.dismasau.alchemy101.data.repo.SavedMealRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.Nutrients
import io.github.dismasau.alchemy101.domain.sum
import io.github.dismasau.alchemy101.ui.common.AmountField
import io.github.dismasau.alchemy101.ui.common.DiscardDialog
import io.github.dismasau.alchemy101.ui.common.NutrientRow
import io.github.dismasau.alchemy101.ui.common.PortionDialog
import io.github.dismasau.alchemy101.ui.common.amountText
import io.github.dismasau.alchemy101.ui.common.energyText
import io.github.dismasau.alchemy101.ui.common.parseAmount
import io.github.dismasau.alchemy101.ui.common.trimmed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MealLine(
    /** Stable within one editing session; not a database id. */
    val key: Long,
    val item: SavedMealItemEntity,
    /** Null when the food or recipe behind the item is gone. */
    val portion: Portion?,
)

data class MealForm(val name: String = "", val lines: List<MealLine> = emptyList()) {
    val total: Nutrients get() = lines.mapNotNull { it.portion?.nutrients }.sum()
    val isValid: Boolean get() = name.isNotBlank() && lines.isNotEmpty()
}

sealed interface MealPrompt {
    /** Amount of a food: a new line when [editing] is null. */
    data class Food(val food: FoodEntity, val servings: List<ServingEntity>, val editing: MealLine?) : MealPrompt

    /** Recipes keep their unit (servings or grams); only the number changes. */
    data class Recipe(val line: MealLine) : MealPrompt
}

@HiltViewModel
class MealEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val meals: SavedMealRepository,
    private val foods: FoodRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val mealId: Long = checkNotNull(savedStateHandle["mealId"])
    private var existing: SavedMealEntity? = null
    private var nextKey = 0L

    private val _form = MutableStateFlow<MealForm?>(null)
    val form: StateFlow<MealForm?> = _form

    private val _prompt = MutableStateFlow<MealPrompt?>(null)
    val prompt: StateFlow<MealPrompt?> = _prompt

    private val _dirty = MutableStateFlow(false)
    val dirty: StateFlow<Boolean> = _dirty

    /** Set when the meal has been saved or deleted; the screen then closes itself. */
    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed

    val unit: StateFlow<EnergyUnit> =
        settings.energyUnit.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnergyUnit.KCAL)

    init {
        viewModelScope.launch {
            val meal = meals.meal(mealId) ?: return@launch
            existing = meal
            _form.value = MealForm(meal.name, meals.lines(mealId).map { MealLine(nextKey++, it.item, it.portion) })
        }
    }

    private fun edit(change: (MealForm) -> MealForm) {
        _form.update { it?.let(change) }
        _dirty.value = true
    }

    fun setName(name: String) = edit { it.copy(name = name) }

    fun onPicked(foodId: Long) {
        viewModelScope.launch {
            val food = foods.food(foodId) ?: return@launch
            _prompt.value = MealPrompt.Food(food, foods.servings(foodId), editing = null)
        }
    }

    fun open(line: MealLine) {
        val foodId = line.item.foodId
        if (foodId == null || line.portion == null) {
            _prompt.value = MealPrompt.Recipe(line)
            return
        }
        viewModelScope.launch {
            val food = foods.food(foodId) ?: return@launch
            _prompt.value = MealPrompt.Food(food, foods.servings(foodId), editing = line)
        }
    }

    fun dismissPrompt() {
        _prompt.value = null
    }

    fun confirmFood(serving: ServingEntity?, quantity: Double) {
        val current = _prompt.value as? MealPrompt.Food ?: return
        val portion = Portion.ofFood(current.food, serving, quantity)
        val item = SavedMealRepository.itemFor(portion)
        edit { form ->
            form.copy(
                lines = if (current.editing == null) {
                    form.lines + MealLine(nextKey++, item, portion)
                } else {
                    form.lines.map { if (it.key == current.editing.key) it.copy(item = item, portion = portion) else it }
                },
            )
        }
        _prompt.value = null
    }

    fun confirmRecipe(quantity: Double) {
        val current = _prompt.value as? MealPrompt.Recipe ?: return
        _prompt.value = null
        viewModelScope.launch {
            val old = current.line.item
            val item = old.copy(quantity = quantity, grams = old.grams?.let { quantity })
            val portion = meals.portion(item)
            edit { form ->
                form.copy(lines = form.lines.map { if (it.key == current.line.key) it.copy(item = item, portion = portion) else it })
            }
        }
    }

    fun removePrompted() {
        val key = when (val current = _prompt.value) {
            is MealPrompt.Food -> current.editing?.key
            is MealPrompt.Recipe -> current.line.key
            null -> null
        } ?: return
        edit { form -> form.copy(lines = form.lines.filterNot { it.key == key }) }
        _prompt.value = null
    }

    fun save() {
        val form = _form.value?.takeIf { it.isValid } ?: return
        val meal = existing ?: return
        viewModelScope.launch {
            meals.save(meal.copy(name = form.name.trim()), form.lines.map { it.item })
            _closed.value = true
        }
    }

    fun delete() {
        val meal = existing ?: return
        viewModelScope.launch {
            meals.delete(meal.id)
            _closed.value = true
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealEditScreen(
    /** A food chosen in the picker, waiting for its amount. */
    pickedFoodId: Long?,
    onPickedHandled: () -> Unit,
    onAddFood: () -> Unit,
    onBack: () -> Unit,
    viewModel: MealEditViewModel = hiltViewModel(),
) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    val unit by viewModel.unit.collectAsStateWithLifecycle()
    val dirty by viewModel.dirty.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(pickedFoodId) {
        pickedFoodId?.let {
            viewModel.onPicked(it)
            onPickedHandled()
        }
    }
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(closed) { if (closed) currentOnBack() }
    BackHandler(enabled = dirty && !closed) { confirmDiscard = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit meal") },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirmDiscard = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete meal")
                    }
                },
            )
        },
    ) { padding ->
        val current = form ?: return@Scaffold
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = current.name,
                onValueChange = viewModel::setName,
                label = { Text("Meal name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column {
                    current.lines.forEachIndexed { index, line ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val portion = line.portion
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.open(line) }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(portion?.name ?: "No longer available", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (portion == null) {
                                        "Tap to remove it."
                                    } else {
                                        amountText(portion.servingLabel, portion.quantity, portion.grams, portion.isLiquid)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (portion != null) {
                                Text(energyText(portion.nutrients.energyKj, unit), modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                    if (current.lines.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TextButton(
                        onClick = onAddFood,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Add a food", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Whole meal",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NutrientRow(current.total, unit)
                }
            }

            Button(
                onClick = viewModel::save,
                enabled = current.isValid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text("Save meal", style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    when (val current = prompt) {
        is MealPrompt.Food -> PortionDialog(
            food = current.food,
            servings = current.servings,
            unit = unit,
            confirmLabel = if (current.editing == null) "Add" else "Save",
            onConfirm = viewModel::confirmFood,
            onDismiss = viewModel::dismissPrompt,
            // From the worked-out portion: it is in grams if the item's serving has gone.
            initialQuantity = current.editing?.portion?.quantity,
            initialServingId = current.editing?.portion?.servingId,
            onRemove = current.editing?.let { { viewModel.removePrompted() } },
        )
        is MealPrompt.Recipe -> RecipeAmountDialog(
            line = current.line,
            onConfirm = viewModel::confirmRecipe,
            onRemove = viewModel::removePrompted,
            onDismiss = viewModel::dismissPrompt,
        )
        null -> Unit
    }
    if (confirmDiscard) {
        DiscardDialog(
            onDiscard = {
                confirmDiscard = false
                onBack()
            },
            onKeep = { confirmDiscard = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this meal?") },
            text = { Text("What you have already logged stays in the diary.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RecipeAmountDialog(
    line: MealLine,
    onConfirm: (Double) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val byWeight = line.item.grams != null
    var text by remember(line.key) { mutableStateOf(line.item.quantity.trimmed()) }
    val quantity = parseAmount(text)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(line.portion?.name ?: "No longer available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (line.portion != null) {
                    AmountField(
                        value = text,
                        onValueChange = { text = it },
                        label = if (byWeight) "Amount" else "Number of servings",
                        suffix = if (byWeight) "g" else "servings",
                        isError = quantity == null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (line.portion != null) {
                TextButton(onClick = { quantity?.let(onConfirm) }, enabled = quantity != null) { Text("Save") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
