package com.trenapp.domain

import com.trenapp.data.model.Accent
import com.trenapp.data.model.BodyPart
import com.trenapp.data.model.Mechanic
import com.trenapp.data.model.Muscle
import com.trenapp.data.repo.Exercise

/** @param more упражнения, которым в этот день достаётся на подход больше */
internal class AccentWeek(val days: List<List<Exercise>>, val more: List<Set<String>>)

/**
 * Акцент: по одному упражнению на нужную половину тела в день, а чтобы тренировка не разрослась, уходит одно изолирующее
 * на другую половину: из этого же дня, а при делении на верх и низ — из дня другой половины. Базовые на другую половину не
 * убираем никогда, и ни одна мышца не остаётся без поддерживающего объёма.
 *
 * @param sets сколько подходов у каждого упражнения дня
 */
internal class AccentPlan(private val accent: Accent, private val sets: (List<Exercise>) -> List<Int>) {

    /**
     * @param extra что добавить в каждый день, по порядку
     * @param own в какие дни акцент вообще просится
     * @param abs чем добавить пресс, если он тоже в акценте
     */
    fun apply(days: List<List<Exercise>>, extra: List<List<Exercise>>, own: List<Boolean>, abs: List<Exercise>): AccentWeek {
        val plan = days.map { it.toMutableList() }
        val more = MutableList(days.size) { emptySet<String>() }
        plan.forEachIndexed { i, day ->
            if (!own[i]) return@forEachIndexed
            // Ягодицам уже хватает, а упражнение на них просится: жим ногами уступает место, квадрицепсу его подходы не нужны.
            if (extra[i].any { it !in day && tooManyGlutes(plan, day, it) }) {
                day.drop(1).firstOrNull { it.id in SPARE && direct(plan, Muscle.QUADS) - setsOf(day, it) >= QUADS }?.let { spare ->
                    val at = day.indexOf(spare)
                    val was = glutes(plan)
                    day.remove(spare)
                    // Обмен честный: ягодицам не меньше прежнего. Нечем заменить — жим остаётся.
                    val glute = extra[i].firstOrNull {
                        it !in day && it.mechanic == Mechanic.COMPOUND && Muscle.GLUTES in it.primary && !tooManyGlutes(plan, day, it, maxOf(ENOUGH, was))
                    }
                    if (glute != null) put(day, glute) else day.add(at, spare)
                }
            }
            val add = extra[i].firstOrNull { it !in day && !tooManyGlutes(plan, day, it) }
            if (add == null) {
                // Новичку без снаряжения добавить бывает нечего: тогда лишний подход тому, что уже стоит.
                // Подход «на каждую ногу» — это уже два, их не трогаем.
                more[i] = setOfNotNull(day.firstOrNull { it.bodyPart in mine && it.id !in HomeKit.sided && !tooManyGlutes(plan, day, it) }?.id)
                return@forEachIndexed
            }
            put(day, add)
        }
        // Добавить оказалось нечего — и у другой половины не отнимаем.
        if (plan.indices.any { own[it] && plan[it].size > days[it].size }) plan.forEachIndexed { i, day ->
            if (own[i] && day.size <= days[i].size) return@forEachIndexed
            val out = day.filter { it.mechanic == Mechanic.ISOLATION && it.bodyPart in other }
            val last = out.lastOrNull { kept(plan, day, it) } ?: return@forEachIndexed
            // Если уж убирать, то сначала шраги и отведение: им хватает работы в тягах и приседаниях.
            day.remove(out.last { e -> e == last || (e.primary.any { it in FIRST_OUT } && !(accent.legs && Muscle.GLUTES in e.primary)) })
        }
        if (accent == Accent.LOWER_ABS) addAbs(plan, more, abs)
        return AccentWeek(plan, more)
    }

    private val mine = if (accent.legs) LOWER else UPPER
    private val other = if (accent.legs) UPPER else LOWER

    /** Базовое — пока есть силы, сразу после первого; изолирующее — после остальных. */
    private fun put(day: MutableList<Exercise>, e: Exercise) {
        if (e.mechanic == Mechanic.COMPOUND) day.add(1.coerceAtMost(day.size), e) else day.add(e)
    }

