package io.github.dismasau.alchemy101.ui.diary

import androidx.compose.foundation.clickable
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import io.github.dismasau.alchemy101.ui.common.ProgressRing
import io.github.dismasau.alchemy101.ui.common.RowDivider
import io.github.dismasau.alchemy101.ui.common.dayHeading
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.dismasau.alchemy101.data.local.DiaryEntryEntity
import io.github.dismasau.alchemy101.data.local.MealRecap
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.NutritionMath
import io.github.dismasau.alchemy101.domain.sum
import io.github.dismasau.alchemy101.ui.common.AmountField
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

private const val PAGE_COUNT = 20_000
private const val TODAY_PAGE = PAGE_COUNT / 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryScreen(
    onAdd: (LocalDate, MealSlot) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onSetGoals: () -> Unit,
    viewModel: DiaryViewModel = hiltViewModel(),
) {
    val today = remember { LocalDate.now() }
    val pager = rememberPagerState(initialPage = TODAY_PAGE) { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val date = today.plusDays((pager.currentPage - TODAY_PAGE).toLong())
    var editing by remember { mutableStateOf<DiaryEntryEntity?>(null) }
    var copyInto by remember { mutableStateOf<Pair<LocalDate, MealSlot>?>(null) }
    var saving by remember { mutableStateOf<Pair<MealSlot, List<DiaryEntryEntity>>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val currentOnDateChange by rememberUpdatedState(onDateChange)
    LaunchedEffect(date) { currentOnDateChange(date) }

    LaunchedEffect(notice) {
        val current = notice ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = current.text,
            actionLabel = if (current.undoIds.isEmpty()) null else "Undo",
            // Long enough to reach Undo with a thumb.
            duration = if (current.undoIds.isEmpty()) SnackbarDuration.Short else SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undo(current.undoIds)
        // Cleared only afterwards: clearing first would restart this effect and hide the message.
        viewModel.noticeShown(current)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    // Tapping the date jumps back to today.
                    val (heading, detail) = dayHeading(date, today)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable { scope.launch { pager.animateScrollToPage(TODAY_PAGE) } }
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                    ) {
                        Text(heading, style = MaterialTheme.typography.titleLarge)
                        Text(
                            detail,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                onCopyFrom = { slot -> copyInto = pageDate to slot },
                onSaveAsMeal = { slot, entries -> saving = slot to entries },
            )
        }
    }

    copyInto?.let { (toDate, toSlot) ->
        CopyMealDialog(
            toDate = toDate,
            toSlot = toSlot,
            today = today,
            viewModel = viewModel,
            onPick = { recap ->
                viewModel.copyMeal(recap.date, recap.mealSlot, toDate, toSlot)
                copyInto = null
            },
            onDismiss = { copyInto = null },
        )
    }
    saving?.let { (slot, entries) ->
        SaveMealDialog(
            suggestion = slot.label,
            onSave = { name ->
                viewModel.saveAsMeal(name, entries)
                saving = null
            },
            onDismiss = { saving = null },
        )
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
    onCopyFrom: (MealSlot) -> Unit,
    onSaveAsMeal: (MealSlot, List<DiaryEntryEntity>) -> Unit,
) {
    val flow = remember(date) { viewModel.day(date) }
    val state by flow.collectAsStateWithLifecycle(initialValue = null)
    val day = state ?: return

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SummaryCard(day, onSetGoals) }
        if (day.meals.values.all { it.isEmpty() }) {
            item(key = "copy-day") {
                // The quickest start to a day that looks like the one before.
                OutlinedButton(
                    onClick = { viewModel.copyDay(date.minusDays(1), date) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                ) {
                    Text("Copy everything from the day before")
                }
            }
        }
        items(MealSlot.entries, key = { it.name }) { slot ->
            val entries = day.meals[slot].orEmpty()
            MealCard(
                slot = slot,
                entries = entries,
                unit = day.unit,
                onAdd = { onAdd(slot) },
                onEntryClick = onEntryClick,
                onCopyDayBefore = { viewModel.copyMeal(date.minusDays(1), slot, date, slot) },
                onCopyFrom = { onCopyFrom(slot) },
                onSaveAsMeal = { onSaveAsMeal(slot, entries) },
            )
        }
    }
}

@Composable
private fun SummaryCard(day: DayUiState, onSetGoals: () -> Unit) {
    val unit = day.unit
    val goal = day.goal
    val eaten = day.totals.energyKj
    val remaining = goal?.let { NutritionMath.remaining(it.energyKj, eaten) }
    val over = remaining != null && remaining < 0
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                ProgressRing(
                    fraction = when {
                        goal == null -> 0f
                        over -> 1f
                        else -> NutritionMath.progress(eaten, goal.energyKj)
                    },
                    color = if (over) MaterialTheme.colorScheme.error else MacroColors.energy,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            unit.fromKj(kotlin.math.abs(remaining ?: eaten)).whole(),
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${unit.label} " + when {
                                remaining == null -> "eaten"
                                over -> "over"
                                else -> "left"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MacroLine("Protein", day.totals.protein, goal?.proteinG, MacroColors.protein)
                    MacroLine("Carbs", day.totals.carbs, goal?.carbsG, MacroColors.carbs)
                    MacroLine("Fat", day.totals.fat, goal?.fatG, MacroColors.fat)
                }
            }
            if (goal == null) {
                FilledTonalButton(onClick = onSetGoals, modifier = Modifier.fillMaxWidth()) {
                    Text("Set calorie and protein goals")
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "${unit.fromKj(eaten).whole()} eaten",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Goal ${energyText(goal.energyKj, unit)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MacroLine(label: String, eaten: Double, target: Double?, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                if (target == null) "${eaten.whole()} g" else "${eaten.whole()} / ${target.whole()} g",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        // Without a target the bar stays empty, so the three lines keep the same shape.
        ProgressLine(if (target == null) 0f else NutritionMath.progress(eaten, target), color)
    }
}

@Composable
private fun MealCard(
    slot: MealSlot,
    entries: List<DiaryEntryEntity>,
    unit: EnergyUnit,
    onAdd: () -> Unit,
    onEntryClick: (DiaryEntryEntity) -> Unit,
    onCopyDayBefore: () -> Unit,
    onCopyFrom: () -> Unit,
    onSaveAsMeal: () -> Unit,
) {
    val total = entries.map { it.nutrients() }.sum()
    var menu by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(slot.label, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (entries.isEmpty()) {
                            "Nothing logged"
                        } else {
                            "${energyText(total.energyKj, unit)} · ${total.protein.whole()} g protein"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More for ${slot.label}")
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Copy ${slot.label} from the day before") },
                            onClick = {
                                menu = false
                                onCopyDayBefore()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Copy a previous meal") },
                            onClick = {
                                menu = false
                                onCopyFrom()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Save as a meal") },
                            enabled = entries.isNotEmpty(),
                            onClick = {
                                menu = false
                                onSaveAsMeal()
                            },
                        )
                    }
                }
                FilledTonalIconButton(onClick = onAdd) {
                    Icon(Icons.Default.Add, contentDescription = "Add to ${slot.label}")
                }
            }
            entries.forEach { entry ->
                RowDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEntryClick(entry) }
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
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
                        Text(energyText(entry.energyKj, unit), style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${entry.protein.trimmed()} g protein",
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

/** Lists recent meals, newest first; tapping one copies it into the meal being filled. */
@Composable
private fun CopyMealDialog(
    toDate: LocalDate,
    toSlot: MealSlot,
    today: LocalDate,
    viewModel: DiaryViewModel,
    onPick: (MealRecap) -> Unit,
    onDismiss: () -> Unit,
) {
    val meals by produceState<List<MealRecap>?>(initialValue = null, toDate, toSlot) {
        value = viewModel.recentMeals(toDate, toSlot)
    }
    val unit by viewModel.unit.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Copy to ${toSlot.label}") },
        text = {
            val found = meals
            when {
                found == null -> Unit
                found.isEmpty() -> Text("Nothing has been logged yet.")
                else -> Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    found.forEachIndexed { index, recap ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(recap) }
                                .heightIn(min = 64.dp)
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "${dayTitle(recap.date, today)} · ${recap.mealSlot.label}",
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                recap.names,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${energyText(recap.energyKj, unit)} · P ${recap.protein.trimmed()} g",
                                style = MaterialTheme.typography.bodySmall,
                                color = MacroColors.protein,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SaveMealDialog(suggestion: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(suggestion) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save as a meal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Log all of it again later with one tap, from Meals when adding food.")
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Meal name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
