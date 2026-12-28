package com.trenapp.ui.screens.progress

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.trenapp.domain.LevelNotes
import com.trenapp.domain.StrengthPath
import com.trenapp.domain.StrengthStep
import com.trenapp.i18n.t
import com.trenapp.i18n.uncap
import com.trenapp.ui.appContainer
import com.trenapp.ui.components.BodyPictures
import com.trenapp.ui.components.DigestArt
import com.trenapp.ui.components.OnCard
import com.trenapp.ui.components.PagePad
import com.trenapp.ui.components.ShareCard
import com.trenapp.ui.components.ShareFormat
import com.trenapp.ui.components.SharePart
import com.trenapp.ui.components.ShareSheet
import com.trenapp.ui.screens.workout.formatDate
import com.trenapp.ui.screens.workout.formatDay
import com.trenapp.ui.theme.Palette
import com.trenapp.ui.theme.Shades
import kotlinx.coroutines.launch

/**
 * Уровень, каким его показывают другим и на экране нового уровня.
 * @param rows чем он взят: группа с упражнением и результат
 */
data class LevelCard(val caption: String, val title: String, val notes: LevelNotes, val rows: List<Pair<String, String>>, val at: Long) {
    companion object {
        /** Общий уровень на сегодня. */
        fun of(path: StrengthPath) = LevelCard(
            t("Уровень силы"),
            path.rank?.title.orEmpty(),
            LevelNotes(path.taken),
            path.now.areas.sortedByDescending { it.standing.score }.map { "${it.area.title}, ${it.exercise.name.uncap()}" to resultText(it.standing.value, it.standing.reps) },
            System.currentTimeMillis(),
        )

        /**
         * Что взяли на этой тренировке; null — нового уровня нет. Первый результат группы новым уровнем не считается:
         * человек просто впервые сделал упражнение.
         */
        fun taken(path: StrengthPath, sessionId: Long): LevelMoment? {
            val steps = path.steps.filter { it.sessionId == sessionId }
            val main = steps.filter { it.isLevel && (it.area == null || it.before != null) }.maxWithOrNull(compareBy({ it.area == null }, { it.rank })) ?: return null
            val grown = steps.filter { it.area != null && it.exercise != null }.sortedByDescending { it.rank }
            val fresh = if (main.area == null) grown.mapNotNull { it.area }.toSet() else setOf(main.area)
            val caption = when {
                main.area != null -> t("Новый уровень: {0}", main.area.inText)
                main.before == null -> t("Ваш уровень силы")
                else -> t("Новый уровень силы")
            }
            val card = LevelCard(
                caption, main.rank.title, LevelNotes(path.taken, fresh),
                (if (main.area == null) grown else listOf(main)).map { "${it.area!!.title}, ${it.exercise!!.name.uncap()}" to resultText(it.value, it.exercise.id == com.trenapp.domain.StrengthLevels.PULL_UP) },
                main.at,
            )
            return LevelMoment(card, main, path.wayTo(main)?.let(::wayText))
        }
    }
}

/** @param way сколько шли от прошлого уровня; null — недолго или уровень первый */
class LevelMoment(val card: LevelCard, val step: StrengthStep, val way: String?)

/** Уровень картинкой: сторис, публикация или квадрат. */
object LevelCardImage {
    private const val PAD = 64f

    private class Look(val k: Float, val title: Float, val rows: Int, val row: Float, val words: Int)

    private fun look(f: ShareFormat) = when (f) {
        ShareFormat.STORY -> Look(k = 2.75f, title = 104f, rows = 5, row = 66f, words = 4)
        ShareFormat.POST -> Look(k = 2.5f, title = 88f, rows = 3, row = 62f, words = 3)
        ShareFormat.SQUARE -> Look(k = 2.3f, title = 76f, rows = 0, row = 0f, words = 2)
    }

    fun rows(format: ShareFormat): Int = look(format).rows

    suspend fun draw(context: Context, card: LevelCard, format: ShareFormat, shades: Shades, hidden: Set<SharePart>, words: String): Bitmap {
        val s = ShareSheet(context, format, shades)
        val look = look(format)
        val right = s.w - PAD
        val small = look.title * 0.42f
        val first = s.top + small
        val brand = s.brand(right, first - small * 0.3f)
        val beside = right - brand - PAD - 40f
        val wide = s.fitted(card.caption, PAD, first, small, 400, beside, shades.TextSecondary)
        // С днём недели дата влезает не всегда: тогда только число и месяц.
        if (SharePart.DATE !in hidden) listOf(formatDate(card.at), formatDay(card.at)).map { ", $it" }
            .firstOrNull { wide + s.measure(it, small, 400) <= beside }
            ?.let { s.text(it, PAD + wide, first, small, 400, shades.TextHint) }
        val base = first + look.title * 1.08f
        s.shrunk(card.title, PAD, base, look.title, 300, right - PAD)
        var y = base + look.title * 0.24f
        if (words.isNotBlank()) y = s.words(words, PAD, y + 14f, right - PAD, look.words)

        val rows = if (SharePart.LIFTS in hidden) emptyList() else card.rows.take(look.rows)
        val rowsTop = s.credit(PAD) - rows.size * look.row
        rows.forEachIndexed { i, (name, value) ->
            val line = rowsTop + (i + 1) * look.row - look.row * 0.32f
            s.line(PAD, right, rowsTop + i * look.row)
            val taken = s.text(value, right, line, 38f, 500, align = Paint.Align.RIGHT)
            s.fitted(name, PAD, line, 38f, 400, right - PAD - taken - 32f, shades.TextSecondary)
        }
        val from = y + 20f
        val to = rowsTop - 40f
        val art = DigestArt(s.face, look.k, shades, s.ground) { it }
        val picture = art.prepare(BodyPictures.load(context), card.notes, (right - PAD) / look.k, (to - from) / look.k, animated = false)
        art.draw(s.canvas, picture, PAD, from, captions = false)
        return s.bitmap
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareLevelSheet(card: LevelCard, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = appContainer().profileStore
    val scope = rememberCoroutineScope()
    var words by rememberSaveable { mutableStateOf("") }
    // Шторку показываем уже с содержимым: если оно появится следом, она остановится, не открывшись до конца.
    val hidden = store.shareHidden.collectAsState(null).value?.let(SharePart::of) ?: return
    OnCard {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.Card,
            scrimColor = Palette.Scrim,
        ) {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(start = PagePad, end = PagePad, bottom = 16.dp).navigationBarsPadding()) {
                Text(t("Поделиться уровнем"), style = MaterialTheme.typography.titleLarge, color = Palette.Ivory)
                Spacer(Modifier.height(14.dp))
                ShareCard(
                    name = t("KuwatUp-уровень"),
                    title = t("Поделиться уровнем"),
                    description = "${card.caption}: ${card.title}",
                    content = card.title to card.rows,
                    draw = { format, shades, text -> LevelCardImage.draw(context, card, format, shades, hidden, text) },
                    parts = { format -> listOfNotNull(SharePart.DATE, SharePart.LIFTS.takeIf { LevelCardImage.rows(format) > 0 && card.rows.isNotEmpty() }) },
                    hidden = hidden,
                    onHide = { part, hide -> scope.launch { store.setShareHidden(part.name, hide) } },
                    text = words,
                    onText = { words = it },
                )
            }
        }
    }
}
