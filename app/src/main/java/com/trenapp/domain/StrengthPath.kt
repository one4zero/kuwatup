package com.trenapp.domain

import com.trenapp.data.model.Muscle
import com.trenapp.data.model.Sex
import com.trenapp.data.repo.Exercise
import com.trenapp.i18n.t
import kotlin.math.ceil

/**
 * Уровень вместе со ступенью внутри него: «Средний II». Уровни берут месяцами, ступени — за недели.
 * @param step 0 — до «Новичка», 3 — «Новичок I», дальше по три ступени на уровень, [TOP] — «Элита»
 */
@JvmInline
value class StrengthRank private constructor(val step: Int) : Comparable<StrengthRank> {
    val level: StrengthLevel? get() = StrengthLevel.entries.getOrNull(step / STAGES - 1)

    /** 1, 2 или 3; null — внутри «Начала» и «Элиты» ступеней нет. */
    val stage: Int? get() = if (step == 0 || step == TOP) null else step % STAGES + 1

    val title: String
        get() {
            val name = level?.title ?: t("Начало~~ниже первого уровня силы")
            return stage?.let { "$name\u00a0${ROMAN[it - 1]}" } ?: name
        }

    /** Следующая ступень; null — выше некуда. */
    val next: StrengthRank? get() = if (step == TOP) null else StrengthRank(if (step == 0) STAGES else step + 1)

    /** Как у [StrengthStanding.score]: с чего ступень начинается. */
    val score: Double get() = step / STAGES.toDouble()

    override fun compareTo(other: StrengthRank): Int = step.compareTo(other.step)

    companion object {
        const val STAGES = 3
        private const val TOP = 15
        private val ROMAN = listOf("I", "II", "III")

        fun of(score: Double): StrengthRank = StrengthRank((score * STAGES + 1e-6).toInt().coerceIn(0, TOP).let { if (it < STAGES) 0 else it })
    }
}

val StrengthStanding.rank: StrengthRank get() = StrengthRank.of(score)

/** Какие мышцы на фигуре показывают уровень группы. */
val StrengthArea.muscles: List<Muscle>
    get() = when (this) {
        StrengthArea.LEGS -> listOf(Muscle.QUADS, Muscle.GLUTES, Muscle.HAMSTRINGS, Muscle.ADDUCTORS, Muscle.ABDUCTORS, Muscle.CALVES)
        StrengthArea.CHEST -> listOf(Muscle.CHEST)
        StrengthArea.BACK -> listOf(Muscle.LATS, Muscle.UPPER_BACK, Muscle.TRAPS, Muscle.LOWER_BACK)
        StrengthArea.SHOULDERS -> listOf(Muscle.FRONT_DELTS, Muscle.SIDE_DELTS, Muscle.REAR_DELTS)
        StrengthArea.ARMS -> listOf(Muscle.BICEPS, Muscle.TRICEPS, Muscle.FOREARMS)
    }

/** Сделанный подход упражнения с нормативом. */
data class LiftSet(val exerciseId: String, val weight: Double, val reps: Int, val startedAt: Long, val sessionId: Long)

/**
 * Ближайшая цель: до какой ступени осталось меньше всего.
 * @param now сейчас и [target] сколько нужно: расчётный максимум в кг или повторы; [from] — откуда считать полоску
 * @param back эту ступень уже брали раньше: её возвращают, а не получают
 * @param set подход, которого хватит: вес и повторы; null — для подтягиваний, там цель и есть подход
 */
data class StrengthGoal(
    val area: StrengthArea,
    val exercise: Exercise,
    val now: Double,
    val from: Double,
    val target: Double,
    val rank: StrengthRank,
    val reps: Boolean,
    val back: Boolean,
    val set: Pair<Double, Int>?,
) {
    val fraction: Float get() = if (target <= from) 1f else ((now - from) / (target - from)).toFloat().coerceIn(0f, 1f)
}

/**
 * Новая ступень группы или общего уровня, взятая на тренировке.
 * @param area null — общий уровень
 * @param before что было до неё; null — первый результат
 * @param exercise чем взяли; у общего уровня его нет
 */
data class StrengthStep(
    val area: StrengthArea?,
    val rank: StrengthRank,
    val before: StrengthRank?,
    val exercise: Exercise?,
    val value: Double,
    val at: Long,
    val sessionId: Long,
) {
    /** Сменился сам уровень, а не ступень внутри него. */
    val isLevel: Boolean get() = before == null || rank.level != before.level
}

/**
 * Путь силы за всё время. Взятый уровень не отнимается: после перерыва он остаётся, а рядом видно, что сейчас.
 * @param now по последним 16 неделям, как и подсказки о застое
 * @param taken лучшее по каждой группе за всё время
 * @param total лучший общий уровень; null — групп пока мало
 * @param steps взятые ступени от старых к новым
 * @param goals ближайшая ступень каждой группы, в которой есть куда расти
 * @param line день и общий уровень на этот день; вниз линия не идёт
 */
