package io.github.dismasau.alchemy101.ui.food

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import io.github.dismasau.alchemy101.ui.common.RowDivider
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.afcd.AfcdFoodEntity
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.off.OffProduct
import io.github.dismasau.alchemy101.data.local.RecipeSummary
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.data.repo.RecipeRepository
import io.github.dismasau.alchemy101.data.repo.SavedMealRepository
import io.github.dismasau.alchemy101.data.repo.SavedMealSummary
import io.github.dismasau.alchemy101.domain.SearchQuery
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.FoodSource
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.ui.common.AppIcons
import io.github.dismasau.alchemy101.ui.common.energyText
import io.github.dismasau.alchemy101.ui.common.trimmed
import io.github.dismasau.alchemy101.ui.common.weightUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Open Food Facts is only searched when asked, and the answer belongs to one query. */
sealed interface OnlineSearch {
    data object Idle : OnlineSearch
    data object Loading : OnlineSearch
    data class Results(val products: List<OffProduct>) : OnlineSearch
    data object Unreachable : OnlineSearch
}

data class SearchResults(
    val mine: List<FoodEntity>,
    val afcd: List<AfcdFoodEntity>,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class AddFoodViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val foods: FoodRepository,
    recipeRepository: RecipeRepository,
    private val savedMeals: SavedMealRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val date: LocalDate = LocalDate.parse(checkNotNull(savedStateHandle.get<String>("date")))
    private val slot: MealSlot = MealSlot.valueOf(checkNotNull(savedStateHandle.get<String>("slot")))

    val query = MutableStateFlow("")

    /** Recipes and saved meals whose names contain every word typed. Null until loaded. */
    val recipes: StateFlow<List<RecipeSummary>?> =
        combine(recipeRepository.observeRecipes(), query) { all, text -> all.filter { matches(it.recipe.name, text) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val meals: StateFlow<List<SavedMealSummary>?> =
        combine(savedMeals.observeMeals(), query) { all, text -> all.filter { matches(it.meal.name, text) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Set once a saved meal has been logged; the screen then returns to the diary. */
    private val _mealLogged = MutableStateFlow(false)
    val mealLogged: StateFlow<Boolean> = _mealLogged

    private fun matches(name: String, text: String): Boolean =
        SearchQuery.words(text).all { name.contains(it, ignoreCase = true) }

    /** One tap logs everything in the meal to the meal being added to. */
    fun logMeal(mealId: Long) {
        viewModelScope.launch {
            savedMeals.log(mealId, date, slot)
            _mealLogged.value = true
        }
    }

    private val mine = query.flatMapLatest { foods.search(it) }

    // A short pause keeps the bundled database from being queried on every keystroke.
    private val afcd = query.debounce(150).mapLatest { foods.searchAfcd(it) }.onStart { emit(emptyList()) }

    /**
     * My foods first, then generic Australian foods I have not already copied across.
     * Null until the first result arrives, so the empty state does not flash.
     */
    val results: StateFlow<SearchResults?> = combine(mine, afcd) { mine, afcd ->
        val copied = mine.filter { it.source == FoodSource.AFCD }.mapNotNull { it.sourceRef }.toSet()
        SearchResults(mine, afcd.filterNot { it.publicFoodKey in copied })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val unit: StateFlow<EnergyUnit> =
        settings.energyUnit.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnergyUnit.KCAL)

    private val _online = MutableStateFlow<OnlineSearch>(OnlineSearch.Idle)
    val online: StateFlow<OnlineSearch> = _online
    private var onlineJob: Job? = null

    fun setQuery(text: String) {
        if (text == query.value) return
        query.value = text
        // Online results were for the old words.
        onlineJob?.cancel()
        _online.value = OnlineSearch.Idle
    }

    fun searchOnline() {
        val text = query.value
        onlineJob?.cancel()
        _online.value = OnlineSearch.Loading
        onlineJob = viewModelScope.launch {
            _online.value = foods.searchOnline(text)?.let { OnlineSearch.Results(it) } ?: OnlineSearch.Unreachable
        }
    }

    /** Saves the picked Open Food Facts product to my foods, then hands back its id. */
    fun pickOnline(product: OffProduct, onReady: (Long) -> Unit) {
        viewModelScope.launch { onReady(foods.importOff(product)) }
    }

    /** Copies the picked AFCD food into my foods, then hands back its id to log it. */
    fun pickAfcd(food: AfcdFoodEntity, onReady: (Long) -> Unit) {
        viewModelScope.launch { foods.importAfcd(food.publicFoodKey)?.let(onReady) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFoodScreen(
    title: String,
    /** Choosing a food for a recipe or saved meal: foods only, nothing is logged. */
    pickOnly: Boolean,
    onBack: () -> Unit,
    onPick: (Long) -> Unit,
    onCreate: () -> Unit,
    onScan: () -> Unit,
    onPickRecipe: (Long) -> Unit,
    onEditRecipe: (Long) -> Unit,
    onNewRecipe: () -> Unit,
    onEditMeal: (Long) -> Unit,
    onMealLogged: () -> Unit,
    viewModel: AddFoodViewModel = hiltViewModel(),
) {
    var tab by rememberSaveable { mutableIntStateOf(TAB_FOODS) }
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val meals by viewModel.meals.collectAsStateWithLifecycle()
    val mealLogged by viewModel.mealLogged.collectAsStateWithLifecycle()
    val currentOnMealLogged by rememberUpdatedState(onMealLogged)
    LaunchedEffect(mealLogged) { if (mealLogged) currentOnMealLogged() }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val unit by viewModel.unit.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // New results start from the top; otherwise the list stays anchored to an old row.
    LaunchedEffect(results) { listState.scrollToItem(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onScan) {
                        Icon(AppIcons.Barcode, contentDescription = "Scan a barcode")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                placeholder = {
                    Text(
                        when (tab) {
                            TAB_RECIPES -> "Search recipes"
                            TAB_MEALS -> "Search saved meals"
                            else -> "Search foods"
                        },
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (!pickOnly) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                ) {
                    val tabs = listOf("Foods", "Recipes", "Meals")
                    tabs.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = tab == index,
                            onClick = { tab = index },
                            shape = SegmentedButtonDefaults.itemShape(index, tabs.size),
                            icon = {},
                        ) { Text(label) }
                    }
                }
            }
            val found = results
            when {
                tab == TAB_RECIPES -> RecipeList(recipes, query, unit, onPickRecipe, onEditRecipe, onNewRecipe)
                tab == TAB_MEALS -> MealList(meals, query, unit, viewModel::logMeal, onEditMeal)
                found == null -> Unit
                found.mine.isEmpty() && found.afcd.isEmpty() && query.isBlank() -> Column {
                    Text(
                        "Search for a food, or add one from its label.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                    FoodRow(
                        name = "New food",
                        detail = "Add it from its label.",
                        onClick = onCreate,
                        highlight = true,
                        icon = Icons.Default.Add,
                    )
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (query.isBlank()) {
                        // In the list, not floating over it. While searching it sits at the end.
                        item(key = "new-food-top") {
                            FoodRow(
                                name = "New food",
                                detail = "Add it from its label.",
                                onClick = onCreate,
                                highlight = true,
                                icon = Icons.Default.Add,
                            )
                        }
                    }
                    items(found.mine, key = { "mine-${it.id}" }) { food ->
                        FoodRow(
                            name = food.name,
                            detail = listOfNotNull(
                                food.brand?.takeIf { it.isNotBlank() },
                                per100Text(food.energyKj, food.protein, food.isLiquid, unit),
                            ).joinToString(" · "),
                            onClick = { onPick(food.id) },
                        )
                    }
                    if (found.afcd.isNotEmpty()) {
                        item(key = "afcd-header") {
                            Text(
                                "Australian food database",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp),
                            )
                        }
                        items(found.afcd, key = { "afcd-${it.publicFoodKey}" }) { food ->
                            FoodRow(
                                name = food.name,
                                detail = per100Text(food.energyKj, food.protein, food.isLiquid, unit),
                                onClick = { viewModel.pickAfcd(food, onPick) },
                            )
                        }
                    }
                    if (query.isNotBlank()) {
                        when (val state = online) {
                            OnlineSearch.Idle -> item(key = "online-search") {
                                FoodRow(
                                    name = "Search Open Food Facts",
                                    detail = "Packaged products, looked up online.",
                                    onClick = viewModel::searchOnline,
                                    highlight = true,
                                    icon = Icons.Default.Search,
                                )
                            }
                            OnlineSearch.Loading -> item(key = "online-loading") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 64.dp)
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.padding(end = 16.dp))
                                    Text("Searching Open Food Facts")
                                }
                            }
                            OnlineSearch.Unreachable -> item(key = "online-failed") {
                                FoodRow(
                                    name = "Could not reach Open Food Facts",
                                    detail = "Check your connection, then tap to try again.",
                                    onClick = viewModel::searchOnline,
                                    highlight = true,
                                )
                            }
                            is OnlineSearch.Results -> {
                                // Products already in my foods are listed above.
                                val mine = found.mine.mapNotNull { it.barcode }.toSet()
                                val products = state.products.filterNot { it.barcode in mine }
                                item(key = "online-header") {
                                    Text(
                                        if (products.isEmpty()) "Open Food Facts: nothing more found" else "Open Food Facts",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp),
                                    )
                                }
                                items(products, key = { "off-${it.barcode}" }) { product ->
                                    FoodRow(
                                        name = product.name,
                                        detail = listOfNotNull(
                                            product.brand,
                                            per100Text(product.energyKj, product.protein, product.isLiquid, unit),
                                        ).joinToString(" · "),
                                        onClick = { viewModel.pickOnline(product, onPick) },
                                    )
                                }
                            }
                        }
                        item(key = "new-food") {
                            FoodRow(
                                name = "New food",
                                detail = if (found.mine.isEmpty() && found.afcd.isEmpty()) {
                                    "Nothing matches \"$query\". Add it from its label."
                                } else {
                                    "Not listed? Add it from its label."
                                },
                                onClick = onCreate,
                                highlight = true,
                                icon = Icons.Default.Add,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun per100Text(energyKj: Double, protein: Double, isLiquid: Boolean, unit: EnergyUnit) =
    "${energyText(energyKj, unit)} · P ${protein.trimmed()} g per 100 ${weightUnit(isLiquid)}"

@Composable
private fun FoodRow(
    name: String,
    detail: String,
    onClick: () -> Unit,
    /** An action rather than a food: shown in gold, with [icon] in a badge. */
    highlight: Boolean = false,
    icon: ImageVector? = null,
    editLabel: String? = null,
    onEdit: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(start = 20.dp, end = if (onEdit == null) 20.dp else 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .padding(end = 16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = if (highlight) MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp) else MaterialTheme.typography.bodyLarge,
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onEdit != null) {
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = editLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    RowDivider()
}

private const val TAB_FOODS = 0
private const val TAB_RECIPES = 1
private const val TAB_MEALS = 2

@Composable
private fun RecipeList(
    recipes: List<RecipeSummary>?,
    query: String,
    unit: EnergyUnit,
    onPick: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onNew: () -> Unit,
) {
    if (recipes == null) return
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        if (recipes.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (query.isBlank()) {
                        "No recipes yet. Build one from its ingredients and log it by the serving."
                    } else {
                        "No recipe matches \"$query\"."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(recipes, key = { it.recipe.id }) { summary ->
            val perServing = summary.perServing()
            FoodRow(
                name = summary.recipe.name,
                detail = "${energyText(perServing.energyKj, unit)} · P ${perServing.protein.trimmed()} g per serving · " +
                    "makes ${summary.recipe.servingsYield.trimmed()}",
                onClick = { onPick(summary.recipe.id) },
                editLabel = "Edit recipe",
                onEdit = { onEdit(summary.recipe.id) },
            )
        }
        item(key = "new-recipe") {
            FoodRow(
                name = "New recipe",
                detail = "Add ingredients and how many servings it makes.",
                onClick = onNew,
                highlight = true,
                icon = Icons.Default.Add,
            )
        }
    }
}

@Composable
private fun MealList(
    meals: List<SavedMealSummary>?,
    query: String,
    unit: EnergyUnit,
    onLog: (Long) -> Unit,
    onEdit: (Long) -> Unit,
) {
    if (meals == null) return
    if (meals.isEmpty()) {
        Text(
            if (query.isBlank()) {
                "No saved meals yet. In the diary, open the menu on a meal and choose Save as a meal. " +
                    "After that, one tap here logs the whole thing."
            } else {
                "No saved meal matches \"$query\"."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        items(meals, key = { it.meal.id }) { summary ->
            val count = if (summary.itemCount == 1) "1 item" else "${summary.itemCount} items"
            FoodRow(
                name = summary.meal.name,
                detail = "$count · ${energyText(summary.total.energyKj, unit)} · P ${summary.total.protein.trimmed()} g · tap to log",
                onClick = { onLog(summary.meal.id) },
                editLabel = "Edit meal",
                onEdit = { onEdit(summary.meal.id) },
            )
        }
    }
}
