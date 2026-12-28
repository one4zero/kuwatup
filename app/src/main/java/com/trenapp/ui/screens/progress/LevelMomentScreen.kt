package com.trenapp.ui.screens.progress

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.trenapp.i18n.t
import com.trenapp.ui.components.CardGap
import com.trenapp.ui.components.DigestFigure
import com.trenapp.ui.components.PagePad
import com.trenapp.ui.components.PillButton
import com.trenapp.ui.components.TonalButton
import com.trenapp.ui.theme.DigestType
import com.trenapp.ui.theme.Look
import com.trenapp.ui.theme.Palette

/** Новый уровень сразу после тренировки: фигура поворачивается тем, что выросло. Дальше — обычные итоги. */
@Composable
fun LevelMomentScreen(m: LevelMoment, onNext: () -> Unit) {
    var sharing by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onNext)
    Column(Modifier.fillMaxSize().background(Palette.Ground).navigationBarsPadding()) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val width = minOf(maxWidth - PagePad * 2, 440.dp)
            val rows = m.card.rows.take(3)
            val used = 190.dp + 30.dp * rows.size
            val tall = (maxHeight - used).coerceIn(300.dp, maxOf(300.dp, width * 1.5f))
            // С крупным шрифтом экран может не поместиться целиком.
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PagePad),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(m.card.caption, style = MaterialTheme.typography.bodyLarge, color = Palette.TextSecondary, textAlign = TextAlign.Center)
                Text(m.card.title, style = DigestType.level, color = Palette.Ivory, textAlign = TextAlign.Center)
                DigestFigure(m.card.notes, width, tall, Modifier.padding(top = 14.dp, bottom = 12.dp))
                rows.forEach { (name, value) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(name, style = DigestType.row, color = Palette.TextSecondary, modifier = Modifier.weight(1f).alignByBaseline())
                        Text(value, style = DigestType.value, color = Palette.Ivory, modifier = Modifier.alignByBaseline().padding(start = 12.dp))
                    }
                }
                val was = m.step.before?.level
                if (m.way != null && was != null) {
                    Text(t("Путь от «{0}» занял {1}", was.of, m.way), style = DigestType.row, color = Palette.TextSecondary, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
        }
        Row(
            Modifier.padding(horizontal = if (Look.flat) PagePad else CardGap, vertical = 12.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TonalButton(t("Поделиться"), { sharing = true }, Modifier.weight(1f).fillMaxHeight())
            PillButton(t("К итогам"), onNext, Modifier.weight(1f).fillMaxHeight())
        }
    }
    if (sharing) ShareLevelSheet(m.card) { sharing = false }
}
