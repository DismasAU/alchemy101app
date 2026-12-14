package io.github.dismasau.alchemy101.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.dismasau.alchemy101.ui.common.AppIcons
import java.time.LocalTime
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.net.Uri
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.ui.diary.DiaryScreen
import io.github.dismasau.alchemy101.ui.food.AddFoodScreen
import io.github.dismasau.alchemy101.ui.food.FoodEditScreen
import io.github.dismasau.alchemy101.ui.food.LogFoodScreen
import io.github.dismasau.alchemy101.ui.meal.MealEditScreen
import io.github.dismasau.alchemy101.ui.recipe.LogRecipeScreen
import io.github.dismasau.alchemy101.ui.recipe.RecipeEditScreen
import io.github.dismasau.alchemy101.ui.goals.GoalsScreen
import io.github.dismasau.alchemy101.ui.more.AboutScreen
import io.github.dismasau.alchemy101.ui.more.MoreScreen
import io.github.dismasau.alchemy101.ui.scan.ScanScreen
import java.time.LocalDate

object Routes {
    const val DIARY = "diary"
    const val MORE = "more"
    const val GOALS = "goals"
    const val ABOUT = "about"
    // pick=true means a food is being chosen for a recipe or saved meal, not logged.
    const val ADD = "add/{date}/{slot}?pick={pick}"
    const val LOG = "log/{foodId}/{date}/{slot}"
    const val SCAN = "scan/{date}/{slot}?pick={pick}"
    const val FOOD_EDIT =
        "foodEdit/{date}/{slot}?foodId={foodId}&barcode={barcode}&name={name}&brand={brand}&pick={pick}"
    const val LOG_RECIPE = "logRecipe/{recipeId}/{date}/{slot}"
    const val RECIPE_EDIT = "recipeEdit?recipeId={recipeId}"
    const val MEAL_EDIT = "mealEdit/{mealId}"

    fun add(date: LocalDate, slot: MealSlot, pick: Boolean = false) = "add/$date/${slot.name}?pick=$pick"
    fun log(foodId: Long, date: LocalDate, slot: MealSlot) = "log/$foodId/$date/${slot.name}"
    fun scan(date: LocalDate, slot: MealSlot, pick: Boolean = false) = "scan/$date/${slot.name}?pick=$pick"
    fun foodEdit(date: LocalDate, slot: MealSlot, foodId: Long = NEW_FOOD, pick: Boolean = false) =
        "foodEdit/$date/${slot.name}?foodId=$foodId&pick=$pick"

    /** A new food for a scanned barcode, with whatever Open Food Facts knew filled in. */
    fun foodFromLabel(date: LocalDate, slot: MealSlot, barcode: String, name: String?, brand: String?, pick: Boolean) =
        foodEdit(date, slot, pick = pick) + "&barcode=$barcode" +
            name?.let { "&name=${Uri.encode(it)}" }.orEmpty() +
            brand?.let { "&brand=${Uri.encode(it)}" }.orEmpty()

    fun logRecipe(recipeId: Long, date: LocalDate, slot: MealSlot) = "logRecipe/$recipeId/$date/${slot.name}"
    fun recipeEdit(recipeId: Long = NEW_RECIPE) = "recipeEdit?recipeId=$recipeId"
    fun mealEdit(mealId: Long) = "mealEdit/$mealId"

    /** The food search, opened to choose a food. The date and meal are not used. */
    fun pickFood() = add(LocalDate.now(), MealSlot.SNACKS, pick = true)

    const val NEW_FOOD = -1L
    const val NEW_RECIPE = -1L

    /** Where a chosen food is left for the recipe or meal editor that asked for it. */
    const val PICKED_FOOD = "pickedFoodId"
}

private val mealArgs = listOf(
    navArgument("date") { type = NavType.StringType },
    navArgument("slot") { type = NavType.StringType },
)

private val pickArg = navArgument("pick") {
    type = NavType.BoolType
    defaultValue = false
}

