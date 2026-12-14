package io.github.dismasau.alchemy101.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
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
    const val ADD = "add/{date}/{slot}"
    const val LOG = "log/{foodId}/{date}/{slot}"
    const val SCAN = "scan/{date}/{slot}"
    const val FOOD_EDIT = "foodEdit/{date}/{slot}?foodId={foodId}&barcode={barcode}&name={name}&brand={brand}"

    fun add(date: LocalDate, slot: MealSlot) = "add/$date/${slot.name}"
    fun log(foodId: Long, date: LocalDate, slot: MealSlot) = "log/$foodId/$date/${slot.name}"
    fun scan(date: LocalDate, slot: MealSlot) = "scan/$date/${slot.name}"
    fun foodEdit(date: LocalDate, slot: MealSlot, foodId: Long = NEW_FOOD) =
        "foodEdit/$date/${slot.name}?foodId=$foodId"

    /** A new food for a scanned barcode, with whatever Open Food Facts knew filled in. */
    fun foodFromLabel(date: LocalDate, slot: MealSlot, barcode: String, name: String?, brand: String?) =
        foodEdit(date, slot) + "&barcode=$barcode" +
            name?.let { "&name=${Uri.encode(it)}" }.orEmpty() +
            brand?.let { "&brand=${Uri.encode(it)}" }.orEmpty()

    const val NEW_FOOD = -1L
}

private val mealArgs = listOf(
    navArgument("date") { type = NavType.StringType },
    navArgument("slot") { type = NavType.StringType },
)

@Composable
fun AlchemyNav() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBottomBar = route == Routes.DIARY || route == Routes.MORE

    Scaffold(
        bottomBar = { if (showBottomBar) BottomBar(nav, route) },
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
                        onScan = { date, slot -> nav.navigate(Routes.scan(date, slot)) },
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
                composable(Routes.ADD, arguments = mealArgs) { entry ->
                    val date = LocalDate.parse(entry.arguments!!.getString("date"))
                    val slot = MealSlot.valueOf(entry.arguments!!.getString("slot")!!)
                    AddFoodScreen(
                        slot = slot,
                        onBack = { nav.popBackStack() },
                        onPick = { foodId -> nav.navigate(Routes.log(foodId, date, slot)) },
                        onCreate = { nav.navigate(Routes.foodEdit(date, slot)) },
                        onScan = { nav.navigate(Routes.scan(date, slot)) },
                    )
                }
                composable(Routes.SCAN, arguments = mealArgs) { entry ->
                    val date = LocalDate.parse(entry.arguments!!.getString("date"))
                    val slot = MealSlot.valueOf(entry.arguments!!.getString("slot")!!)
                    ScanScreen(
                        slot = slot,
                        onBack = { nav.popBackStack() },
                        // The scanner leaves the back stack, so Back from the next screen
                        // does not reopen the camera.
                        onFound = { foodId ->
                            nav.navigate(Routes.log(foodId, date, slot)) {
                                popUpTo(Routes.SCAN) { inclusive = true }
                            }
                        },
                        onAddFromLabel = { barcode, name, brand ->
                            nav.navigate(Routes.foodFromLabel(date, slot, barcode, name, brand)) {
                                popUpTo(Routes.SCAN) { inclusive = true }
                            }
                        },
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
                    } + listOf("barcode", "name", "brand").map { name ->
                        navArgument(name) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    },
                ) { entry ->
                    val date = LocalDate.parse(entry.arguments!!.getString("date"))
                    val slot = MealSlot.valueOf(entry.arguments!!.getString("slot")!!)
                    FoodEditScreen(
                        onBack = { nav.popBackStack() },
                        onCreated = { foodId ->
                            nav.navigate(Routes.log(foodId, date, slot)) {
                                popUpTo(Routes.FOOD_EDIT) { inclusive = true }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBar(nav: NavHostController, route: String?) {
    fun go(target: String) {
        if (route != target) {
            nav.navigate(target) {
                popUpTo(Routes.DIARY) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    NavigationBar {
        NavigationBarItem(
            selected = route == Routes.DIARY,
            onClick = { go(Routes.DIARY) },
            icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
            label = { Text("Diary") },
        )
        NavigationBarItem(
            selected = route == Routes.MORE,
            onClick = { go(Routes.MORE) },
            icon = { Icon(Icons.Default.Menu, contentDescription = null) },
            label = { Text("More") },
        )
    }
}
