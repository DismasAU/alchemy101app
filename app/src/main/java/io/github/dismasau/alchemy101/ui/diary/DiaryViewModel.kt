package io.github.dismasau.alchemy101.ui.diary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.local.DiaryEntryEntity
import io.github.dismasau.alchemy101.data.local.GoalEntity
import io.github.dismasau.alchemy101.data.local.MealRecap
import io.github.dismasau.alchemy101.data.repo.DiaryRepository
import io.github.dismasau.alchemy101.data.repo.GoalRepository
import io.github.dismasau.alchemy101.data.repo.SavedMealRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.Nutrients
import io.github.dismasau.alchemy101.domain.NutritionMath
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DiaryNotice(val text: String, val undoIds: List<Long> = emptyList())

data class DayUiState(
    val date: LocalDate,
    val meals: Map<MealSlot, List<DiaryEntryEntity>>,
    val totals: Nutrients,
    val goal: GoalEntity?,
    val unit: EnergyUnit,
)

@HiltViewModel
class DiaryViewModel @Inject constructor(
    private val diary: DiaryRepository,
    private val goals: GoalRepository,
    private val settings: SettingsRepository,
    private val savedMeals: SavedMealRepository,
) : ViewModel() {

    val unit: StateFlow<EnergyUnit> =
        settings.energyUnit.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnergyUnit.KCAL)

    /** A one-line result to show at the foot of the diary, with entries that Undo removes. */
    private val _notice = MutableStateFlow<DiaryNotice?>(null)
    val notice: StateFlow<DiaryNotice?> = _notice

    fun noticeShown(shown: DiaryNotice) {
        _notice.compareAndSet(shown, null)
    }

    fun copyMeal(fromDate: LocalDate, fromSlot: MealSlot, toDate: LocalDate, toSlot: MealSlot) {
        viewModelScope.launch { copied(diary.copyMeal(fromDate, fromSlot, toDate, toSlot), toSlot.label) }
    }

    fun copyDay(fromDate: LocalDate, toDate: LocalDate) {
        viewModelScope.launch { copied(diary.copyDay(fromDate, toDate), null) }
    }

    private fun copied(ids: List<Long>, into: String?) {
        val where = into?.let { " to $it" }.orEmpty()
        _notice.value = when (ids.size) {
            0 -> DiaryNotice("Nothing there to copy")
            1 -> DiaryNotice("Copied 1 item$where", ids)
            else -> DiaryNotice("Copied ${ids.size} items$where", ids)
        }
    }

    fun undo(ids: List<Long>) {
        viewModelScope.launch { diary.deleteAll(ids) }
    }

    suspend fun recentMeals(date: LocalDate, slot: MealSlot): List<MealRecap> = diary.recentMeals(date, slot)

    fun saveAsMeal(name: String, entries: List<DiaryEntryEntity>) {
        viewModelScope.launch {
            val saved = savedMeals.saveFromEntries(name.trim(), entries)
            _notice.value = DiaryNotice(
                if (saved == null) "Nothing in that meal can be saved" else "Saved. Find it under Meals when adding food",
            )
        }
    }

    fun day(date: LocalDate): Flow<DayUiState> =
        combine(diary.observeDay(date), goals.observeFor(date), settings.energyUnit) { entries, goal, unit ->
            DayUiState(
                date = date,
                meals = MealSlot.entries.associateWith { slot -> entries.filter { it.mealSlot == slot } },
                totals = NutritionMath.dailyTotal(entries.map { it.nutrients() }),
                goal = goal,
                unit = unit,
            )
        }

    fun updateQuantity(entry: DiaryEntryEntity, quantity: Double) {
        viewModelScope.launch { diary.updateQuantity(entry, quantity) }
    }

    fun delete(entry: DiaryEntryEntity) {
        viewModelScope.launch { diary.delete(entry.id) }
    }
}
