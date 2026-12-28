package com.trenapp.ui.screens.progress

import com.trenapp.i18n.plural
import com.trenapp.i18n.t
import com.trenapp.i18n.uncap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trenapp.data.prefs.UserProfile
import com.trenapp.data.repo.Exercise
import com.trenapp.data.repo.ExerciseInsight
import com.trenapp.domain.OverallStrength
import com.trenapp.domain.LevelNotes
import com.trenapp.domain.Plateau
import com.trenapp.domain.StrengthArea
import com.trenapp.domain.StrengthGoal
import com.trenapp.domain.StrengthLevel
import com.trenapp.domain.StrengthLevels
import com.trenapp.domain.StrengthPath
import com.trenapp.domain.StrengthRank
import com.trenapp.domain.StrengthStanding
import com.trenapp.domain.formatKg
import com.trenapp.ui.appContainer
import com.trenapp.ui.components.AppSheet
import com.trenapp.ui.components.BackBar
import com.trenapp.ui.components.Block
import com.trenapp.ui.components.DigestFigure
import com.trenapp.ui.components.HeaderButton
import com.trenapp.ui.components.Meter
import com.trenapp.ui.components.QuietLink
import com.trenapp.ui.components.Hairline
import com.trenapp.ui.components.ListRow
import com.trenapp.ui.components.PagePad
import com.trenapp.ui.components.Slab
import com.trenapp.ui.components.listEnd
import com.trenapp.ui.screens.workout.formatDate
import com.trenapp.ui.screens.workout.formatDay
import com.trenapp.ui.theme.AxisStyle
import com.trenapp.ui.theme.DigestType
import com.trenapp.ui.theme.Look
import com.trenapp.ui.theme.Palette
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Сделанные подходы упражнения: вес и повторы. */
internal fun ExerciseInsight.doneSets(): List<Pair<Double, Int>> = sessions.flatMap { s -> s.sets.map { it.weight to it.reps } }

/**
 * Свой результат для показа. Норматив округляется вверх, поэтому недобранный до него килограмм не должен выглядеть взятым.
 * @param need ближайший норматив рядом с этим числом
 */
internal fun ownResult(now: Double, need: Double?): Int {
    val near = now.roundToInt()
    return if (need != null && now < need - 1e-9 && near >= ceil(need - 1e-9)) floor(now).toInt() else near
}

/** Сколько ещё нужно: «12 кг», «3 повтора». Сходится с числами рядом. */
private fun left(now: Double, need: Double, reps: Boolean): String {
    val v = (ceil(need - 1e-9).toInt() - ownResult(now, need)).coerceAtLeast(1)
    return if (reps) "$v\u00A0${plural(v, "повтор", "повтора", "повторов")}" else t("{0}\u00A0кг", v)
}

private fun amount(v: Double, reps: Boolean): String {
    val n = ceil(v - 1e-9).toInt()
    return if (reps) "$n\u00A0${plural(n, "повтор", "повтора", "повторов")}" else t("{0}\u00A0кг", n)
}

/** Что сделать, чтобы уровень появился или вырос. */
private fun nextStep(path: StrengthPath): String {
    val total = path.total ?: run {
        val need = OverallStrength.ENOUGH - path.taken.size
        return t("Общий уровень появится, когда будут подходы ещё по {0} {1}. Подойдут любые: ", need, if (need == 1) t("группе") else t("группам")) +
            (StrengthArea.entries - path.taken.keys).joinToString(", ") { it.inText } + "."
    }
    val i = (total + 1e-9).toInt()
    val next = StrengthLevel.entries.getOrNull(i) ?: return t("Выше уровней нет.")
    return t("До «{0}» пройдено {1}\u00A0%.", next.of, ((total - i) * 100).toInt())
}

private fun levelTitle(path: StrengthPath): String = path.rank?.title ?: t("Пока мало данных")