class StrengthPath(
    val now: OverallStrength,
    val taken: Map<StrengthArea, Double>,
    val total: Double?,
    val steps: List<StrengthStep>,
    val line: List<Pair<Long, Double>>,
    val goals: List<StrengthGoal>,
) {
    /** Самая близкая из целей. Повтор и килограмм сравниваем одной мерой: на сколько должна вырасти сила. */
    val goal: StrengthGoal? = goals.minByOrNull { g -> if (g.reps) (1 + g.target / 30) / (1 + g.now / 30) else g.target / g.now }

    val rank: StrengthRank? get() = total?.let(StrengthRank::of)

    /** Что сейчас, если это ниже взятого. */
    val today: StrengthRank? get() = StrengthRank.of(now.score).takeIf { now.known && total != null && it < StrengthRank.of(total) }

    fun rank(area: StrengthArea): StrengthRank? = taken[area]?.let(StrengthRank::of)

    /** Группа сейчас слабее, чем была. */
    fun today(area: StrengthArea): StrengthRank? {
        val best = rank(area) ?: return null
        return now.areas.firstOrNull { it.area == area }?.standing?.rank?.takeIf { it < best }
    }

    /** Сколько прошло с того дня, когда группа взяла прошлый уровень. */
    fun wayTo(step: StrengthStep): Long? =
        steps.firstOrNull { it.area == step.area && it.rank.level == step.before?.level && it.at < step.at }?.let { step.at - it.at }

    companion object {
        const val WINDOW = 16 * Plateau.WEEK
        val exercises: List<String> = StrengthArea.entries.flatMap { it.exercises }
        private val areaOf: Map<String, StrengthArea> = StrengthArea.entries.flatMap { a -> a.exercises.map { it to a } }.toMap()

        /**
         * @param sets подходы за всё время, от старых к новым
         * @param weightAt вес тела в тот день: прошлые результаты судим по прошлому весу
         */
        fun of(sets: List<LiftSet>, byId: Map<String, Exercise>, weightKg: Double, weightAt: (Long) -> Double, sex: Sex, now: Long): StrengthPath {
            val taken = LinkedHashMap<StrengthArea, Double>()
            var total: Double? = null
            val steps = ArrayList<StrengthStep>()
            val line = ArrayList<Pair<Long, Double>>()
            sets.groupBy { it.sessionId }.values.forEach { session ->
                val at = session.first().startedAt
                val id = session.first().sessionId
                val weight = weightAt(at)
                val best = session.groupBy { it.exerciseId }.mapNotNull { (ex, list) ->
                    val e = byId[ex] ?: return@mapNotNull null
                    val area = areaOf[ex] ?: return@mapNotNull null
                    StrengthLevels.standing(e, list.map { it.weight to it.reps }, weight, sex)?.let { AreaStrength(area, e, it) }
                }
                if (best.isEmpty()) return@forEach
                StrengthArea.entries.forEach { area ->
                    val b = best.filter { it.area == area }.maxByOrNull { it.standing.score } ?: return@forEach
                    val was = taken[area]
                    if (was != null && b.standing.score <= was) return@forEach
                    taken[area] = b.standing.score
                    val before = was?.let(StrengthRank::of)
                    if (before == null || b.standing.rank > before) steps += StrengthStep(area, b.standing.rank, before, b.exercise, b.standing.value, at, id)
                }
                if (taken.size < OverallStrength.ENOUGH) return@forEach
                val score = taken.values.sum() / taken.size
                val was = total
                if (was != null && score <= was) return@forEach
                total = score
                line += at to score
                val before = was?.let(StrengthRank::of)
                if (before == null || StrengthRank.of(score) > before) steps += StrengthStep(null, StrengthRank.of(score), before, null, score, at, id)
            }
            val recent = sets.filter { it.startedAt >= now - WINDOW }.groupBy { it.exerciseId }
                .mapNotNull { (id, list) -> byId[id]?.let { it to list.map { s -> s.weight to s.reps } } }
            val today = OverallStrength.of(recent, weightKg, sex)
            // Тело стало легче, а сила осталась: по сегодняшнему весу уровень может быть выше прежнего.
            today.areas.forEach { a -> taken[a.area] = maxOf(taken[a.area] ?: 0.0, a.standing.score) }
            if (taken.size >= OverallStrength.ENOUGH) total = maxOf(total ?: 0.0, taken.values.sum() / taken.size)
            return StrengthPath(today, taken, total, steps, line, goals(today, taken, recent.toMap(), weightKg, sex))
        }

        private fun goals(o: OverallStrength, taken: Map<StrengthArea, Double>, sets: Map<Exercise, List<Pair<Double, Int>>>, weightKg: Double, sex: Sex): List<StrengthGoal> =
            o.areas.mapNotNull { a -> goal(a, taken[a.area] ?: 0.0, sets[a.exercise].orEmpty(), StrengthLevels.steps(a.exercise.id, weightKg, sex) ?: return@mapNotNull null) }

        private fun goal(a: AreaStrength, best: Double, sets: List<Pair<Double, Int>>, levels: List<Double>): StrengthGoal? {
            val s = a.standing
            val from = StrengthLevels.valueAt(levels, s.rank.score)
            if (s.reps) {
                // Долей повтора не бывает: ступень та, которую даст ближайшее целое число.
                val need = generateSequence(s.value.toInt() + 1) { it + 1 }.take(40).firstOrNull { rankAt(levels, it.toDouble()) > s.rank } ?: return null
                val rank = rankAt(levels, need.toDouble())
                return StrengthGoal(a.area, a.exercise, s.value, minOf(from, s.value), need.toDouble(), rank, true, best >= rank.score - 1e-6, null)
            }
            val rank = s.rank.next ?: return null
            val target = StrengthLevels.valueAt(levels, rank.score)
            return StrengthGoal(a.area, a.exercise, s.value, from, target, rank, false, best >= rank.score - 1e-6, enough(target, sets, a.exercise.weightStep))
        }

        private fun rankAt(levels: List<Double>, value: Double) = StrengthRank.of(StrengthLevels.scoreAt(levels, value))

        /** Подход, похожий на лучший: ещё повтор-другой с тем же весом, а если этого мало — вес побольше. */
        private fun enough(target: Double, sets: List<Pair<Double, Int>>, step: Double): Pair<Double, Int>? {
            val (w, r) = sets.filter { it.second in 1..StrengthLevels.MAX_REPS }.maxByOrNull { Plateau.e1rm(it.first, it.second) } ?: return null
            (r + 1..minOf(r + 2, 12)).firstOrNull { r > 1 && Plateau.e1rm(w, it) >= target - 1e-9 }?.let { return w to it }
            val reps = if (r == 1) 1 else r.coerceIn(3, 10)
            val by = step.takeIf { it > 0 } ?: 2.5
            val need = target / (Plateau.e1rm(1.0, reps))
            return ceil(need / by - 1e-9) * by to reps
        }
    }
}

