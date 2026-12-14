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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.afcd.AfcdFoodEntity
import io.github.dismasau.alchemy101.data.local.FoodEntity
import io.github.dismasau.alchemy101.data.off.OffProduct
import io.github.dismasau.alchemy101.data.repo.FoodRepository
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
    private val foods: FoodRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val query = MutableStateFlow("")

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
    slot: MealSlot,
    onBack: () -> Unit,
    onPick: (Long) -> Unit,
    onCreate: () -> Unit,
    onScan: () -> Unit,
    viewModel: AddFoodViewModel = hiltViewModel(),
) {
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
                title = { Text("Add to ${slot.label}") },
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
        floatingActionButton = {
            // While a search is typed, New food moves to the end of the results instead,
            // so it never covers them above the keyboard.
            if (query.isBlank()) {
                ExtendedFloatingActionButton(
                    onClick = onCreate,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("New food") },
                    modifier = Modifier.imePadding(),
                )
            }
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
                placeholder = { Text("Search foods") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val found = results
            when {
                found == null -> Unit
                found.mine.isEmpty() && found.afcd.isEmpty() && query.isBlank() -> Text(
                    "Search for a food, or tap New food to add one from its label.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    // Keeps the last rows clear of the New food button.
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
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
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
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
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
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
private fun FoodRow(name: String, detail: String, onClick: () -> Unit, highlight: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
