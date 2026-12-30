package com.trenapp.domain

import com.trenapp.i18n.k
import com.trenapp.data.model.Accent
import com.trenapp.data.model.Goal

/** Место в дне: берётся первое упражнение из списка, которое есть и ещё не стоит в этот день. */
internal class Slot(vararg val ids: String, val beginner: List<String>? = null)

/** Что нагружает день: от этого зависит, какие интервалы ставить в конец. */
internal enum class DayKind { UPPER, LOWER, FULL }

/**
 * @param lower что добавить в этот день при акценте на ноги и ягодицы, по порядку
 * @param upper то же при акценте на верх
 */
internal class DayTemplate(
    val name: String,
    val focus: String,
    val slots: List<Slot>,
    val kind: DayKind,
    val lower: List<String> = emptyList(),
    val upper: List<String> = emptyList(),
) {
    fun extra(accent: Accent): List<String> = when (accent) {
        Accent.EVEN -> emptyList()
        Accent.LOWER, Accent.LOWER_ABS -> lower
        Accent.UPPER -> upper
    }
}

/** Дни для зала. */
internal object GymDays {
    private fun s(vararg ids: String) = Slot(*ids)
    private fun s(ids: List<String>, beginner: List<String>) = Slot(*ids.toTypedArray(), beginner = beginner)

    /** Икры раз — стоя, раз — в жиме ногами: прямая нога растит их заметно лучше, чем подъёмы сидя. */
    private val calves = arrayOf("standing_calf_raise", "leg_press_calf_raise", "seated_calf_raise")
    private val calvesPress = arrayOf("leg_press_calf_raise", "standing_calf_raise", "seated_calf_raise")

    /** @param two тренировок всего две: руки делим между ними, иначе бицепсу или трицепсу не достанется ничего */
    private fun fullA(two: Boolean) = DayTemplate(
        k("Всё тело А"), k("Ноги, грудь, спина, плечи"),
        listOf(
            s(listOf("barbell_back_squat", "leg_press"), beginner = listOf("goblet_squat", "leg_press")),
            s("barbell_bench_press", "dumbbell_bench_press", "machine_chest_press"),
            s("lat_pulldown", "pull_up"),
            s("seated_dumbbell_press"),
            s("seated_leg_curl", "lying_leg_curl"),
            s(*calves),
            if (two) s("dumbbell_curl", "hammer_curl") else s("overhead_cable_extension", "triceps_pushdown"),
        ),
        DayKind.FULL,
        lower = listOf("hip_thrust", "hip_abduction", "hip_adduction"),
        upper = listOf("lateral_raise", "dumbbell_curl"),
    )
    private fun fullB(two: Boolean) = DayTemplate(
        k("Всё тело Б"), k("Задняя поверхность бедра, спина, грудь"),
        listOf(
            s("romanian_deadlift", "dumbbell_romanian_deadlift"),
            s("incline_dumbbell_press", "incline_barbell_press"),
            s("seated_cable_row", "dumbbell_row"),
            s("leg_press", "hack_squat"),
            s("cable_crunch", "crunch"),
            if (two) s("overhead_cable_extension", "triceps_pushdown") else s("dumbbell_curl", "hammer_curl"),
            s("lateral_raise"),
        ),
        DayKind.FULL,
        lower = if (two) listOf("bulgarian_split_squat", "walking_lunge", "hip_abduction") else listOf("hip_abduction", "cable_hip_abduction", "hip_adduction"),
        upper = listOf("triceps_pushdown", "face_pull"),
    )

    /** @param strength силе нужен второй присед за неделю, и первым; остальным вместо него — работа на каждую ногу */
    private fun fullC(strength: Boolean) = DayTemplate(
        k("Всё тело В"), k("Ноги, ягодицы, спина, грудь"),
        listOf(
            if (strength) s(listOf("hack_squat", "leg_press"), beginner = listOf("leg_press")) else s("hip_thrust", "glute_bridge"),
            s("dumbbell_row", "chest_supported_row"),
            s("machine_chest_press", "dumbbell_bench_press"),
            if (strength) s("hip_thrust", "glute_bridge") else s(listOf("bulgarian_split_squat", "walking_lunge"), beginner = listOf("walking_lunge", "dumbbell_step_up")),
            s(listOf("hanging_leg_raise", "crunch"), beginner = listOf("triceps_pushdown")),
            s(*calvesPress),
            s("hammer_curl"),
        ),
        DayKind.FULL,
        lower = listOf("hip_adduction", "cable_kickback", "hyperextension"),
        upper = listOf("lateral_raise", "triceps_pushdown", "face_pull"),
    )