/** Сколько ещё до цели и что тогда будет. */
internal fun goalText(g: StrengthGoal): String {
    val more = left(g.now, g.target, g.reps)
    val who = g.area.inText
    val rank = g.rank.title
    return t("Сейчас {0}.", shown(g.now, g.target, g.reps)) + " " + when {
        g.back -> if (g.area.single) t("Ещё {0}, и {1} вернёт «{2}».", more, who, rank) else t("Ещё {0}, и {1} вернут «{2}».", more, who, rank)
        else -> if (g.area.single) t("Ещё {0}, и {1} получит «{2}».", more, who, rank) else t("Ещё {0}, и {1} получат «{2}».", more, who, rank)
    }
}

internal fun resultText(value: Double, reps: Boolean): String = amount(if (reps) value else value.roundToInt().toDouble(), reps)

/** «11 недель», «5 месяцев»; меньше двух недель — null: говорить не о чем. */
internal fun wayText(ms: Long): String? {
    val days = (ms / Plateau.DAY).toInt()
    return when {
        days < 14 -> null
        days < 90 -> (days / 7).let { "$it\u00A0${plural(it, "неделя", "недели", "недель")}" }
        else -> (days / 30).let { "$it\u00A0${plural(it, "месяц", "месяца", "месяцев")}" }
    }
}

/** Пять ступеней подряд: пройденные залиты, на текущей видно, сколько пройдено до следующего уровня. */
@Composable
private fun Ladder(score: Double, modifier: Modifier = Modifier, track: Color = Palette.Divider) {
    val fill = Palette.Ivory
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val gap = 4.dp.toPx()
        val w = (size.width - gap * 4) / 5
        val r = CornerRadius(size.height / 2)
        repeat(5) { i ->
            val x = i * (w + gap)
            drawRoundRect(track, Offset(x, 0f), Size(w, size.height), r)
            val part = (score - i).coerceIn(0.0, 1.0).toFloat()
            if (part > 0f) {
                val step = Path().apply { addRoundRect(RoundRect(x, 0f, x + w, size.height, r)) }
                clipPath(step) { drawRect(fill, Offset(x, 0f), Size(w * part, size.height)) }
            }
        }
    }
}

/** Общий уровень в «Прогрессе»: название, ступени и ближайшая цель. */
@Composable
internal fun LevelBlock(path: StrengthPath, onOpen: () -> Unit) {
    Block(top = 20.dp, bottom = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("Уровень силы"), style = MaterialTheme.typography.titleLarge, color = Palette.Ivory, modifier = Modifier.weight(1f))
            HeaderButton(t("Все уровни"), onOpen, Modifier.padding(start = 10.dp))
        }
        Text(levelTitle(path), style = DigestType.title, color = Palette.Ivory, modifier = Modifier.padding(top = 6.dp))
        Ladder(path.total ?: 0.0, Modifier.padding(top = 10.dp, bottom = 10.dp))
        val g = path.goal
        Text(
            if (path.total == null || g == null) nextStep(path) else t("Ближайшая цель: {0} {1}.", g.exercise.name.uncap(), amount(g.target, g.reps)) + " " + goalText(g),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextSecondary,
        )
    }
}

