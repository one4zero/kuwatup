package com.trenapp.domain

import com.trenapp.i18n.low
import com.trenapp.i18n.percent
import com.trenapp.i18n.t
import com.trenapp.data.model.Muscle
import com.trenapp.data.model.TrackType
import com.trenapp.data.repo.WorkoutResult

/** Куда ушла нагрузка тренировки: доли мышц в процентах и насколько каждая близка к самой нагруженной. */
class WorkoutDigest(load: Map<Muscle, Double>) : FigureNotes {
    private val worked = load.toList()
        .filter { (m, v) -> m != Muscle.CARDIO && v > 0 }
        .sortedWith(compareByDescending<Pair<Muscle, Double>> { it.second }.thenBy { it.first.ordinal })

    /** Целые проценты, от большего к меньшему; в сумме ровно 100. */
    override val percents: List<Pair<Muscle, Int>> = whole(worked)

    /** 1 — самая нагруженная мышца этой тренировки. */
    override val strength: Map<Muscle, Float> = worked.associate { (m, v) -> m to (v / worked.first().second).toFloat() }

    /** Подписываем мышцы, получившие хотя бы половину нагрузки самой загруженной. */
    override fun leads(m: Muscle) = (strength[m] ?: 0f) >= DigestLayout.SHARE - 1e-4f

    override val spoken: String get() = t("Куда ушла нагрузка: ") + percents.joinToString(", ") { (m, p) -> "${m.title.low()} ${percent(p)}" }

    val isEmpty: Boolean get() = worked.isEmpty()

    companion object {
        /** Кардио не считаем, как и на карте мышц за неделю. */
        fun of(r: WorkoutResult): WorkoutDigest = WorkoutDigest(
            Cooldown.load(
                r.exercises.filter { it.exercise.trackType != TrackType.CARDIO }
                    .map { Triple(it.exercise.primary, it.exercise.secondary, it.sets.size) },
            ),
        )

        /** Округление по наибольшему остатку: иначе сумма гуляет от 97 до 103. */
        private fun whole(worked: List<Pair<Muscle, Double>>): List<Pair<Muscle, Int>> {
            val sum = worked.sumOf { it.second }
            if (sum <= 0) return emptyList()
            val exact = worked.map { it.second * 100 / sum }
            val floor = exact.map { it.toInt() }
            val lucky = exact.indices.sortedByDescending { exact[it] - floor[it] }.take(100 - floor.sum()).toSet()
            return worked.mapIndexed { i, (m, _) -> m to floor[i] + if (i in lucky) 1 else 0 }
                .sortedWith(compareByDescending<Pair<Muscle, Int>> { it.second }.thenBy { it.first.ordinal })
        }
    }
}