    private val upperA = DayTemplate(
        k("Верх А"), k("Грудь, спина, плечи, руки"),
        listOf(
            s("barbell_bench_press", "dumbbell_bench_press"),
            s(listOf("barbell_row", "chest_supported_row"), beginner = listOf("chest_supported_row", "seated_cable_row")),
            s("lat_pulldown"),
            s("seated_dumbbell_press"),
            s(listOf("lateral_raise"), beginner = listOf("triceps_pushdown")),
            s("barbell_curl", "dumbbell_curl"),
            s("triceps_pushdown"),
        ),
        DayKind.UPPER,
        upper = listOf("triceps_pushdown", "cable_crossover"),
    )
    private val lowerA = DayTemplate(
        k("Низ А"), k("Квадрицепс, задняя поверхность бедра, икры"),
        listOf(
            s(listOf("barbell_back_squat", "leg_press"), beginner = listOf("leg_press", "goblet_squat")),
            s("romanian_deadlift", "dumbbell_romanian_deadlift"),
            s(listOf("leg_press", "hack_squat"), beginner = listOf("leg_extension")),
            s("seated_leg_curl", "lying_leg_curl"),
            s(*calves),
            s(listOf("hanging_leg_raise", "crunch"), beginner = listOf("cable_crunch", "crunch")),
            s("hip_adduction"),
        ),
        DayKind.LOWER,
        lower = listOf("hip_thrust", "cable_hip_abduction", "cable_kickback", "hip_adduction"),
    )

    /** @param strength силе жим лёжа и присед нужны дважды в неделю, и первыми */
    private fun upperB(strength: Boolean) = DayTemplate(
        k("Верх Б"), k("Спина, грудь, плечи, руки"),
        listOf(
            if (strength) s("barbell_bench_press", "dumbbell_bench_press") else s("incline_dumbbell_press", "incline_barbell_press"),
            s(listOf("pull_up", "lat_pulldown"), beginner = listOf("lat_pulldown")),
            s("seated_cable_row", "dumbbell_row"),
            if (strength) s("incline_dumbbell_press", "machine_chest_press") else s("machine_chest_press", "dumbbell_bench_press"),
            s(listOf("face_pull", "rear_delt_fly"), beginner = listOf("dumbbell_curl")),
            s("overhead_cable_extension", "overhead_dumbbell_extension"),
            s("hammer_curl"),
        ),
        DayKind.UPPER,
        upper = listOf("overhead_cable_extension", "lateral_raise"),
    )

    /** @param strength см. [upperB] */
    private fun lowerB(strength: Boolean) = DayTemplate(
        k("Низ Б"), k("Ягодицы, задняя поверхность бедра, квадрицепс"),
        listOf(
            if (strength) s(listOf("front_squat", "hack_squat"), beginner = listOf("leg_press")) else s("hip_thrust", "glute_bridge"),
            if (strength) s("hip_thrust", "glute_bridge") else s(listOf("bulgarian_split_squat", "walking_lunge"), beginner = listOf("walking_lunge", "dumbbell_step_up")),
            s(listOf("leg_extension"), beginner = listOf("lying_leg_curl", "seated_leg_curl")),
            s(listOf("lying_leg_curl", "seated_leg_curl"), beginner = calvesPress.toList()),
            s(calvesPress.toList(), beginner = listOf("crunch", "plank")),
            s(listOf("cable_crunch", "plank"), beginner = listOf("hip_abduction")),
            s("hip_abduction"),
        ),
        DayKind.LOWER,
        lower = listOf("cable_kickback", "hyperextension", "hip_adduction"),
    )