/** Уровень силы: фигура с уровнями групп, ближайшая цель, как росла сила и что нужно для каждого уровня. */
@Composable
fun LevelScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val container = appContainer()
    val strength by container.strength.path.collectAsStateWithLifecycle(initialValue = null)
    val profile by container.profileStore.profile.collectAsStateWithLifecycle(initialValue = null)
    val exercises by container.exercises.exercises.collectAsStateWithLifecycle(initialValue = null)
    var open by remember { mutableStateOf<StrengthLevel?>(null) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        BackBar(onBack) { if (strength?.total != null) HeaderButton(t("Поделиться"), { sharing = true }, Modifier.padding(end = 12.dp)) }
        val p = profile ?: return@Column
        val path = strength ?: return@Column
        val byId = exercises?.associateBy { it.id } ?: return@Column
        val notes = remember(path.taken) { LevelNotes(path.taken) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = minOf(maxWidth - PagePad * 2, 440.dp)
            val tall = (maxHeight * 0.6f).coerceIn(360.dp, maxOf(360.dp, width * 1.45f))
            // Не ленивый список: фигура и её поворот не должны пересоздаваться, когда их прокрутили за край.
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = PagePad, end = PagePad, bottom = listEnd())) {
                Text(t("Уровень силы"), style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary)
                Text(levelTitle(path), style = DigestType.level, color = Palette.Ivory)
                // Здесь лестница лежит прямо на листе, а в светлой теме он почти цвета обычной дорожки.
                Ladder(path.total ?: 0.0, Modifier.padding(top = 8.dp, bottom = 10.dp), if (Look.dark) Palette.Divider else Palette.Rail)
                Text(nextStep(path), style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary)
                path.today?.let {
                    Text(t("Это лучший уровень за всё время. Сейчас {0}.", it.title), style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary, modifier = Modifier.padding(top = 2.dp))
                }
                if (path.taken.isNotEmpty()) DigestFigure(notes, width, tall, Modifier.align(Alignment.CenterHorizontally).padding(top = 18.dp, bottom = 14.dp)) else Spacer(Modifier.height(18.dp))
                path.goal?.let { GoalBlock(it) }
                if (path.line.size >= 2 || path.steps.any { it.isLevel }) HistoryBlock(path)
                AreasBlock(path, byId, onOpen)
                Slab(top = 22.dp, bottom = 10.dp) {
                    Text(t("Все уровни"), style = MaterialTheme.typography.titleLarge, color = Palette.Ivory, modifier = Modifier.padding(bottom = 4.dp))
                    StrengthLevel.entries.forEachIndexed { i, level ->
                        if (i > 0) Hairline()
                        ListRow(
                            title = level.title,
                            subtitle = level.about,
                            trailing = if (path.rank?.level == level) t("вы здесь") else null,
                            onClick = { open = level },
                        )
                    }
                }
                Text(
                    t("Внутри уровня три ступени: I, II и III. Взятый уровень не отнимается, даже если был перерыв."),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextSecondary,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    t("Килограммы на этом экране — максимум на один раз. Приложение считает его по вашим подходам до 15 повторов. " +
                        "Ступени посчитаны по открытым результатам соревнований OpenPowerlifting среди людей 18–39 лет, для тренажёров их нет."),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        open?.let { LevelSheet(it, path.now, byId, p) { open = null } }
        if (sharing) ShareLevelSheet(LevelCard.of(path)) { sharing = false }
    }
}

/** Чего добиваться первым делом: сколько осталось и какого подхода хватит. */
@Composable
private fun GoalBlock(g: StrengthGoal) {
    Slab(top = 18.dp, bottom = 20.dp) {
        Text(t("Ближайшая цель"), style = MaterialTheme.typography.titleLarge, color = Palette.Ivory)
        Row(Modifier.padding(top = 8.dp, bottom = 10.dp)) {
            Text(g.exercise.name, style = MaterialTheme.typography.titleMedium, color = Palette.Ivory, modifier = Modifier.weight(1f).alignByBaseline().padding(end = 12.dp))
            Text(amount(g.target, g.reps), style = MaterialTheme.typography.titleMedium, color = Palette.Ivory, modifier = Modifier.alignByBaseline())
        }
        Meter(g.fraction, Palette.Ivory, height = 6.dp)
        Text(goalText(g), style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary, modifier = Modifier.padding(top = 10.dp))
        g.set?.let { (kg, reps) ->
            Text(
                t("Хватит одного подхода: {0}\u00A0кг на {1}\u00A0{2}.", formatKg(kg), reps, plural(reps, "повтор", "повтора", "повторов")),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextSecondary,
            )
        }
    }
}

private const val FIRST_STEPS = 4