/**
 * Подписи к фигуре: дайджест тренировки ставит проценты мышц, экран уровня — уровни групп.
 */
interface FigureNotes {
    /** Цвет мышц, от 0 до 1; кого нет, тот не закрашен. */
    val strength: Map<Muscle, Float>
    /** Кого подписать, от главного к второстепенному, и доля в процентах. */
    val percents: List<Pair<Muscle, Int>>
    /** Кого должно быть видно, когда фигура встанет. */
    val look: Map<Muscle, Float> get() = percents.associate { (m, p) -> m to p / 100f }
    /** Всё, что на фигуре, словами. */
    val spoken: String

    /** Достойна ли мышца своей линии. */
    fun leads(m: Muscle): Boolean
    /** Крупная строка подписи; null — процент. */
    fun head(m: Muscle): String? = null
    fun name(m: Muscle): String = m.title
    /** Мышцы, у которых одна подпись на всех, сводятся к одной из них. */
    val group: ((Muscle) -> Muscle)? get() = null
}

/**
 * Уровни групп на фигуре: чем выше уровень, тем темнее красный. У группы одна подпись.
 * @param scores взятые уровни, как у [StrengthStanding.score]
 * @param fresh группы, которые только что выросли: фигура встанет ими к зрителю
 */
data class LevelNotes(val scores: Map<StrengthArea, Double>, val fresh: Set<StrengthArea> = emptySet()) : FigureNotes {
    private val spots = scores.keys.associateBy { it.muscles.first() }

    override val strength: Map<Muscle, Float> = scores.flatMap { (a, s) -> a.muscles.map { it to shade(s) } }.toMap()
    override val percents: List<Pair<Muscle, Int>> = scores.entries.sortedByDescending { it.value }.map { it.key.muscles.first() to (it.value * 20).toInt() }
    override val look: Map<Muscle, Float> = scores.keys.filter { fresh.isEmpty() || it in fresh }.flatMap { a -> a.muscles.map { it to 1f / a.muscles.size } }.toMap()
    override val spoken: String get() = scores.entries.joinToString(", ") { (a, s) -> "${a.title}: ${StrengthRank.of(s).title}" }

    override fun leads(m: Muscle) = true
    override fun head(m: Muscle): String? = spots[m]?.title
    /** С обычным пробелом: в узком поле ступень встаёт второй строкой. */
    override fun name(m: Muscle): String = spots[m]?.let { StrengthRank.of(scores.getValue(it)).title.replace("\u00a0", " ") }.orEmpty()
    override val group: (Muscle) -> Muscle get() = { m -> scores.keys.firstOrNull { m in it.muscles }?.muscles?.first() ?: m }

    companion object {
        private val SHADES = floatArrayOf(0.06f, 0.2f, 0.38f, 0.62f, 0.85f, 1f)

        /** Новый уровень виден сразу, рост внутри уровня — чуть-чуть. */
        fun shade(score: Double): Float {
            val i = score.toInt().coerceIn(0, SHADES.lastIndex)
            val next = SHADES.getOrNull(i + 1) ?: return SHADES[i]
            return SHADES[i] + (next - SHADES[i]) * 0.3f * (score - i).toFloat()
        }
    }
}
