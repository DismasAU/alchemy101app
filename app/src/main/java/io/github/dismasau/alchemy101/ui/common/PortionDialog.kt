package io.github.dismasau.alchemy101.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.local.ServingEntity
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.NutritionMath

/**
 * Picks an amount of [food]: one of its servings, or a weight. Used wherever a food joins
 * a recipe or a saved meal.
 */
@Composable
fun PortionDialog(
    food: FoodEntity,
    servings: List<ServingEntity>,
    unit: EnergyUnit,
    confirmLabel: String,
    onConfirm: (serving: ServingEntity?, quantity: Double) -> Unit,
    onDismiss: () -> Unit,
    /** The amount being edited; null when adding, which starts from the first serving. */
    initialQuantity: Double? = null,
    initialServingId: Long? = null,
    onRemove: (() -> Unit)? = null,
) {
    val startServing = if (initialQuantity == null) servings.firstOrNull()?.id else initialServingId
    var servingId by remember(food.id) { mutableStateOf(startServing) }
    var text by remember(food.id) {
        mutableStateOf(initialQuantity?.trimmed() ?: if (startServing == null) "100" else "1")
    }
    val serving = servings.firstOrNull { it.id == servingId }
    val quantity = parseAmount(text)?.takeIf { it > 0 }
    val unitLabel = weightUnit(food.isLiquid)
    val grams = quantity?.let { NutritionMath.servingGrams(serving?.grams ?: 1.0, it) }

    fun select(id: Long?) {
        if (servingId == id) return
        servingId = id
        text = if (id == null) "100" else "1"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(food.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    servings.forEach { option ->
                        FilterChip(
                            selected = servingId == option.id,
                            onClick = { select(option.id) },
                            label = { Text("${option.label} (${option.grams.trimmed()} $unitLabel)") },
                        )
                    }
                    FilterChip(
                        selected = serving == null,
                        onClick = { select(null) },
                        label = { Text(if (food.isLiquid) "Millilitres" else "Grams") },
                    )
                }
                AmountField(
                    value = text,
                    onValueChange = { text = it },
                    label = if (serving == null) "Amount" else "Number of servings",
                    suffix = serving?.label ?: unitLabel,
                    isError = quantity == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (grams != null) {
                    val nutrients = NutritionMath.forGrams(food.per100(), grams)
                    Text(
                        "${grams.trimmed()} $unitLabel · ${energyText(nutrients.energyKj, unit)} · " +
                            "protein ${nutrients.protein.trimmed()} g",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onRemove != null) {
                    TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { quantity?.let { onConfirm(serving, it) } }, enabled = quantity != null) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks before throwing away edits that have not been saved. */
@Composable
fun DiscardDialog(onDiscard: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text("Discard changes?") },
        text = { Text("Your changes have not been saved.") },
        confirmButton = { TextButton(onClick = onDiscard) { Text("Discard") } },
        dismissButton = { TextButton(onClick = onKeep) { Text("Keep editing") } },
    )
}