    private val push = DayTemplate(
        k("Толкай"), k("Грудь, плечи, трицепс"),
        listOf(
            s("barbell_bench_press", "dumbbell_bench_press"),
            s("incline_dumbbell_press"),
            s(listOf("overhead_press", "seated_dumbbell_press"), beginner = listOf("seated_dumbbell_press")),
            s("lateral_raise"),
            s("triceps_pushdown"),
            s("overhead_cable_extension", "overhead_dumbbell_extension"),
            s(*calves),
        ),
        DayKind.UPPER,
        upper = listOf("pec_deck", "cable_crossover"),
    )
    private val pull = DayTemplate(
        k("Тяни"), k("Спина, задняя дельта, бицепс"),
        listOf(
            s(listOf("pull_up", "lat_pulldown"), beginner = listOf("lat_pulldown")),
            s(listOf("barbell_row", "chest_supported_row"), beginner = listOf("chest_supported_row")),
            s("seated_cable_row", "dumbbell_row"),
            s("face_pull"),
            s("barbell_curl", "dumbbell_curl"),
            s("hammer_curl"),
            s("rear_delt_fly", "reverse_pec_deck"),
        ),
        DayKind.UPPER,
        upper = listOf("rear_delt_fly", "cable_lateral_raise"),
    )
    private val legs = DayTemplate(
        k("Ноги"), k("Квадрицепс, ягодицы, задняя поверхность бедра"),
        listOf(
            s(listOf("barbell_back_squat", "leg_press"), beginner = listOf("leg_press")),
            s("romanian_deadlift", "dumbbell_romanian_deadlift"),
            s(listOf("leg_press", "hack_squat"), beginner = listOf("leg_extension")),
            s("seated_leg_curl", "lying_leg_curl"),
            s(*calves),
            s(listOf("hanging_leg_raise", "crunch"), beginner = listOf("cable_crunch", "crunch")),
            s("hip_adduction"),
        ),
        DayKind.LOWER,
        lower = listOf("hip_thrust", "cable_hip_abduction", "cable_kickback", "hip_adduction"),
    )

    /** @param only второго такого дня на неделе нет, и буква ни к чему */
    private fun pushB(only: Boolean) = DayTemplate(
        if (only) k("Толкай") else k("Толкай Б"), k("Плечи, грудь, трицепс"),
        listOf(
            s(listOf("overhead_press", "seated_dumbbell_press"), beginner = listOf("seated_dumbbell_press")),
            s("incline_barbell_press", "incline_dumbbell_press"),
            s("dumbbell_bench_press", "machine_chest_press"),
            s("cable_lateral_raise", "lateral_raise"),
            s(listOf("skull_crusher", "overhead_dumbbell_extension"), beginner = listOf("overhead_cable_extension")),
            s("pec_deck", "dumbbell_fly"),
            s("side_plank"),
        ),
        DayKind.UPPER,
        upper = listOf("triceps_pushdown", "push_up"),
    )

    /** @param strength становая нужна силе; остальным перед днём ног она только забирает силы у спины и бёдер */
    private fun pullB(strength: Boolean): DayTemplate {
        val rear = s("reverse_pec_deck", "rear_delt_fly")
        val curl = s(listOf("incline_dumbbell_curl", "dumbbell_curl"), beginner = listOf("dumbbell_curl"))
        return DayTemplate(
            k("Тяни Б"), k("Спина, трапеции, бицепс"),
            if (strength) {
                listOf(
                    s(listOf("deadlift", "t_bar_row"), beginner = listOf("chest_supported_row")), s("lat_pulldown"),
                    s("dumbbell_row", "seated_cable_row"), rear, curl, s("dumbbell_shrug"), s("preacher_curl", "hammer_curl"),
                )
            } else {
                listOf(
                    s("lat_pulldown"), s(listOf("t_bar_row", "chest_supported_row"), beginner = listOf("chest_supported_row")),
                    rear, curl, s("hyperextension"), s("dumbbell_shrug"), s("preacher_curl", "hammer_curl"),
                )
            },
            DayKind.UPPER,
            upper = listOf("straight_arm_pulldown", "hammer_curl", "face_pull"),
        )
    }
    private fun legsB(strength: Boolean) = DayTemplate(
        k("Ноги Б"), k("Ягодицы, квадрицепс, икры"),
        listOf(
            s(listOf("front_squat", "hack_squat"), beginner = if (strength) listOf("leg_press") else listOf("dumbbell_sumo_squat", "goblet_squat")),
            s("hip_thrust", "glute_bridge"),
            s(listOf("bulgarian_split_squat", "walking_lunge"), beginner = listOf("lying_leg_curl", "seated_leg_curl")),
            s(listOf("lying_leg_curl", "seated_leg_curl"), beginner = calvesPress.toList()),
            s(calvesPress.toList(), beginner = listOf("crunch", "plank")),
            s(listOf("cable_crunch", "plank"), beginner = listOf("hip_abduction")),
            s("hip_abduction"),
        ),
        DayKind.LOWER,
        lower = listOf("cable_kickback", "hyperextension", "hip_adduction"),
    )

