package com.trenapp.domain

import com.trenapp.i18n.I18n
import com.trenapp.i18n.k
import com.trenapp.i18n.ruForm
import com.trenapp.i18n.tr
import com.trenapp.data.model.Accent
import com.trenapp.data.model.Equipment
import com.trenapp.data.model.Experience
import com.trenapp.data.model.Goal
import com.trenapp.data.model.Level
import com.trenapp.data.model.Mechanic
import com.trenapp.data.model.TrackType
import com.trenapp.data.model.TrainingBreak
import com.trenapp.data.prefs.UserProfile
import com.trenapp.data.repo.Exercise
import com.trenapp.data.repo.isInterval

/** Упражнение в плане дня до сохранения в базу. */
data class PlannedItem(
    val exerciseId: String,
    val sets: Int,
    val repsMin: Int,
    val repsMax: Int,
    val restSec: Int,
)

data class PlannedDay(val name: String, val focus: String, val items: List<PlannedItem>)

/**
 * Кому подходят интервалы в конце тренировки.
 * [intervalsAllowed] — нет: новичкам (сначала техника и база выносливости) и после перерыва.
 * [lowImpactOnly] — только без прыжков: при ИМТ от 30 и с 50 лет, чтобы беречь колени и стопы.
 */
data class ConditioningLimits(val intervalsAllowed: Boolean = true, val lowImpactOnly: Boolean = false) {
    companion object {
        fun of(p: UserProfile): ConditioningLimits {
            val bmi = Bmi.of(p.weightKg, p.heightCm)
            return ConditioningLimits(
                intervalsAllowed = p.experience != Experience.BEGINNER && p.trainingBreak == TrainingBreak.NONE,
                lowImpactOnly = bmi >= 30.0 || p.age >= 50,
            )
        }
    }
}

data class GeneratedProgram(
    val name: String,
    val description: String,
    val days: List<PlannedDay>,
)

/**
 * Собирает программу из встроенной базы упражнений. Каждый день задан списком
 * мест в порядке важности ([GymDays], [HomeDays]); на каждое место есть несколько упражнений,
 * берётся первое доступное. Сколько мест достаётся человеку, решает [slots]. Акцент добавляет в день ещё одно упражнение.
 */
object ProgramGenerator {
    /** Номер правил сборки. Поднять, когда программы заметно меняются: собранные раньше приложение предложит пересобрать. */
    const val RULES = 1

