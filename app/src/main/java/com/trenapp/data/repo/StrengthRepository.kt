package com.trenapp.data.repo

import com.trenapp.data.db.BodyMetricDao
import com.trenapp.data.db.ExerciseDao
import com.trenapp.data.db.WorkoutDao
import com.trenapp.data.prefs.ProfileStore
import com.trenapp.data.repo.ExerciseRepository.Companion.toModel
import com.trenapp.domain.StrengthPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

/** Уровень силы за всё время: взятые ступени, что сейчас и ближайшая цель. Считается по обычным записям. */
class StrengthRepository(workoutDao: WorkoutDao, exerciseDao: ExerciseDao, bodyDao: BodyMetricDao, store: ProfileStore) {
    private val exercises: Flow<Map<String, Exercise>> = exerciseDao.observeAllIncludingArchived()
        .map { list -> list.filter { it.id in StrengthPath.exercises }.associate { it.id to it.toModel() } }

    val path: Flow<StrengthPath> = combine(workoutDao.observeLifts(StrengthPath.exercises), exercises, store.profile, bodyDao.observeWeights()) { sets, byId, p, weights ->
        val days = weights.mapNotNull { m -> m.weight?.let { m.epochDay to it } }.sortedBy { it.first }
        val zone = ZoneId.systemDefault()
        StrengthPath.of(
            sets, byId, p.weightKg,
            weightAt = { at ->
                val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
                (days.lastOrNull { it.first <= day } ?: days.firstOrNull())?.second ?: p.weightKg
            },
            sex = p.sex,
            now = System.currentTimeMillis(),
        )
    }.flowOn(Dispatchers.Default)
}
