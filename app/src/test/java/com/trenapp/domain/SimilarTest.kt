package com.trenapp.domain

import com.trenapp.data.db.WorkoutSessionEntity
import com.trenapp.data.db.WorkoutSetEntity
import com.trenapp.data.model.BodyPart
import com.trenapp.data.model.Equipment
import com.trenapp.data.model.Level
import com.trenapp.data.model.Mechanic
import com.trenapp.data.model.Muscle
import com.trenapp.data.model.TrackType
import com.trenapp.data.repo.ActiveWorkout
import com.trenapp.data.repo.Exercise
import com.trenapp.data.repo.WorkoutExercise
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SimilarTest {
    private fun JSONArray?.muscles() = if (this == null) emptyList() else (0 until length()).map { Muscle.valueOf(getString(it)) }

    /** Настоящий каталог приложения: проверяем то, что увидит человек. */
    private val all: List<Exercise> = run {
        val file = listOf("src/main/assets/data/exercises.json", "app/src/main/assets/data/exercises.json").map(::File).first { it.exists() }
        val items = JSONObject(file.readText()).getJSONArray("exercises")
        (0 until items.length()).map { items.getJSONObject(it) }.map { o ->
            Exercise(
                o.getString("id"), o.getString("name"), BodyPart.valueOf(o.getString("bodyPart")),
                o.getJSONArray("primary").muscles(), o.optJSONArray("secondary").muscles(),
                Equipment.valueOf(o.getString("equipment")), Mechanic.valueOf(o.getString("mechanic")),
                Level.valueOf(o.optString("level", "BEGINNER")), TrackType.valueOf(o.optString("track", "WEIGHT_REPS")),
                8, 12, 2.5, emptyList(), emptyList(), emptyList(), isCustom = false, highImpact = o.optBoolean("highImpact", false),
            )
        }
    }

    private fun ids(id: String) = all.first { it.id == id }.let { e -> Similar.of(e, HomeKit.swaps(e, all, Setup())).map { it.exercise.id } }

    @Test
    fun `bench press is replaced by other presses first`() {
        val list = ids("barbell_bench_press")
        assertEquals(setOf("dumbbell_bench_press", "machine_chest_press"), list.take(2).toSet())
        assertTrue("push_up" in list)
        assertFalse("overhead_press" in list)
    }

    @Test
    fun `the same machine twin and squat family are found`() {
        assertEquals(setOf("seated_calf_raise", "leg_press_calf_raise"), ids("standing_calf_raise").toSet())
        assertTrue("leg_press" in ids("barbell_back_squat"))
        assertTrue("lat_pulldown" in ids("pull_up"))
        // Главная мышца та же, хотя движение другое.
        assertTrue("lat_pulldown" in ids("straight_arm_pulldown"))
    }

    @Test
    fun `nothing is invented when there is no close match`() {
        assertEquals(emptyList<String>(), ids("hip_adduction"))
        assertEquals(emptyList<String>(), ids("dumbbell_shrug"))
    }

    @Test
    fun `cardio is offered only cardio of the same kind`() {
        assertEquals(setOf("treadmill_incline_walk", "rowing_machine", "elliptical"), ids("stationary_bike").toSet())
        assertTrue(ids("burpee").none { it == "elliptical" })
        all.filter { it.bodyPart != BodyPart.CARDIO }.forEach { e ->
            assertTrue(e.id, Similar.of(e, all).none { it.exercise.bodyPart == BodyPart.CARDIO || it.exercise.id == e.id })
        }
    }

    private fun we(order: Int, vararg doneAt: Long?) = WorkoutExercise(
        all[order], order,
        doneAt.mapIndexed { i, at ->
            WorkoutSetEntity(id = order * 10L + i, sessionId = 1, exerciseId = all[order].id, exerciseOrder = order, setIndex = i, isDone = at != null, completedAt = at)
        },
        8, 12, 90,
    )

    @Test
    fun `the exercise number follows the order they were started in, not the place in the list`() {
        // Сделали 1-е и 7-е, теперь выбрали 6-е: для человека оно третье.
        val w = ActiveWorkout(
            WorkoutSessionEntity(id = 1, ruTitle = "День", startedAt = 0),
            listOf(we(0, 100, 200), we(1, null), we(2, null), we(3, null), we(4, null), we(5, null, null), we(6, 300), we(7, null)),
        )
        assertEquals(3, w.ordinal(w.exercises[5]))
        assertEquals(2, w.ordinal(w.exercises[6]))
        // К начатому и отложенному вернулись после двух сделанных: оно третье, а не первое.
        val back = w.copy(exercises = w.exercises.map { if (it.order == 0) we(0, 100, null) else if (it.order == 3) we(3, 250) else it })
        assertEquals(3, back.ordinal(back.exercises[0]))
        // А следующее новое — четвёртое: начатое тоже в счёте.
        assertEquals(4, back.ordinal(back.exercises[5]))
    }

    @Test
    fun `a skipped exercise is out of the count and can come back`() {
        val session = WorkoutSessionEntity(id = 1, ruTitle = "День", startedAt = 0)
        val w = ActiveWorkout(session, listOf(we(0, 100, 200).copy(closed = true), we(1, null, null).copy(closed = true), we(2, null, null)))
        assertTrue(w.exercises[1].isSkipped)
        assertEquals(listOf(0, 2), w.active.map { it.order })
        assertEquals(4, w.totalSets)
        assertEquals(2, w.current?.order)
        assertEquals(2, w.ordinal(w.exercises[2]))
        // Осталось только пропущенное: тренировку можно завершать.
        val rest = w.copy(exercises = listOf(w.exercises[0], w.exercises[1]))
        assertTrue(rest.allFinished)
        assertEquals(rest.totalSets, rest.doneSets)
        // Вернули: снова в счёте. Начатое пропущенным не бывает.
        assertEquals(false, w.exercises[1].copy(closed = false).isSkipped)
        assertEquals(false, we(1, 100, null).copy(closed = true).isSkipped)
        // Пропустили всё, ничего не сделав: сделанной такая тренировка не считается.
        assertEquals(false, ActiveWorkout(session, listOf(we(0, null).copy(closed = true))).allFinished)
    }

    @Test
    fun `the exercise open on the screen is the current one everywhere`() {
        val w = ActiveWorkout(WorkoutSessionEntity(id = 1, ruTitle = "День", startedAt = 0), listOf(we(0, 100, null), we(1, null), we(2, null, null)))
        assertEquals(0, w.current?.order)
        assertEquals(2, w.copy(focus = 2).current?.order)
        assertEquals(2, w.copy(focus = 2).upNext?.order)
        // Все его подходы отмечены: следующий подход уже у другого.
        val full = w.copy(exercises = listOf(we(0, null), we(1, null), we(2, 100, 200)), focus = 2)
        assertEquals(2, full.current?.order)
        assertEquals(0, full.upNext?.order)
    }

    @Test
    fun `skipping the warm-up or the cool-down is kept next to the closed exercises`() {
        val s = WorkoutSessionEntity(id = 1, ruTitle = "День", startedAt = 0, closedExercises = "-1,0,3")
        val both = s.withSkip(WorkoutSessionEntity.SKIP_WARMUP, true).withSkip(WorkoutSessionEntity.SKIP_COOLDOWN, true)
        assertTrue(both.warmupSkipped && both.cooldownSkipped)
        assertEquals(setOf(-1, 0, 3), both.closedOrders)
        // Завершили ещё одно упражнение: пропуски на месте.
        val more = both.copy(closedExercises = both.closedText(both.closedOrders + 4))
        assertTrue(more.warmupSkipped && more.cooldownSkipped)
        assertEquals(setOf(-1, 0, 3, 4), more.closedOrders)
        val back = more.withSkip(WorkoutSessionEntity.SKIP_COOLDOWN, false)
        assertTrue(back.warmupSkipped && !back.cooldownSkipped)
        assertEquals("", s.copy(closedExercises = "").withSkip(WorkoutSessionEntity.SKIP_WARMUP, true).withSkip(WorkoutSessionEntity.SKIP_WARMUP, false).closedExercises)
    }
}