    fun generate(
        goal: Goal,
        experience: Experience,
        daysPerWeek: Int,
        available: List<Exercise>,
        limits: ConditioningLimits = ConditioningLimits(intervalsAllowed = experience != Experience.BEGINNER),
        setup: Setup = Setup(),
        /** Пока не по силам, см. [Reach]. Берётся, только если на это место больше нечего поставить. */
        tooMuch: (Exercise) -> Boolean = { false },
    ): GeneratedProgram {
        val byId = available.filter { HomeKit.fits(it, setup) }.associateBy { it.id }
        val beginner = experience == Experience.BEGINNER
        // Трудные упражнения для опытных среднему уровню тоже рано: берём следующее в том же месте.
        fun hard(e: Exercise) = tooMuch(e) || (experience != Experience.ADVANCED && e.level == Level.ADVANCED)
        val templates = if (setup.home) HomeDays.of(daysPerWeek, setup.accent) else GymDays.of(daysPerWeek, goal)
        // Дома под полом соседи: прыжков программа не ставит.
        val quiet = limits.lowImpactOnly || setup.home
        val finishers = if (limits.intervalsAllowed) finisherDays(goal, templates.size, setup.home) else emptySet()
        var finisherCount = 0
        val base = templates.map { t ->
            val used = mutableSetOf<String>()
            t.slots.mapNotNull { slot ->
                val own = (if (beginner) slot.beginner else null) ?: slot.ids.toList()
                // Дома новичку трудный вариант взамен простого не подходит: там он не легче, а другой.
                val free = (if (setup.home) own else own + slot.ids).filter { it in byId && it !in used }
                (free.firstOrNull { !hard(byId.getValue(it)) } ?: free.firstOrNull())?.let { used += it; byId.getValue(it) }
            }.take(slots(experience, t.kind))
        }
        fun planned(day: List<Exercise>) = planDay(day, goal, experience, daysPerWeek, setup)
        val week = if (setup.accent == Accent.EVEN) AccentWeek(base, base.map { emptySet() }) else {
            fun ready(ids: List<String>) = ids.mapNotNull(byId::get).filter { !hard(it) && (!beginner || it.level == Level.BEGINNER) }
            AccentPlan(setup.accent) { day -> planned(day).map { it.sets } }
                .apply(base, templates.map { ready(it.extra(setup.accent)) }, templates.map { it.extra(setup.accent).isNotEmpty() }, ready(ABS))
        }
        val chosen = week.days
        val days = templates.mapIndexed { index, t ->
            val used = chosen[index].map { it.id }.toSet()
            val items = planned(chosen[index]).map { if (it.exerciseId in week.more[index]) it.copy(sets = it.sets + 1) else it }
            val finisher = if (index in finishers) {
                val options = finisherOptions(t.kind, quiet).filter { it in byId && it !in used }
                // Разные дни получают разные упражнения, чтобы интервалы не надоедали.
                options.getOrNull(finisherCount % options.size.coerceAtLeast(1))?.let { byId.getValue(it) }
            } else {
                null
            }
            val withCardio = when {
                finisher != null -> {
                    finisherCount++
                    items + finisherItem(finisher, goal, experience)
                }
                needsCardio(goal, index, daysPerWeek) -> {
                    val cardio = (if (setup.home) listOf("brisk_walk") else listOf("treadmill_incline_walk", "stationary_bike")).firstOrNull { it in byId }
                    if (cardio != null) items + cardioItem(byId.getValue(cardio), goal) else items
                }
                else -> items
            }
            PlannedDay(t.name, t.focus, withCardio)
        }
        val splitName = ProgramAdvisor.splitName(daysPerWeek, setup)
        val intervals = if (finisherCount > 0) {
            ". " + I18n.fill(ruForm(finisherCount, k("Интервалы в конце тренировки {0} раз в неделю"), k("Интервалы в конце тренировки {0} раза в неделю"), k("Интервалы в конце тренировки {0} раз в неделю")), arrayOf(finisherCount)) +
                if (quiet) ", " + k("без прыжков") else ""
        } else {
            ""
        }
        return GeneratedProgram(
            // В базу текст идёт по-русски, целыми кусками: так его переводит tr().
            name = "$splitName, " + I18n.fill(ruForm(daysPerWeek, k("{0} день в неделю"), k("{0} дня в неделю"), k("{0} дней в неделю")), arrayOf(daysPerWeek)),
            description = ProgramAdvisor.repScheme(goal, setup) + intervals + ProgramAdvisor.accentText(setup.accent),
            days = days,
        )
    }

    /** Чем добавить пресс при акценте на него: сначала то, где можно прибавлять вес. */
    private val ABS = listOf("cable_crunch", "hanging_leg_raise", "crunch", "plank")

    /**
     * Сколько упражнений в дне: новичку 5, среднему уровню 6, опытному 7. В днях с ногами и на всё тело новичку и среднему
     * на одно больше: крупные мышцы занимают там все места, и на икры, пресс и бёдра не оставалось ничего.
     */
    internal fun slots(experience: Experience, kind: DayKind): Int = when (experience) {
        Experience.BEGINNER -> 5
        Experience.INTERMEDIATE -> 6
        Experience.ADVANCED -> 7
    } + if (kind != DayKind.UPPER && experience != Experience.ADVANCED) 1 else 0

