package io.github.dismasau.alchemy101.ui.recipe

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.local.RecipeEntity
import io.github.dismasau.alchemy101.data.local.RecipeIngredientEntity
import io.github.dismasau.alchemy101.data.local.ServingEntity
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.data.repo.RecipeRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.Nutrients
import io.github.dismasau.alchemy101.domain.NutritionMath
import io.github.dismasau.alchemy101.domain.sum
import io.github.dismasau.alchemy101.ui.Routes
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

data class IngredientDraft(
    /** Stable within one editing session; not a database id. */
    val key: Long,
    val food: FoodEntity,
    val serving: ServingEntity?,
    val quantity: Double,
) {
    val grams: Double get() = NutritionMath.servingGrams(serving?.grams ?: 1.0, quantity)
    val nutrients: Nutrients get() = NutritionMath.forGrams(food.per100(), grams)
}

data class RecipeForm(
    val name: String = "",
    val servings: String = "1",
    val cookedWeight: String = "",
    val notes: String = "",
    val sourceUrl: String = "",
    val ingredients: List<IngredientDraft> = emptyList(),
) {
    val servingsYield: Double? get() = parseAmount(servings)?.takeIf { it > 0 }
    val cookedWeightGrams: Double? get() = parseAmount(cookedWeight)?.takeIf { it > 0 }
    val cookedWeightOk: Boolean get() = cookedWeight.isBlank() || cookedWeightGrams != null
    val total: Nutrients get() = ingredients.map { it.nutrients }.sum()
    val isValid: Boolean
        get() = name.isNotBlank() && servingsYield != null && cookedWeightOk && ingredients.isNotEmpty()
}

/** The amount picker, open for a new ingredient or for [editing] an existing one. */
data class IngredientPrompt(val food: FoodEntity, val servings: List<ServingEntity>, val editing: IngredientDraft?)

