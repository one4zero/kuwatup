package com.trenapp.domain

import com.trenapp.data.db.WorkoutSetEntity
import com.trenapp.data.model.Muscle
import com.trenapp.data.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrengthPathTest {
    private val byId = Catalog.byId
    private val day = Plateau.DAY
    private val now = 400 * day

    private var session = 0L
    private fun workout(at: Long, vararg sets: Triple<String, Double, Int>): List<LiftSet> {
        session++
        return sets.map { LiftSet(it.first, it.second, it.third, at * day, session) }
    }

    private fun path(sets: List<LiftSet>, weight: Double = 80.0, at: (Long) -> Double = { weight }) = StrengthPath.of(sets, byId, weight, at, Sex.MALE, now)

    @Test
    fun `ступень внутри уровня`() {
        assertEquals(0, StrengthRank.of(0.9).step)
        assertNull(StrengthRank.of(0.9).stage)
        assertEquals(StrengthLevel.BEGINNER, StrengthRank.of(1.0).level)
        assertEquals(1, StrengthRank.of(1.0).stage)
        assertEquals(2, StrengthRank.of(1 + 1 / 3.0).stage)
        assertEquals(3, StrengthRank.of(1.99).stage)
        assertEquals("Средний\u00a0II", StrengthRank.of(3.5).title)
        assertEquals("Элита", StrengthRank.of(5.0).title)
        assertNull(StrengthRank.of(5.0).next)
        assertEquals(StrengthRank.of(1.0), StrengthRank.of(0.2).next)
        assertEquals(StrengthRank.of(2.0), StrengthRank.of(1.7).next)
    }

    @Test
    fun `место на лестнице и результат переводятся туда и обратно`() {
        listOf("barbell_bench_press", "dumbbell_curl", "deadlift").forEach { id ->
            val steps = StrengthLevels.steps(id, 83.0, Sex.MALE)!!
            listOf(0.5, 1.0, 1.33, 2.67, 4.0, 4.9).forEach { assertEquals(it, StrengthLevels.scoreAt(steps, StrengthLevels.valueAt(steps, it)), 1e-6) }
            assertEquals(steps.last(), StrengthLevels.valueAt(steps, 5.0), 0.0)
        }
    }

    @Test
    fun `взятый уровень после перерыва остаётся`() {
        val old = workout(10, Triple("barbell_bench_press", 100.0, 5), Triple("barbell_back_squat", 130.0, 5), Triple("barbell_row", 80.0, 8))
        val gone = path(old)
        assertNotNull(gone.total)
        assertTrue("за 16 недель подходов нет", gone.now.areas.isEmpty())
        assertNull(gone.goal)
        assertNull(gone.today)

        val back = path(old + workout(395, Triple("barbell_bench_press", 60.0, 5), Triple("barbell_back_squat", 80.0, 5), Triple("barbell_row", 50.0, 8)))
        assertEquals(gone.total!!, back.total!!, 0.0)
        assertEquals(gone.taken, back.taken)
        assertTrue(back.today!! < back.rank!!)
        assertTrue(back.today(StrengthArea.CHEST)!! < back.rank(StrengthArea.CHEST)!!)
        assertTrue("прежнюю ступень возвращают", back.goal!!.back)
        assertEquals("слабее прежнего — новых ступеней нет", 0, back.steps.count { it.sessionId == session })
    }

    @Test
    fun `новая слабая группа общий уровень не роняет`() {
        val strong = workout(10, Triple("barbell_bench_press", 110.0, 5), Triple("barbell_back_squat", 150.0, 5), Triple("barbell_row", 95.0, 5))
        val before = path(strong).total!!
        val after = path(strong + workout(20, Triple("barbell_curl", 15.0, 8)))
        assertEquals(before, after.total!!, 0.0)
        assertTrue(after.line.zipWithNext().all { (a, b) -> b.second >= a.second })
    }

    @Test
    fun `шаги записываются в той тренировке, где их взяли`() {
        val first = workout(300, Triple("barbell_bench_press", 60.0, 5))
        val same = workout(303, Triple("barbell_bench_press", 60.0, 5))
        val up = workout(350, Triple("barbell_bench_press", 85.0, 5))
        val p = path(first + same + up)
        assertEquals(listOf(first[0].sessionId, up[0].sessionId), p.steps.map { it.sessionId })
        assertNull(p.steps[0].before)
        val s = p.steps[1]
        assertTrue(s.isLevel)
        assertEquals(p.steps[0].rank, s.before)
        assertEquals(50 * day, p.wayTo(s))
        assertNull("по одной группе общего уровня нет", p.total)
        // Прошлый вес тела: тот же жим при большем весе — ступень ниже.
        assertTrue(path(first, at = { 110.0 }).steps[0].rank < p.steps[0].rank)
    }

    @Test
    fun `цель достижима тем подходом, который предлагаем`() {
        for (kg in listOf(20.0, 42.5, 60.0, 77.5, 100.0, 140.0)) for (reps in listOf(1, 3, 6, 10, 15)) for (id in listOf("barbell_bench_press", "dumbbell_curl", "barbell_back_squat")) {
            val p = path(workout(390, Triple(id, kg, reps)))
            val g = p.goal ?: continue
            assertTrue(g.target > g.now)
            assertFalse(g.back)
            val (w, r) = g.set!!
            val e = byId.getValue(id)
            assertEquals("$id $kg×$reps", 0.0, (w / e.weightStep) % 1, 1e-9)
            val then = path(workout(390, Triple(id, kg, reps)) + workout(391, Triple(id, w, r)))
            assertTrue("$id $kg×$reps → $w×$r", then.rank(g.area)!! >= g.rank)
            assertTrue(w to r != kg to reps)
        }
    }

    @Test
    fun `в подтягиваниях цель — целые повторы`() {
        for (reps in 1..19) {
            val g = path(workout(390, Triple("pull_up", 0.0, reps))).goal!!
            assertEquals(0.0, g.target % 1, 0.0)
            assertTrue(g.target > reps)
            assertEquals(g.rank, path(workout(390, Triple("pull_up", 0.0, g.target.toInt()))).rank(StrengthArea.BACK))
            assertNull(g.set)
        }
        assertNull(path(workout(390, Triple("pull_up", 0.0, 25))).goal)
    }

    @Test
    fun `цвет группы растёт с уровнем`() {
        val shades = (0..50).map { LevelNotes.shade(it / 10.0) }
        assertTrue(shades.zipWithNext().all { (a, b) -> b > a || a == 1f })
        assertTrue("новый уровень виден сразу", LevelNotes.shade(3.0) - LevelNotes.shade(2.95) > 0.1f)
        val n = LevelNotes(mapOf(StrengthArea.LEGS to 2.0, StrengthArea.CHEST to 3.4))
        assertEquals("Ноги", n.head(n.group(Muscle.CALVES)))
        assertEquals("Любитель I", n.name(n.group(Muscle.GLUTES)))
        assertEquals(Muscle.ABS, n.group(Muscle.ABS))
        assertNull(n.strength[Muscle.LATS])
        assertEquals(19, (StrengthArea.entries.flatMap { it.muscles } + Muscle.ABS + Muscle.OBLIQUES).toSet().size)
    }

    @Test
    fun `блок с двумя тросами считается отдельно`() {
        fun s(id: Long, two: Boolean, kg: Double) = ExerciseSession(id, id * day, listOf(WorkoutSetEntity(sessionId = id, exerciseId = "lat_pulldown", exerciseOrder = 0, setIndex = 0, weight = kg, reps = 10, isDone = true, twoCables = two)), false)
        val list = listOf(s(1, false, 40.0), s(2, true, 60.0), s(3, false, 42.5))
        assertEquals(listOf(1L, 3L), ExerciseSession.sameCables(list).map { it.sessionId })
        assertEquals(listOf(2L), ExerciseSession.sameCables(list.take(2)).map { it.sessionId })
        assertTrue(ExerciseSession.sameCables(emptyList()).isEmpty())
        assertTrue(MonthReports.recordKey("lat_pulldown", true) != MonthReports.recordKey("lat_pulldown", false))
    }
}
