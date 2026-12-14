package io.github.dismasau.alchemy101.ui.food

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.local.ServingEntity
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.Barcode
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.ui.Routes
import io.github.dismasau.alchemy101.ui.common.AmountField
import io.github.dismasau.alchemy101.ui.common.EnergyUnitToggle
import io.github.dismasau.alchemy101.ui.common.parseAmount
import io.github.dismasau.alchemy101.ui.common.trimmed
import io.github.dismasau.alchemy101.ui.common.weightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FoodForm(
    val name: String = "",
    val brand: String = "",
    val barcode: String = "",
    val isLiquid: Boolean = false,
    val energy: String = "",
    val energyUnit: EnergyUnit = EnergyUnit.KJ,
    val protein: String = "",
    val carbs: String = "",
    val fat: String = "",
    val fibre: String = "",
    val sugar: String = "",
    val sodium: String = "",
    val servingLabel: String = "",
    val servingGrams: String = "",
) {
    /** Blank optional fields are fine; anything typed must be a valid number. */
    private fun optionalOk(text: String) = text.isBlank() || parseAmount(text) != null

    val energyOk get() = parseAmount(energy) != null
    val servingOk
        get() = (servingLabel.isBlank() && servingGrams.isBlank()) ||
            (servingLabel.isNotBlank() && (parseAmount(servingGrams) ?: 0.0) > 0)
    val valid
        get() = name.isNotBlank() && energyOk && servingOk &&
            listOf(protein, carbs, fat, fibre, sugar, sodium).all(::optionalOk)
}

