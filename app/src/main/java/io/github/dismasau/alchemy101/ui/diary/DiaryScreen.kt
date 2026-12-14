package io.github.dismasau.alchemy101.ui.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.dismasau.alchemy101.data.local.DiaryEntryEntity
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.NutritionMath
import io.github.dismasau.alchemy101.domain.sum
import io.github.dismasau.alchemy101.ui.common.AmountField
import io.github.dismasau.alchemy101.ui.common.AppIcons
import io.github.dismasau.alchemy101.ui.common.ProgressLine
import io.github.dismasau.alchemy101.ui.common.amountText
import io.github.dismasau.alchemy101.ui.common.dayTitle
import io.github.dismasau.alchemy101.ui.common.energyText
import io.github.dismasau.alchemy101.ui.common.parseAmount
import io.github.dismasau.alchemy101.ui.common.trimmed
import io.github.dismasau.alchemy101.ui.common.weightUnit
import io.github.dismasau.alchemy101.ui.common.whole
import io.github.dismasau.alchemy101.ui.theme.MacroColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

private const val PAGE_COUNT = 20_000
private const val TODAY_PAGE = PAGE_COUNT / 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryScreen(
    onAdd: (LocalDate, MealSlot) -> Unit,
    onScan: (LocalDate, MealSlot) -> Unit,
    onSetGoals: () -> Unit,
    viewModel: DiaryViewModel = hiltViewModel(),
) {
    val today = remember { LocalDate.now() }
    val pager = rememberPagerState(initialPage = TODAY_PAGE) { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val date = today.plusDays((pager.currentPage - TODAY_PAGE).toLong())
    var editing by remember { mutableStateOf<DiaryEntryEntity?>(null) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    // Tapping the date jumps back to today.
                    TextButton(onClick = { scope.launch { pager.animateScrollToPage(TODAY_PAGE) } }) {
                        Text(dayTitle(date, today), style = MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
                    }
                },
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(
                    onClick = { onScan(date, MealSlot.forTime(LocalTime.now())) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(AppIcons.Barcode, contentDescription = "Scan a barcode")
                }
                FloatingActionButton(onClick = { onAdd(date, MealSlot.forTime(LocalTime.now())) }) {
                    Icon(Icons.Default.Add, contentDescription = "Add food")
                }
            }
        },
    ) { padding ->
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) { page ->
            val pageDate = today.plusDays((page - TODAY_PAGE).toLong())
            DayPage(
                date = pageDate,
                viewModel = viewModel,
                onAdd = { slot -> onAdd(pageDate, slot) },
                onSetGoals = onSetGoals,
                onEntryClick = { editing = it },
            )
        }
    }

    editing?.let { entry ->
        EntryDialog(
            entry = entry,
            onDismiss = { editing = null },
            onSave = { quantity ->
                viewModel.updateQuantity(entry, quantity)
                editing = null
            },
            onDelete = {
                viewModel.delete(entry)
                editing = null
            },
        )
    }
}

@Composable
private fun DayPage(
    date: LocalDate,
    viewModel: DiaryViewModel,
    onAdd: (MealSlot) -> Unit,
    onSetGoals: () -> Unit,
    onEntryClick: (DiaryEntryEntity) -> Unit,
) {
    val flow = remember(date) { viewModel.day(date) }
    val state by flow.collectAsStateWithLifecycle(initialValue = null)
    val day = state ?: return

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // Bottom space keeps the last meal clear of the add button.
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SummaryCard(day, onSetGoals) }
        items(MealSlot.entries, key = { it.name }) { slot ->
            MealCard(
                slot = slot,
                entries = day.meals[slot].orEmpty(),
                unit = day.unit,
                onAdd = { onAdd(slot) },
                onEntryClick = onEntryClick,
            )
        }
    }
}

@Composable
private fun SummaryCard(day: DayUiState, onSetGoals: () -> Unit) {
    val unit = day.unit
    val goal = day.goal
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (goal == null) {
                Text(energyText(day.totals.energyKj, unit), style = MaterialTheme.typography.headlineMedium)
                Text(
                    "eaten · no targets set",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onSetGoals) { Text("Set goals") }
            } else {
                val remaining = NutritionMath.remaining(goal.energyKj, day.totals.energyKj)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        unit.fromKj(kotlin.math.abs(remaining)).whole(),
                        style = MaterialTheme.typography.displaySmall,
                        color = if (remaining < 0) MaterialTheme.colorScheme.error else MacroColors.energy,
                    )
                    Text(
                        " ${unit.label} ${if (remaining < 0) "over" else "remaining"}",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                ProgressLine(NutritionMath.progress(day.totals.energyKj, goal.energyKj), MacroColors.energy)
                Text(
                    "${unit.fromKj(day.totals.energyKj).whole()} eaten of ${energyText(goal.energyKj, unit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MacroLine("Protein", day.totals.protein, goal?.proteinG, MacroColors.protein)
            MacroLine("Carbs", day.totals.carbs, goal?.carbsG, MacroColors.carbs)
            MacroLine("Fat", day.totals.fat, goal?.fatG, MacroColors.fat)
        }
    }
}

@Composable
private fun MacroLine(label: String, eaten: Double, target: Double?, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            val text = if (target == null) {
                "${eaten.whole()} g"
            } else {
                val left = NutritionMath.remaining(target, eaten)
                val tail = if (left < 0) "${(-left).whole()} g over" else "${left.whole()} g left"
                "${eaten.whole()} / ${target.whole()} g · $tail"
            }
            Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (target != null) ProgressLine(NutritionMath.progress(eaten, target), color)
    }
}

@Composable
private fun MealCard(
    slot: MealSlot,
    entries: List<DiaryEntryEntity>,
    unit: EnergyUnit,
    onAdd: () -> Unit,
    onEntryClick: (DiaryEntryEntity) -> Unit,
) {
    val total = entries.map { it.nutrients() }.sum()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(slot.label, style = MaterialTheme.typography.titleMedium)
                    if (entries.isNotEmpty()) {
                        Text(
                            "${energyText(total.energyKj, unit)} · ${total.protein.whole()} g protein",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                FilledTonalIconButton(onClick = onAdd) {
                    Icon(Icons.Default.Add, contentDescription = "Add to ${slot.label}")
                }
            }
            entries.forEach { entry ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEntryClick(entry) }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.nameSnapshot, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            amountText(entry.servingLabel, entry.quantity, entry.grams, entry.isLiquid),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp)) {
                        Text(energyText(entry.energyKj, unit))
                        Text(
                            "P ${entry.protein.trimmed()} g",
                            style = MaterialTheme.typography.bodySmall,
                            color = MacroColors.protein,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryDialog(
    entry: DiaryEntryEntity,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
    onDelete: () -> Unit,
) {
    var text by remember(entry.id) { mutableStateOf(entry.quantity.trimmed()) }
    val quantity = parseAmount(text)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.nameSnapshot) },
        text = {
            Column {
                AmountField(
                    value = text,
                    onValueChange = { text = it },
                    label = if (entry.servingLabel == null) "Amount" else "Number of servings",
                    suffix = entry.servingLabel ?: weightUnit(entry.isLiquid),
                    isError = quantity == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onDelete) {
                    Text("Delete entry", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { quantity?.let(onSave) }, enabled = quantity != null) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