    fun of(days: Int, goal: Goal): List<DayTemplate> {
        val strength = goal == Goal.STRENGTH
        return when {
            days <= 2 -> listOf(fullA(true), fullB(true))
            days == 3 -> listOf(fullA(false), fullB(false), fullC(strength))
            days == 4 -> listOf(upperA, lowerA, upperB(strength), lowerB(strength))
            // Силе — второй раз жим лёжа и присед, остальным — другие упражнения на те же мышцы.
            days == 5 -> if (strength) listOf(upperA, lowerA, push, pull, legs) else listOf(upperA, lowerA, pushB(only = true), pull, lowerB(strength = false))
            else -> listOf(push, pull, legs, pushB(only = false), pullB(strength), legsB(strength))
        }
    }
}

/**
 * Дни для дома. Без снаряжения тяги всего две, поэтому «тяни — толкай» здесь не складывается: только всё тело или верх и
 * низ. В каждом месте сначала вариант с весом, в конце тот, которому не нужно ничего. Мест с запасом: что не нашлось чем
 * сделать, уступает следующему. Резинку вокруг стоп программа сама не ставит: сорвавшись, она бьёт в лицо.
 */
internal object HomeDays {
    private fun s(vararg ids: String) = Slot(*ids)
    private fun s(ids: List<String>, beginner: List<String>) = Slot(*ids.toTypedArray(), beginner = beginner)

    private val squat = s(listOf("goblet_squat", "bulgarian_split_squat"), beginner = listOf("goblet_squat", "bodyweight_squat"))
    private val split = s(listOf("bulgarian_split_squat", "goblet_squat"), beginner = listOf("dumbbell_sumo_squat", "bodyweight_squat"))
    private val push = s(listOf("push_up"), beginner = listOf("incline_push_up"))
    private val row = s("dumbbell_row", "backpack_row")
    private val hinge = s(listOf("dumbbell_romanian_deadlift", "single_leg_deadlift"), beginner = listOf("dumbbell_romanian_deadlift", "heels_elevated_bridge"))
    private val overhead = s(listOf("seated_dumbbell_press", "pike_push_up"), beginner = listOf("seated_dumbbell_press", "prone_swimmer"))
    private val pull = s(
        listOf("pull_up", "negative_pull_up", "band_pulldown", "dumbbell_row", "backpack_row"),
        beginner = listOf("negative_pull_up", "band_pulldown", "dumbbell_row", "backpack_row"),
    )
    private val glutes = s(listOf("single_leg_hip_thrust"), beginner = listOf("glute_bridge"))
    private val biceps = s("dumbbell_curl", "backpack_curl")

    /** Узкие отжимания новичку рано: без гантелей его трицепс работает в обычных. */
    private val triceps = s(listOf("overhead_dumbbell_extension", "close_grip_push_up"), beginner = listOf("overhead_dumbbell_extension"))
    private val fillers = arrayOf(s("side_plank"), s("crunch"), s("plank"))