    /**
     * Подходы, повторы и отдых целого дня. Опытному в зале по 4 подхода достаётся первым двум базовым, дальше по 3: иначе
     * тренировка тянется за час, а мышца получает за раз больше, чем ей помогает. Дома и при двух тренировках в неделю объёма
     * и так немного: там по 4 во всех базовых, пока акцент на ноги не довёл день до восьми упражнений. Отдых по три минуты
     * ради силы в зале тоже нужен только первым двум.
     */
    private fun planDay(day: List<Exercise>, goal: Goal, experience: Experience, days: Int, setup: Setup): List<PlannedItem> {
        var heavy = 0
        return day.mapIndexed { order, e ->
            val item = plan(e, goal, experience, firstCompound = order == 0, setup = setup)
            if (e.mechanic != Mechanic.COMPOUND || ++heavy <= 2) return@mapIndexed item
            val short = (day.size > 7 && setup.accent.legs) || (days > 2 && !setup.home)
            item.copy(sets = if (short) item.sets.coerceAtMost(3) else item.sets, restSec = if (setup.home) item.restSec else item.restSec.coerceAtMost(120))
        }
    }

    /**
     * В какие дни ставить интервалы. Снижение веса — 2 дня вместо спокойного кардио,
     * рельеф — один из двух кардио-дней, форма — один короткий раз в неделю.
     * Масса и сила — без интервалов: они мешают восстановлению ног и прибавке весов.
     */
    private fun finisherDays(goal: Goal, days: Int, home: Boolean): Set<Int> = when (goal) {
        Goal.FAT_LOSS -> when (days) {
            2 -> setOf(1)
            3 -> setOf(0, 2)
            4 -> setOf(0, 3)
            // Дома дни идут через один, верх и низ: интервалы после них разные.
            5 -> if (home) setOf(0, 3) else setOf(1, 3)
            else -> if (home) setOf(0, 3) else setOf(1, 5)
        }
        Goal.RECOMP -> setOf((0 until days).last { needsCardio(goal, it, days) })
        Goal.FITNESS -> setOf(days - 1)
        Goal.MUSCLE_GAIN, Goal.STRENGTH -> emptySet()
    }

    /**
     * После дня верха — интервалы на всё тело и ноги, после дня ног — на руки и корпус,
     * чтобы не добивать уставшие мышцы. Прыжковые варианты — только если [lowImpact] выключен.
     */
    private fun finisherOptions(kind: DayKind, lowImpact: Boolean): List<String> = when (kind) {
        DayKind.UPPER -> if (lowImpact) listOf("low_impact_burpee", "kettlebell_swing") else listOf("burpee", "kettlebell_swing", "jump_squat")
        DayKind.LOWER -> listOf("battle_rope", "mountain_climber")
        DayKind.FULL -> if (lowImpact) listOf("low_impact_burpee", "mountain_climber") else listOf("burpee", "mountain_climber")
    }

    /** Раунды «работа — отдых»: средний уровень 6 по 20–30 секунд с отдыхом 40, опытный 8 с отдыхом 30. */
    private fun finisherItem(e: Exercise, goal: Goal, experience: Experience) = PlannedItem(
        exerciseId = e.id,
        sets = when {
            goal == Goal.FITNESS -> 5
            experience == Experience.ADVANCED -> 8
            else -> 6
        },
        repsMin = e.repsMin,
        repsMax = e.repsMax,
        restSec = if (experience == Experience.ADVANCED) 30 else 40,
    )

    /** Кардио после силовой: при снижении веса каждый день, при рельефе два раза в неделю. */
    private fun needsCardio(goal: Goal, dayIndex: Int, days: Int): Boolean = when (goal) {
        Goal.FAT_LOSS -> true
        Goal.RECOMP -> when {
            days <= 2 -> true
            days == 3 -> dayIndex != 1
            else -> dayIndex == 1 || dayIndex == 3
        }
        else -> false
    }

    /** После часа с весами — недолго: остальную ходьбу лучше оставить на дни без тренировки. */
    private fun cardioItem(e: Exercise, goal: Goal) = PlannedItem(
        exerciseId = e.id,
        sets = 1,
        repsMin = 15,
        repsMax = if (goal == Goal.FAT_LOSS) 30 else 20,
        restSec = 0,
    )