@HiltViewModel
class FoodEditViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val foods: FoodRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val foodId: Long = savedStateHandle["foodId"] ?: Routes.NEW_FOOD
    val isNew = foodId == Routes.NEW_FOOD

    private val _form = MutableStateFlow(FoodForm())
    val form: StateFlow<FoodForm> = _form

    val servings: StateFlow<List<ServingEntity>> =
        (if (isNew) flowOf(emptyList()) else foods.observeServings(foodId))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var original: FoodEntity? = null

    init {
        viewModelScope.launch {
            // Labels here are in kJ, but open the form in whichever unit is being displayed.
            val unit = settings.energyUnit.first()
            val food = if (isNew) null else foods.food(foodId)
            original = food
            _form.value = if (food == null) {
                // After a scan that found nothing, the barcode (and any name Open Food
                // Facts had) arrives with the route.
                FoodForm(
                    name = savedStateHandle.get<String>("name").orEmpty(),
                    brand = savedStateHandle.get<String>("brand").orEmpty(),
                    barcode = savedStateHandle.get<String>("barcode").orEmpty(),
                    energyUnit = unit,
                )
            } else {
                FoodForm(
                    name = food.name,
                    brand = food.brand.orEmpty(),
                    barcode = food.barcode.orEmpty(),
                    isLiquid = food.isLiquid,
                    energy = unit.fromKj(food.energyKj).trimmed(),
                    energyUnit = unit,
                    protein = food.protein.trimmed(),
                    carbs = food.carbs.trimmed(),
                    fat = food.fat.trimmed(),
                    fibre = food.fibre?.trimmed().orEmpty(),
                    sugar = food.sugar?.trimmed().orEmpty(),
                    sodium = food.sodiumMg?.trimmed().orEmpty(),
                )
            }
        }
    }

    fun edit(change: (FoodForm) -> FoodForm) = _form.update(change)

    /** Switching unit converts what is already typed, so nothing needs re-entering. */
    fun setEnergyUnit(unit: EnergyUnit) = _form.update { form ->
        if (form.energyUnit == unit) return@update form
        val converted = parseAmount(form.energy)?.let { unit.fromKj(form.energyUnit.toKj(it)).trimmed() }
        form.copy(energyUnit = unit, energy = converted ?: form.energy)
    }

    fun deleteServing(id: Long) {
        viewModelScope.launch { foods.deleteServing(id) }
    }

    fun save(onCreated: (Long) -> Unit, onUpdated: () -> Unit) {
        val form = _form.value
        if (!form.valid) return
        val now = System.currentTimeMillis()
        val base = original ?: FoodEntity(
            name = "",
            source = FoodSource.CUSTOM,
            energyKj = 0.0,
            protein = 0.0,
            carbs = 0.0,
            fat = 0.0,
            createdAt = now,
        )
        val food = base.copy(
            name = form.name.trim(),
            brand = form.brand.trim().ifBlank { null },
            barcode = form.barcode.trim().let { Barcode.normalise(it) ?: it }.ifBlank { null },
            isLiquid = form.isLiquid,
            // Entered or checked by hand, so it counts as verified.
            verified = true,
            energyKj = form.energyUnit.toKj(parseAmount(form.energy) ?: 0.0),
            protein = parseAmount(form.protein) ?: 0.0,
            carbs = parseAmount(form.carbs) ?: 0.0,
            fat = parseAmount(form.fat) ?: 0.0,
            fibre = parseAmount(form.fibre),
            sugar = parseAmount(form.sugar),
            sodiumMg = parseAmount(form.sodium),
        )
        val servingGrams = parseAmount(form.servingGrams)
        val newServing = if (form.servingLabel.isNotBlank() && servingGrams != null) {
            ServingEntity(foodId = food.id, label = form.servingLabel.trim(), grams = servingGrams)
        } else {
            null
        }
        viewModelScope.launch {
            if (isNew) {
                onCreated(foods.create(food, listOfNotNull(newServing)))
            } else {
                foods.update(food)
                newServing?.let { foods.addServing(food.id, it.label, it.grams) }
                onUpdated()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodEditScreen(
    onBack: () -> Unit,
    onCreated: (Long) -> Unit,
    viewModel: FoodEditViewModel = hiltViewModel(),
) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val servings by viewModel.servings.collectAsStateWithLifecycle()
    val per = "per 100 ${weightUnit(form.isLiquid)}"
    val textOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (viewModel.isNew) "New food" else "Edit food") },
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
            OutlinedTextField(
                value = form.name,
                onValueChange = { text -> viewModel.edit { it.copy(name = text) } },
                label = { Text("Name") },
                singleLine = true,
                keyboardOptions = textOptions,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.brand,
                onValueChange = { text -> viewModel.edit { it.copy(brand = text) } },
                label = { Text("Brand (optional)") },
                singleLine = true,
                keyboardOptions = textOptions,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.barcode,
                onValueChange = { text -> viewModel.edit { it.copy(barcode = text.filter(Char::isDigit).take(13)) } },
                label = { Text("Barcode (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Liquid (label is per 100 ml)", modifier = Modifier.weight(1f))
                Switch(checked = form.isLiquid, onCheckedChange = { on -> viewModel.edit { it.copy(isLiquid = on) } })
            }

            Text("Nutrition $per", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(
                    value = form.energy,
                    onValueChange = { text -> viewModel.edit { it.copy(energy = text) } },
                    label = "Energy",
                    suffix = form.energyUnit.label,
                    isError = form.energy.isNotBlank() && !form.energyOk,
                    modifier = Modifier.weight(1f),
                )
                EnergyUnitToggle(form.energyUnit, viewModel::setEnergyUnit)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(form.protein, { text -> viewModel.edit { it.copy(protein = text) } }, "Protein", Modifier.weight(1f), "g")
                AmountField(form.fat, { text -> viewModel.edit { it.copy(fat = text) } }, "Fat", Modifier.weight(1f), "g")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(form.carbs, { text -> viewModel.edit { it.copy(carbs = text) } }, "Carbs", Modifier.weight(1f), "g")
                AmountField(form.sugar, { text -> viewModel.edit { it.copy(sugar = text) } }, "Sugars", Modifier.weight(1f), "g")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(form.fibre, { text -> viewModel.edit { it.copy(fibre = text) } }, "Fibre", Modifier.weight(1f), "g")
                AmountField(form.sodium, { text -> viewModel.edit { it.copy(sodium = text) } }, "Sodium", Modifier.weight(1f), "mg")
            }

            Text("Servings", style = MaterialTheme.typography.titleMedium)
            servings.forEach { serving ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${serving.label} · ${serving.grams.trimmed()} ${weightUnit(form.isLiquid)}",
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.deleteServing(serving.id) }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove ${serving.label}")
                    }
                }
            }
            Text(
                "Optional. Add a serving from the label, such as \"1 slice\" weighing 38 g.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = form.servingLabel,
                    onValueChange = { text -> viewModel.edit { it.copy(servingLabel = text) } },
                    label = { Text("Serving name") },
                    singleLine = true,
                    isError = !form.servingOk,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1.4f),
                )
                AmountField(
                    value = form.servingGrams,
                    onValueChange = { text -> viewModel.edit { it.copy(servingGrams = text) } },
                    label = "Weight",
                    suffix = weightUnit(form.isLiquid),
                    isError = !form.servingOk,
                    modifier = Modifier.weight(1f),
                )
            }

            Button(
                onClick = { viewModel.save(onCreated = onCreated, onUpdated = onBack) },
                enabled = form.valid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Text("Save", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