    /** Пресс — в те дни, где его нет: в двух, если там есть место. Нет таких — по лишнему подходу тому, что уже стоит. */
    private fun addAbs(plan: List<MutableList<Exercise>>, more: MutableList<Set<String>>, abs: List<Exercise>) {
        val free = plan.filter { day -> day.size < LONG && day.none { Muscle.ABS in it.primary } }
            // Боковая планка — тоже корпус: лучше день, где его нет совсем.
            .sortedWith(compareBy({ day -> day.any { Muscle.OBLIQUES in it.primary } }, { it.size })).take(2)
        var added = 0
        free.forEach { day ->
            if (direct(plan, Muscle.ABS) >= ABS) return@forEach
            // Каждый раз другое: сначала то, чего на неделе ещё нет.
            val e = abs.minByOrNull { a -> plan.count { a in it } } ?: return@forEach
            day.add(e)
            added++
        }
        if (added == 0 && direct(plan, Muscle.ABS) < ABS) plan.forEachIndexed { i, day -> more[i] = more[i] + day.filter { Muscle.ABS in it.primary }.map { it.id } }
    }

    private fun setsOf(day: List<Exercise>, e: Exercise): Int = sets(day)[day.indexOf(e)]

    /** Подходы в неделю, где мышца главная. */
    private fun direct(plan: List<List<Exercise>>, m: Muscle): Int =
        plan.sumOf { day -> day.zip(sets(day)).sumOf { (e, n) -> if (m in e.primary) n else 0 } }

    /** Без [e] его мышцам всё ещё хватает подходов в неделю. */
    private fun kept(plan: List<List<Exercise>>, day: List<Exercise>, e: Exercise): Boolean {
        val n = setsOf(day, e)
        val week = Cooldown.load(plan.flatMap { d -> d.zip(sets(d)).map { (x, k) -> Triple(x.primary, x.secondary, k) } })
        // Разгибание спины нагружает и ягодицы: при акценте на них оно своё.
        if (accent.legs && Muscle.GLUTES in e.primary) return false
        // Жимы, тяги и сгибания ног их задевают, но своё упражнение остаётся всегда.
        if (LEFT.any { (m, least) -> m in e.primary && direct(plan, m) - n < least }) return false
        return e.primary.all { (week[it] ?: 0.0) - n >= KEEP }
    }

    /** Больше двадцати с небольшим прямых подходов в неделю мышце уже не помогают, только дольше восстанавливаться. */
    private fun tooManyGlutes(plan: List<List<Exercise>>, day: List<Exercise>, e: Exercise, limit: Double = ENOUGH): Boolean {
        if (Muscle.GLUTES !in e.primary) return false
        if (e in day) return glutes(plan) + glutes(e) > limit
        // Сколько подходов выйдет, зависит от места в дне: ставим на пробу.
        val tried = day.toMutableList().also { put(it, e) }
        return glutes(plan.map { if (it === day) tried else it }) > limit
    }

    private fun glutes(plan: List<List<Exercise>>): Double = plan.sumOf { d -> d.zip(sets(d)).sumOf { (x, n) -> glutes(x) * n } }

    /** Отведение растит только верх ягодичной: его подход — половина. */
    private fun glutes(e: Exercise): Double = when {
        Muscle.GLUTES !in e.primary -> 0.0
        Muscle.ABDUCTORS in e.primary -> 0.5
        else -> 1.0
    }

    private companion object {
        val LOWER = setOf(BodyPart.LEGS, BodyPart.GLUTES)
        val UPPER = setOf(BodyPart.CHEST, BodyPart.BACK, BodyPart.SHOULDERS, BodyPart.ARMS)

        val FIRST_OUT = setOf(Muscle.TRAPS, Muscle.ABDUCTORS)

        /** Что уступает место упражнению на ягодицы: второе-третье приседание за день. */
        val SPARE = setOf("leg_press", "hack_squat")
        const val KEEP = 4.0

        /** Сколько прямых подходов в неделю остаётся мышце, даже если другим упражнениям она помогает. */
        val LEFT = mapOf(Muscle.BICEPS to 2, Muscle.TRICEPS to 2, Muscle.CALVES to 4, Muscle.HAMSTRINGS to 5)
        const val ENOUGH = 21.0

        /** Столько прямых подходов квадрицепсу остаётся в любом случае. */
        const val QUADS = 8

        /** И прессу больше ни к чему. */
        const val ABS = 12

        /** Длиннее этого день не делаем. */
        const val LONG = 8
    }
}