@Composable
fun AlchemyNav() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBottomBar = route == Routes.DIARY || route == Routes.MORE
    // The day the diary is showing, so the bar's scan and add buttons log to it.
    var diaryDay by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }

    // Hands a chosen food back to the recipe or meal editor below, and returns to it.
    fun deliverPick(foodId: Long) {
        val owner = listOf(Routes.RECIPE_EDIT, Routes.MEAL_EDIT).firstNotNullOfOrNull { ownerRoute ->
            runCatching { nav.getBackStackEntry(ownerRoute) }.getOrNull()
        } ?: return
        owner.savedStateHandle[Routes.PICKED_FOOD] = foodId
        nav.popBackStack(owner.destination.id, inclusive = false)
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                BottomBar(
                    nav = nav,
                    route = route,
                    onScan = { nav.navigate(Routes.scan(LocalDate.parse(diaryDay), MealSlot.forTime(LocalTime.now()))) },
                    onAdd = { nav.navigate(Routes.add(LocalDate.parse(diaryDay), MealSlot.forTime(LocalTime.now()))) },
                )
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        // Centre the content at a phone-like width on a Fold's inner screen.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            NavHost(
                navController = nav,
                startDestination = Routes.DIARY,
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                composable(Routes.DIARY) {
                    DiaryScreen(
                        onAdd = { date, slot -> nav.navigate(Routes.add(date, slot)) },
                        onDateChange = { diaryDay = it.toString() },
                        onSetGoals = { nav.navigate(Routes.GOALS) },
                    )
                }
                composable(Routes.MORE) {
                    MoreScreen(
                        onGoals = { nav.navigate(Routes.GOALS) },
                        onAbout = { nav.navigate(Routes.ABOUT) },
                    )
                }
                composable(Routes.GOALS) {
                    GoalsScreen(onBack = { nav.popBackStack() })
                }
                composable(Routes.ABOUT) {
                    AboutScreen(onBack = { nav.popBackStack() })
                }
                composable(Routes.ADD, arguments = mealArgs + pickArg) { entry ->
                    val date = LocalDate.parse(entry.arguments!!.getString("date"))
                    val slot = MealSlot.valueOf(entry.arguments!!.getString("slot")!!)
                    val pick = entry.arguments!!.getBoolean("pick")
                    AddFoodScreen(
                        title = if (pick) "Choose a food" else "Add to ${slot.label}",
                        pickOnly = pick,
                        onBack = { nav.popBackStack() },
                        onPick = { foodId -> if (pick) deliverPick(foodId) else nav.navigate(Routes.log(foodId, date, slot)) },
                        onCreate = { nav.navigate(Routes.foodEdit(date, slot, pick = pick)) },
                        onScan = { nav.navigate(Routes.scan(date, slot, pick)) },
                        onPickRecipe = { recipeId -> nav.navigate(Routes.logRecipe(recipeId, date, slot)) },
                        onEditRecipe = { recipeId -> nav.navigate(Routes.recipeEdit(recipeId)) },
                        onNewRecipe = { nav.navigate(Routes.recipeEdit()) },
                        onEditMeal = { mealId -> nav.navigate(Routes.mealEdit(mealId)) },
                        onMealLogged = { nav.popBackStack(Routes.DIARY, inclusive = false) },
                    )
                }
                composable(Routes.SCAN, arguments = mealArgs + pickArg) { entry ->
                    val date = LocalDate.parse(entry.arguments!!.getString("date"))
                    val slot = MealSlot.valueOf(entry.arguments!!.getString("slot")!!)
                    val pick = entry.arguments!!.getBoolean("pick")
                    ScanScreen(
                        title = if (pick) "Scan a barcode" else "Scan for ${slot.label}",
                        onBack = { nav.popBackStack() },
                        // The scanner leaves the back stack, so Back from the next screen
                        // does not reopen the camera.
                        onFound = { foodId ->
                            if (pick) {
                                deliverPick(foodId)
                            } else {
                                nav.navigate(Routes.log(foodId, date, slot)) {
                                    popUpTo(Routes.SCAN) { inclusive = true }
                                }
                            }
                        },
                        onAddFromLabel = { barcode, name, brand ->
                            nav.navigate(Routes.foodFromLabel(date, slot, barcode, name, brand, pick)) {
                                popUpTo(Routes.SCAN) { inclusive = true }
                            }
                        },
                    )
                }
                composable(
                    Routes.LOG_RECIPE,
                    arguments = mealArgs + navArgument("recipeId") { type = NavType.LongType },
                ) { entry ->
                    val recipeId = entry.arguments!!.getLong("recipeId")
                    LogRecipeScreen(
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate(Routes.recipeEdit(recipeId)) },
                        onLogged = { nav.popBackStack(Routes.DIARY, inclusive = false) },
                    )
                }
                composable(
                    Routes.RECIPE_EDIT,
                    arguments = listOf(
                        navArgument("recipeId") {
                            type = NavType.LongType
                            defaultValue = Routes.NEW_RECIPE
                        },
                    ),
                ) { entry ->
                    val picked by entry.savedStateHandle.getStateFlow<Long?>(Routes.PICKED_FOOD, null)
                        .collectAsStateWithLifecycle()
                    RecipeEditScreen(
                        pickedFoodId = picked,
                        onPickedHandled = { entry.savedStateHandle[Routes.PICKED_FOOD] = null },
                        onAddIngredient = { nav.navigate(Routes.pickFood()) },
                        onBack = { nav.popBackStack() },
                        onSaved = { nav.popBackStack() },
                        // A deleted recipe cannot be logged, so skip past its log screen.
                        onDeleted = { nav.popBackStack(Routes.ADD, inclusive = false) },
                    )
                }
                composable(
                    Routes.MEAL_EDIT,
                    arguments = listOf(navArgument("mealId") { type = NavType.LongType }),
                ) { entry ->
                    val picked by entry.savedStateHandle.getStateFlow<Long?>(Routes.PICKED_FOOD, null)
                        .collectAsStateWithLifecycle()
                    MealEditScreen(
                        pickedFoodId = picked,
                        onPickedHandled = { entry.savedStateHandle[Routes.PICKED_FOOD] = null },
                        onAddFood = { nav.navigate(Routes.pickFood()) },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable(
                    Routes.LOG,
                    arguments = mealArgs + navArgument("foodId") { type = NavType.LongType },
                ) { entry ->
                    val date = LocalDate.parse(entry.arguments!!.getString("date"))
                    val slot = MealSlot.valueOf(entry.arguments!!.getString("slot")!!)
                    val foodId = entry.arguments!!.getLong("foodId")
                    LogFoodScreen(
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate(Routes.foodEdit(date, slot, foodId)) },
                        onLogged = { nav.popBackStack(Routes.DIARY, inclusive = false) },
                    )
                }
                composable(
                    Routes.FOOD_EDIT,
                    arguments = mealArgs + navArgument("foodId") {
                        type = NavType.LongType
                        defaultValue = Routes.NEW_FOOD
                    } + pickArg + listOf("barcode", "name", "brand").map { name ->
                        navArgument(name) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    },
                ) { entry ->
                    val date = LocalDate.parse(entry.arguments!!.getString("date"))
                    val slot = MealSlot.valueOf(entry.arguments!!.getString("slot")!!)
                    val pick = entry.arguments!!.getBoolean("pick")
                    FoodEditScreen(
                        onBack = { nav.popBackStack() },
                        onCreated = { foodId ->
                            if (pick) {
                                deliverPick(foodId)
                            } else {
                                nav.navigate(Routes.log(foodId, date, slot)) {
                                    popUpTo(Routes.FOOD_EDIT) { inclusive = true }
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Diary and More at the ends, scan and add in the middle. The two actions live in the bar
 * so nothing floats over the diary.
 */
@Composable
private fun BottomBar(nav: NavHostController, route: String?, onScan: () -> Unit, onAdd: () -> Unit) {
    fun go(target: String) {
        if (route != target) {
            nav.navigate(target) {
                popUpTo(Routes.DIARY) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
    )
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        NavigationBarItem(
            selected = route == Routes.DIARY,
            onClick = { go(Routes.DIARY) },
            icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
            label = { Text("Diary") },
            colors = itemColors,
        )
        Row(
            modifier = Modifier.align(Alignment.CenterVertically),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(onClick = onScan, shape = CircleShape, modifier = Modifier.size(56.dp)) {
                Icon(AppIcons.Barcode, contentDescription = "Scan a barcode")
            }
            FilledIconButton(onClick = onAdd, shape = CircleShape, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.Add, contentDescription = "Add food", modifier = Modifier.size(28.dp))
            }
        }
        NavigationBarItem(
            selected = route == Routes.MORE,
            onClick = { go(Routes.MORE) },
            icon = { Icon(Icons.Default.Menu, contentDescription = null) },
            label = { Text("More") },
            colors = itemColors,
        )
    }
}