/** Линия общего уровня и дни, когда уровни взяли. */
@Composable
private fun HistoryBlock(path: StrengthPath) {
    var all by rememberSaveable { mutableStateOf(false) }
    val levels = remember(path) { path.steps.filter { it.isLevel }.reversed() }
    Block(top = 22.dp, bottom = 10.dp, cardBottom = 6.dp) {
        Text(t("Как росла сила"), style = MaterialTheme.typography.titleLarge, color = Palette.Ivory, modifier = Modifier.padding(bottom = 6.dp))
        if (path.line.size >= 2) LevelLine(path.line, Modifier.padding(top = 6.dp, bottom = 8.dp))
        levels.take(if (all) levels.size else FIRST_STEPS).forEachIndexed { i, s ->
            if (i > 0) Hairline()
            ListRow(
                title = s.area?.title ?: t("Общий уровень"),
                subtitle = listOfNotNull(
                    s.exercise?.let { "${it.name}, ${resultText(s.value, it.id == StrengthLevels.PULL_UP)}" },
                    if (System.currentTimeMillis() - s.at > 300 * Plateau.DAY) formatDate(s.at) else formatDay(s.at),
                ).joinToString(", "),
                trailing = s.rank.title,
            )
        }
        if (!all && levels.size > FIRST_STEPS) QuietLink(t("Показать все"), { all = true }, Modifier.offset(x = (-6).dp))
    }
}

/** Общий уровень по дням: только вверх. Слева названия уровней, которые линия пересекла. */
@Composable
private fun LevelLine(line: List<Pair<Long, Double>>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val from = line.first().first
    val until = maxOf(System.currentTimeMillis(), line.last().first + Plateau.DAY)
    val low = floor(line.first().second)
    val high = maxOf(low + 1, ceil(line.last().second + 0.05)).coerceAtMost(5.3)
    val axis = AxisStyle
    val quiet = Palette.Divider
    val ink = Palette.Ivory
    val said = t("Общий уровень вырос: {0}, теперь {1}", StrengthRank.of(line.first().second).title, StrengthRank.of(line.last().second).title)
    Canvas(modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = said }) {
        val names = 18.dp.toPx()
        val bottom = size.height - names
        val top = 6.dp.toPx()
        fun x(at: Long) = (at - from) / (until - from).toFloat() * size.width
        fun y(v: Double) = (bottom - (v - low) / (high - low) * (bottom - top)).toFloat()
        for (i in low.toInt()..high.toInt()) {
            val yy = y(i.toDouble())
            drawLine(quiet, Offset(0f, yy), Offset(size.width, yy), strokeWidth = 1.dp.toPx())
            // Название стоит над своей линией: выше неё — уже этот уровень.
            val name = StrengthLevel.entries.getOrNull(i - 1)?.title ?: continue
            if (i < high.toInt() || high % 1 != 0.0) drawText(measurer.measure(name, axis), topLeft = Offset(0f, yy - names))
        }
        val path = Path().apply {
            moveTo(x(line[0].first), y(line[0].second))
            line.drop(1).forEach { (at, v) -> lineTo(x(at), y(v)) }
            lineTo(size.width, y(line.last().second))
        }
        drawPath(path, ink, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawText(measurer.measure(formatDay(from), axis), topLeft = Offset(0f, bottom + 2.dp.toPx()))
        val now = measurer.measure(t("сегодня"), axis)
        drawText(now, topLeft = Offset(size.width - now.size.width, bottom + 2.dp.toPx()))
    }
}