@HiltViewModel
class RecipeEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val recipes: RecipeRepository,
    private val foods: FoodRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val recipeId: Long = savedStateHandle["recipeId"] ?: Routes.NEW_RECIPE
    val isNew = recipeId == Routes.NEW_RECIPE
    private var existing: RecipeEntity? = null
    private var nextKey = 0L

    private val _form = MutableStateFlow(RecipeForm())
    val form: StateFlow<RecipeForm> = _form

    private val _prompt = MutableStateFlow<IngredientPrompt?>(null)
    val prompt: StateFlow<IngredientPrompt?> = _prompt

    /** True once anything has been changed, so Back can ask before discarding it. */
    private val _dirty = MutableStateFlow(false)
    val dirty: StateFlow<Boolean> = _dirty

    /** Set when the recipe has been saved or deleted; the screen then closes itself. */
    private val _closed = MutableStateFlow<Closed?>(null)
    val closed: StateFlow<Closed?> = _closed

    enum class Closed { SAVED, DELETED }

    val unit: StateFlow<EnergyUnit> =
        settings.energyUnit.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnergyUnit.KCAL)

    init {
        if (!isNew) {
            viewModelScope.launch {
                val recipe = recipes.recipe(recipeId) ?: return@launch
                existing = recipe
                val ingredients = recipes.ingredients(recipeId).map { detail ->
                    val serving = detail.ingredient.servingId
                        ?.let { id -> foods.servings(detail.food.id).firstOrNull { it.id == id } }
                    IngredientDraft(
                        key = nextKey++,
                        food = detail.food,
                        serving = serving,
                        // Without its serving, the ingredient falls back to its stored weight.
                        quantity = if (serving != null) detail.ingredient.quantity else detail.ingredient.grams,
                    )
                }
                _form.value = RecipeForm(
                    name = recipe.name,
                    servings = recipe.servingsYield.trimmed(),
                    cookedWeight = recipe.cookedWeightGrams?.trimmed().orEmpty(),
                    notes = recipe.notes.orEmpty(),
                    sourceUrl = recipe.sourceUrl.orEmpty(),
                    ingredients = ingredients,
                )
            }
        }
    }

    fun edit(change: (RecipeForm) -> RecipeForm) {
        _form.update(change)
        _dirty.value = true
    }

    /** A food came back from the picker: ask how much of it goes in. */
    fun onPicked(foodId: Long) {
        viewModelScope.launch {
            val food = foods.food(foodId) ?: return@launch
            _prompt.value = IngredientPrompt(food, foods.servings(foodId), editing = null)
        }
    }

    fun editIngredient(draft: IngredientDraft) {
        viewModelScope.launch {
            _prompt.value = IngredientPrompt(draft.food, foods.servings(draft.food.id), editing = draft)
        }
    }

    fun dismissPrompt() {
        _prompt.value = null
    }

    fun confirmPrompt(serving: ServingEntity?, quantity: Double) {
        val current = _prompt.value ?: return
        edit { form ->
            val editing = current.editing
            form.copy(
                ingredients = if (editing == null) {
                    form.ingredients + IngredientDraft(nextKey++, current.food, serving, quantity)
                } else {
                    form.ingredients.map {
                        if (it.key == editing.key) it.copy(serving = serving, quantity = quantity) else it
                    }
                },
            )
        }
        _prompt.value = null
    }

    fun removePrompted() {
        val editing = _prompt.value?.editing ?: return
        edit { form -> form.copy(ingredients = form.ingredients.filterNot { it.key == editing.key }) }
        _prompt.value = null
    }

    fun save() {
        val form = _form.value
        val servingsYield = form.servingsYield ?: return
        if (!form.isValid) return
        viewModelScope.launch {
            recipes.save(
                RecipeEntity(
                    id = existing?.id ?: 0,
                    name = form.name.trim(),
                    servingsYield = servingsYield,
                    cookedWeightGrams = form.cookedWeightGrams,
                    sourceUrl = form.sourceUrl.trim().ifBlank { null },
                    notes = form.notes.trim().ifBlank { null },
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                ),
                form.ingredients.map {
                    RecipeIngredientEntity(
                        recipeId = 0,
                        foodId = it.food.id,
                        servingId = it.serving?.id,
                        quantity = it.quantity,
                        grams = it.grams,
                    )
                },
            )
            _closed.value = Closed.SAVED
        }
    }

    fun delete() {
        val recipe = existing ?: return
        viewModelScope.launch {
            recipes.archive(recipe.id)
            _closed.value = Closed.DELETED
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditScreen(
    /** A food chosen in the picker, waiting for its amount. */
    pickedFoodId: Long?,
    onPickedHandled: () -> Unit,
    onAddIngredient: () -> Unit,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: RecipeEditViewModel = hiltViewModel(),
) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    val unit by viewModel.unit.collectAsStateWithLifecycle()
    val dirty by viewModel.dirty.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val textOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)

    LaunchedEffect(pickedFoodId) {
        pickedFoodId?.let {
            viewModel.onPicked(it)
            onPickedHandled()
        }
    }
    val currentOnSaved by rememberUpdatedState(onSaved)
    val currentOnDeleted by rememberUpdatedState(onDeleted)
    LaunchedEffect(closed) {
        when (closed) {
            RecipeEditViewModel.Closed.SAVED -> currentOnSaved()
            RecipeEditViewModel.Closed.DELETED -> currentOnDeleted()
            null -> Unit
        }
    }
    BackHandler(enabled = dirty && closed == null) { confirmDiscard = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (viewModel.isNew) "New recipe" else "Edit recipe") },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirmDiscard = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!viewModel.isNew) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete recipe")
                        }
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
            OutlinedTextField(
                value = form.name,
                onValueChange = { text -> viewModel.edit { it.copy(name = text) } },
                label = { Text("Recipe name") },
                singleLine = true,
                keyboardOptions = textOptions,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(
                    value = form.servings,
                    onValueChange = { text -> viewModel.edit { it.copy(servings = text) } },
                    label = "Makes",
                    suffix = "servings",
                    isError = form.servingsYield == null,
                    modifier = Modifier.weight(1f),
                )
                AmountField(
                    value = form.cookedWeight,
                    onValueChange = { text -> viewModel.edit { it.copy(cookedWeight = text) } },
                    label = "Cooked weight",
                    suffix = "g",
                    isError = !form.cookedWeightOk,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                "Cooked weight is optional. Weigh the finished dish to log it by grams as well as by serving.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column {
                    Text(
                        "Ingredients",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                    )
                    form.ingredients.forEach { ingredient ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.editIngredient(ingredient) }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ingredient.food.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    amountText(
                                        ingredient.serving?.label,
                                        ingredient.quantity,
                                        ingredient.grams,
                                        ingredient.food.isLiquid,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                energyText(ingredient.nutrients.energyKj, unit),
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TextButton(
                        onClick = onAddIngredient,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Add ingredient", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            if (form.ingredients.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val servingsYield = form.servingsYield
                        Text(
                            if (servingsYield == null) "Whole recipe" else "Per serving",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        NutrientRow(
                            if (servingsYield == null) form.total else NutritionMath.recipePerServing(form.total, servingsYield),
                            unit,
                        )
                        if (servingsYield != null) {
                            val weight = form.cookedWeightGrams?.let { " · ${(it / servingsYield).trimmed()} g each" }.orEmpty()
                            Text(
                                "Whole recipe: ${energyText(form.total.energyKj, unit)} · " +
                                    "protein ${form.total.protein.trimmed()} g$weight",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = form.notes,
                onValueChange = { text -> viewModel.edit { it.copy(notes = text) } },
                label = { Text("Notes (optional)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.sourceUrl,
                onValueChange = { text -> viewModel.edit { it.copy(sourceUrl = text) } },
                label = { Text("Link to the recipe (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = viewModel::save,
                enabled = form.isValid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text("Save recipe", style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    prompt?.let { current ->
        PortionDialog(
            food = current.food,
            servings = current.servings,
            unit = unit,
            confirmLabel = if (current.editing == null) "Add" else "Save",
            onConfirm = viewModel::confirmPrompt,
            onDismiss = viewModel::dismissPrompt,
            initialQuantity = current.editing?.quantity,
            initialServingId = current.editing?.serving?.id,
            onRemove = current.editing?.let { { viewModel.removePrompted() } },
        )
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
            title = { Text("Delete this recipe?") },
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