    val fullA = DayTemplate(
        k("Всё тело А"), k("Ноги, грудь, спина, плечи"),
        listOf(squat, push, row, hinge, overhead, s("single_leg_calf_raise"), triceps),
        DayKind.FULL,
        lower = listOf("single_leg_hip_thrust", "glute_bridge", "side_lying_leg_raise"),
        upper = listOf("lateral_raise", "prone_swimmer", "incline_push_up"),
    )
    val fullB = DayTemplate(
        k("Всё тело Б"), k("Ноги, спина, грудь, ягодицы"),
        listOf(s("reverse_lunge"), pull, push, glutes, s("plank"), biceps, s("sliding_leg_curl")),
        DayKind.FULL,
        lower = listOf("single_leg_calf_raise", "side_lying_leg_raise", "heels_elevated_bridge"),
        upper = listOf("lateral_raise", "pike_push_up", "prone_swimmer", "incline_push_up"),
    )
    val fullC = DayTemplate(
        k("Всё тело В"), k("Задняя поверхность бедра, грудь, спина"),
        listOf(
            s(listOf("single_leg_deadlift"), beginner = listOf("dumbbell_romanian_deadlift", "heels_elevated_bridge")),
            push, row, split, s("side_lying_leg_raise"),
            s(listOf("hanging_leg_raise", "crunch"), beginner = listOf("overhead_dumbbell_extension", "crunch")), s("hammer_curl", "backpack_curl"),
        ),
        DayKind.FULL,
        lower = listOf("side_lying_inner_thigh_raise", "single_leg_hip_thrust", "glute_bridge"),
        upper = listOf("overhead_dumbbell_extension", "pike_push_up", "prone_swimmer"),
    )
    val upperA = DayTemplate(
        k("Верх А"), k("Грудь, спина, плечи, руки"),
        listOf(
            push, row, overhead, s(listOf("pull_up", "negative_pull_up", "band_pulldown", "prone_swimmer"), beginner = listOf("negative_pull_up", "band_pulldown", "prone_swimmer")),
            biceps, triceps, s("lateral_raise", "side_plank"), *fillers,
        ),
        DayKind.UPPER,
        upper = listOf("close_grip_push_up", "rear_delt_fly", "lateral_raise", "prone_swimmer"),
    )
    val lowerA = DayTemplate(
        k("Низ А"), k("Квадрицепс, задняя поверхность бедра, икры"),
        listOf(
            squat, hinge, s(listOf("dumbbell_step_up", "reverse_lunge"), beginner = listOf("reverse_lunge")), s(listOf("sliding_leg_curl"), beginner = listOf("glute_bridge")),
            s("single_leg_calf_raise"), s("plank"), s("side_lying_inner_thigh_raise"),
        ),
        DayKind.LOWER,
        lower = listOf("single_leg_hip_thrust", "side_lying_leg_raise", "heels_elevated_bridge"),
    )
    val upperB = DayTemplate(
        k("Верх Б"), k("Спина, грудь, плечи, руки"),
        listOf(
            pull, push, s("rear_delt_fly", "prone_swimmer"),
            // Новичку мест пять: вторая тяга гантели вытеснила бы трицепс.
            s(listOf("dumbbell_row"), beginner = emptyList()), overhead, triceps,
            s("hammer_curl", "backpack_curl"), *fillers,
        ),
        DayKind.UPPER,
        upper = listOf("lateral_raise", "backpack_row", "prone_swimmer"),
    )
    val lowerB = DayTemplate(
        k("Низ Б"), k("Ягодицы, задняя поверхность бедра, квадрицепс"),
        listOf(
            glutes, s(listOf("bulgarian_split_squat"), beginner = listOf("reverse_lunge")),
            s(listOf("single_leg_deadlift"), beginner = listOf("dumbbell_romanian_deadlift", "heels_elevated_bridge")),
            s("side_lying_leg_raise"), s("single_leg_calf_raise"),
            s(listOf("hanging_leg_raise", "crunch"), beginner = listOf("crunch")), s("sliding_leg_curl"),
        ),
        DayKind.LOWER,
        lower = listOf("side_lying_inner_thigh_raise", "sliding_leg_curl", "dumbbell_sumo_squat", "bodyweight_squat"),
    )
    val upperC = DayTemplate(
        k("Верх В"), k("Плечи, спина, грудь"),
        listOf(
            overhead, row, push, s("lateral_raise", "side_plank"), s("band_pulldown", "rear_delt_fly", "prone_swimmer"),
            biceps, s("overhead_dumbbell_extension"), *fillers,
        ),
        DayKind.UPPER,
        upper = listOf("hammer_curl", "prone_swimmer"),
    )
    val lowerC = DayTemplate(
        k("Низ В"), k("Ягодицы, задняя поверхность бедра, икры"),
        listOf(
            // Третий день ног за неделю: полегче, без ещё одной тяги, иначе на ягодицы выходит больше тридцати подходов.
            glutes, s(listOf("sliding_leg_curl"), beginner = listOf("dumbbell_romanian_deadlift", "heels_elevated_bridge")), s("side_lying_leg_raise"),
            s("single_leg_calf_raise"), s("side_lying_inner_thigh_raise"), s("side_plank"), s("crunch"),
        ),
        DayKind.LOWER,
        lower = listOf("reverse_lunge", "bodyweight_squat"),
    )

    fun of(days: Int, accent: Accent): List<DayTemplate> = when {
        days <= 2 -> listOf(fullA, fullB)
        days == 3 -> listOf(fullA, fullB, fullC)
        days == 4 -> listOf(upperA, lowerA, upperB, lowerB)
        // Пятый день — тому, что в акценте; без него верху: ногам дома и так достаётся больше работы.
        days == 5 -> listOf(upperA, lowerA, upperB, lowerB, if (accent.legs) lowerC else upperC)
        else -> listOf(upperA, lowerA, upperB, lowerB, upperC, lowerC)
    }
}