/** Группы: взятая ступень, чем она взята и сколько до следующей. */
@Composable
private fun AreasBlock(path: StrengthPath, byId: Map<String, Exercise>, onOpen: (String) -> Unit) {
    Block(top = 22.dp, bottom = 10.dp, cardBottom = 6.dp) {
        Text(t("Из чего сложился"), style = MaterialTheme.typography.titleLarge, color = Palette.Ivory, modifier = Modifier.padding(bottom = 4.dp))
        path.now.behind?.takeIf { path.total != null }?.let { b ->
            Text(
                if (b.area.single) t("Отстаёт {0}: с ней общий уровень вырастет быстрее всего.", b.area.inText) else t("Отстают {0}: с ними общий уровень вырастет быстрее всего.", b.area.inText),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextSecondary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        StrengthArea.entries.forEachIndexed { i, area ->
            if (i > 0) Hairline()
            val a = path.now.areas.firstOrNull { it.area == area }
            val rank = path.rank(area)
            if (rank == null) {
                val names = area.exercises.take(2).mapNotNull { byId[it]?.name?.uncap() }
                ListRow(area.title, subtitle = t("Подойдут {0}", names.joinToString(", ")), trailing = t("нет данных"))
            } else if (a == null) {
                ListRow(area.title, subtitle = t("За 16 недель подходов не было"), trailing = rank.title)
            } else {
                val g = path.goals.firstOrNull { it.area == area }
                val low = path.today(area)
                ListRow(
                    title = area.title,
                    subtitle = (if (g == null) a.exercise.name else t("{0}, ещё {1} до ступени «{2}»", a.exercise.name, left(g.now, g.target, g.reps), g.rank.title)) +
                        if (low == null) "" else t(". Сейчас {0}", low.title),
                    trailing = rank.title,
                    onClick = { onOpen(a.exercise.id) },
                )
            }
        }
    }
}

/** Что нужно для одного уровня: сначала то, что вы делаете, и по одному упражнению на группу, где подходов ещё нет. */
@Composable
private fun LevelSheet(level: StrengthLevel, o: OverallStrength, byId: Map<String, Exercise>, p: UserProfile, onDismiss: () -> Unit) {
    val rows = StrengthArea.entries.flatMap { a -> a.exercises.filter { it in o.standings }.ifEmpty { a.exercises.take(1) } }.mapNotNull { byId[it] }
    AppSheet(onDismiss) {
        Text(level.title, style = MaterialTheme.typography.titleLarge, color = Palette.Ivory)
        Text(level.about, style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary, modifier = Modifier.padding(top = 4.dp))
        Text(
            t("Сколько нужно при вашем весе {0}\u00A0кг, за один раз. У гантелей вес одной.", formatKg(p.weightKg)),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextSecondary,
            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
        )
        rows.forEach { e ->
            val need = StrengthLevels.steps(e.id, p.weightKg, p.sex)?.get(level.ordinal) ?: return@forEach
            val reps = e.id == StrengthLevels.PULL_UP
            val now = o.standings[e.id]?.value
            Hairline()
            ListRow(
                title = e.name,
                subtitle = when {
                    now == null -> t("Подходов пока нет")
                    now >= need - 1e-9 -> t("Есть, у вас {0}", shown(now, need, reps))
                    else -> t("У вас {0}, осталось {1}", shown(now, need, reps), left(now, need, reps))
                },
                trailing = amount(need, reps),
            )
        }
    }
}

private fun shown(now: Double, need: Double?, reps: Boolean): String = amount(ownResult(now, need).toDouble(), reps)

/** Все уровни одного упражнения: сколько нужно на каждый и где вы сейчас. */
@Composable
internal fun ExerciseLevelsSheet(e: Exercise, s: StrengthStanding, p: UserProfile, onDismiss: () -> Unit) {
    val steps = StrengthLevels.steps(e.id, p.weightKg, p.sex) ?: return
    AppSheet(onDismiss) {
        Text(t("Уровни"), style = MaterialTheme.typography.titleLarge, color = Palette.Ivory)
        Text(
            if (s.reps) t("{0}: повторов за подход. У вас {1}.", e.name, shown(s.value, s.next, true)) else t("{0}: максимум на один раз при вашем весе {1}\u00A0кг. У вас {2}.", e.name, formatKg(p.weightKg), shown(s.value, s.next, false)),
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.TextSecondary,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )
        StrengthLevel.entries.forEachIndexed { i, level ->
            Hairline()
            ListRow(
                title = level.title,
                subtitle = when {
                    level == s.level -> t("Вы здесь")
                    s.value >= steps[i] - 1e-9 -> t("Пройден")
                    else -> t("Осталось {0}", left(s.value, steps[i], s.reps))
                },
                trailing = amount(steps[i], s.reps),
            )
        }
    }
}