    /** План одного упражнения под профиль: так же его подбирают, когда ставят руками. */
    fun plan(e: Exercise, p: UserProfile, setup: Setup): PlannedItem = plan(e, p.goal, p.experience, setup = setup)

    fun plan(e: Exercise, goal: Goal, experience: Experience, firstCompound: Boolean = false, setup: Setup = Setup()): PlannedItem {
        if (e.isInterval) return finisherItem(e, goal, experience)
        val compound = e.mechanic == Mechanic.COMPOUND
        val home = setup.home
        // На пять повторов без гантелей не нагрузиться: и ради силы работаем повторами.
        val light = setup.noDumbbells && (e.equipment == Equipment.DUMBBELL || e.equipment == Equipment.HOUSEHOLD)
        val sets = when {
            e.trackType == TrackType.CARDIO -> 1
            experience == Experience.BEGINNER && !compound -> 2
            // На каждую ногу отдельно: четыре таких подхода — это восемь.
            home && e.id in HomeKit.sided -> 3
            experience == Experience.ADVANCED && compound -> 4
            else -> 3
        }
        val (min, max) = when (e.trackType) {
            // Дома вес один и тот же подолгу: диапазон шире, чтобы было куда расти повторами.
            TrackType.WEIGHT_REPS -> if (home) when (if (light && goal == Goal.STRENGTH) Goal.MUSCLE_GAIN else goal) {
                Goal.STRENGTH -> when {
                    firstCompound && compound -> 5 to 8
                    compound -> 8 to 12
                    else -> 10 to 15
                }
                Goal.MUSCLE_GAIN, Goal.RECOMP -> if (compound) 8 to 20 else 12 to 25
                Goal.FAT_LOSS -> if (compound) 10 to 20 else 12 to 25
                Goal.FITNESS -> if (compound) 10 to 20 else 12 to 20
            } else when (goal) {
                Goal.STRENGTH -> when {
                    firstCompound && compound -> 4 to 6
                    compound -> 6 to 8
                    else -> 8 to 12
                }
                Goal.MUSCLE_GAIN, Goal.RECOMP -> if (compound) 6 to 10 else 10 to 15
                Goal.FAT_LOSS -> if (compound) 8 to 12 else 12 to 15
                Goal.FITNESS -> if (compound) 10 to 12 else 12 to 15
            }
            else -> e.repsMin to e.repsMax
        }
        val rest = when {
            e.trackType == TrackType.CARDIO -> 0
            home -> when {
                goal == Goal.STRENGTH -> if (compound) 150 else 75
                compound -> if (goal == Goal.FAT_LOSS || goal == Goal.FITNESS) 75 else 90
                else -> 60
            }
            goal == Goal.STRENGTH -> if (compound) 180 else 90
            goal == Goal.FAT_LOSS || goal == Goal.FITNESS -> if (compound) 90 else 60
            else -> if (compound) 120 else 75
        }
        return PlannedItem(e.id, sets, min, max, rest)
    }

    /**
     * Примерная длительность дня в минутах: на подход 45 секунд работы плюс отдых
     * (у упражнений на время — заданные секунды), минута на смену снаряда,
     * кардио по нижней границе, 8 минут на разминку (дома 5). Подход на каждую сторону вдвое дольше.
     * Округляется вверх до 5 минут.
     */
    fun estimateMinutes(items: List<PlannedItem>, cardioIds: Set<String>, timedIds: Set<String> = emptySet(), home: Boolean = false): Int {
        var sec = if (home) 5 * 60 else 8 * 60
        items.forEach { it ->
            sec += if (it.exerciseId in cardioIds) {
                it.repsMin * 60
            } else {
                val work = (if (it.exerciseId in timedIds) it.repsMax else 45) * if (it.exerciseId in HomeKit.sided) 2 else 1
                it.sets * work + (it.sets - 1).coerceAtLeast(0) * it.restSec + 60
            }
        }
        val min = (sec + 59) / 60
        return ((min + 4) / 5) * 5
    }
}
