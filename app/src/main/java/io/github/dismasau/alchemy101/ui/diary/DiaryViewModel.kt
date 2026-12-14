package io.github.dismasau.alchemy101.ui.diary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.local.DiaryEntryEntity
import io.github.dismasau.alchemy101.data.local.GoalEntity
import io.github.dismasau.alchemy101.data.repo.DiaryRepository
import io.github.dismasau.alchemy101.data.repo.GoalRepository
import io.github.dismasau.alchemy101.data.repo.SettingsRepository
import io.github.dismasau.alchemy101.domain.EnergyUnit
import io.github.dismasau.alchemy101.domain.MealSlot
import io.github.dismasau.alchemy101.domain.Nutrients
import io.github.dismasau.alchemy101.domain.NutritionMath
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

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
) : ViewModel() {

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
