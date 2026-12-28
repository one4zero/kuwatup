package com.trenapp.ui.screens.profile

import com.trenapp.BuildConfig
import com.trenapp.i18n.t
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trenapp.domain.WorkoutLive
import com.trenapp.ui.appContainer
import com.trenapp.ui.components.Hairline
import com.trenapp.ui.components.ListRow
import com.trenapp.ui.components.SegmentedPills
import com.trenapp.ui.components.AppSwitch
import com.trenapp.ui.theme.Palette
import kotlinx.coroutines.launch

private val restOptions = listOf(60, 90, 120, 180)

internal fun restLabel(sec: Int) = if (sec % 60 == 0) t("{0} мин", sec / 60) else "${sec / 60}:${"%02d".format(sec % 60)}"

/** Отдых и таймер у камеры. Сигналы и значок — в «Уведомлениях». */
@Composable
fun TrainingSettingsScreen(onBack: () -> Unit) {
    val store = appContainer().profileStore
    val status = rememberSignalStatus()
    val profile by store.profile.collectAsStateWithLifecycle(initialValue = null)
    val capsule by store.capsuleOn.collectAsStateWithLifecycle(initialValue = null)
    SubScreen(t("Тренировка"), onBack) {
        // Пока настройки читаются, ничего не рисуем: иначе выключатели мелькнули бы не в том положении.
        val s = status ?: return@SubScreen
        val p = profile ?: return@SubScreen
        val c = capsule ?: return@SubScreen
        item { RestBlock(p.restTimerSec) }
        item { CapsuleBlock(s, c) }
    }
}

/** Всё об уведомлениях в одном месте: сигналы, значок, разрешения и вход в настройки телефона. */
@Composable
fun NotificationSettingsScreen(onBack: () -> Unit) {
    val store = appContainer().profileStore
    val status = rememberSignalStatus()
    val signals by store.signals.collectAsStateWithLifecycle(initialValue = null)
    val liveIcon by store.liveIconOn.collectAsStateWithLifecycle(initialValue = null)
    // Что-то мешало при входе — разрешения сверху. Порядок до выхода не меняем: иначе раздел уехал бы из-под пальца.
    var troubled by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(status != null) { if (troubled == null && status != null) troubled = !status.essentialOk }
    SubScreen(t("Уведомления"), onBack) {
        val s = status ?: return@SubScreen
        val on = signals ?: return@SubScreen
        val icon = liveIcon ?: return@SubScreen
        val first = troubled ?: return@SubScreen
        if (first) item(key = "allow") { AllowBlock(s, band = true) }
        item(key = "signals") { SignalsBlock(on, band = !first) }
        item(key = "live") { LiveBlock(icon, band = first) }
        if (!first) item(key = "allow") { AllowBlock(s, band = true) }
    }
}

/** Звук и вибрация в конце отдыха и когда вышло время планки. */
@Composable
private fun SignalsBlock(signals: Pair<Boolean, Boolean>, band: Boolean) {
    val container = appContainer()
    val scope = rememberCoroutineScope()

    SettingsBlock(t("Сигналы"), t("Конец отдыха и времени планки, даже если приложение свёрнуто или экран погашен."), band) {
        SwitchRow(t("Звук"), t("Короткий сигнал, за 10 секунд тихий"), signals.first) { on -> scope.launch { container.profileStore.setSound(on) } }
        Hairline()
        SwitchRow(t("Вибрация"), null, signals.second) { on -> scope.launch { container.profileStore.setVibration(on) } }
    }
}

/** Уведомление идущей тренировки: со значком в строке состояния или только в шторке. */
@Composable
private fun LiveBlock(liveIcon: Boolean, band: Boolean) {
    val container = appContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    SettingsBlock(t("Пока идёт тренировка"), null, band) {
        SwitchRow(
            t("Значок в строке состояния"),
            if (liveIcon) t("Виден слева вверху, пока идёт тренировка") else t("Тренировка только в шторке, одной строкой"),
            liveIcon,
        ) { on ->
            scope.launch {
                container.profileStore.setLiveIcon(on)
                WorkoutLive.refresh(context)
            }
        }
    }
}

/** Разрешения с состоянием каждого и вход в системные настройки уведомлений. */
@Composable
private fun AllowBlock(status: SignalStatus, band: Boolean) {
    val context = LocalContext.current
    SettingsBlock(t("Чтобы сигнал точно пришёл"), if (status.essentialOk) t("Всё нужное включено") else t("Есть что включить"), band) {
        SignalChecklist(status, overlayRow = false)
        Hairline()
        ListRow(
            title = t("Настройки уведомлений в телефоне"),
            subtitle = t("Категории, звук и экран блокировки"),
            onClick = { context.openNotificationSettings() },
        )
    }
}

@Composable
private fun RestBlock(restSec: Int) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    SettingsBlock(t("Отдых между подходами"), t("Для свободных тренировок. В программе отдых задан у каждого упражнения.")) {
        SegmentedPills(
            options = restOptions.map(::restLabel),
            selected = restOptions.indexOf(restSec),
            onSelect = { i -> scope.launch { container.profileStore.setRestTimer(restOptions[i]) } },
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}

/** Таймер у камеры, пока открыто другое приложение. */
@Composable
private fun CapsuleBlock(status: SignalStatus, capsule: Boolean) {
    val container = appContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shown = status.overlay && capsule

    SettingsBlock(t("Когда приложение свёрнуто"), null, band = true) {
        SwitchRow(
            t("Таймер у камеры"),
            if (status.overlay) t("Отдых в небольшой капсуле вверху экрана") else t("Отдых в капсуле вверху экрана. Понадобится разрешение «Поверх других приложений»"),
            shown,
        ) { on ->
            scope.launch { container.profileStore.setCapsule(on) }
            if (on && !status.overlay) context.openOverlaySettings()
        }
        if (shown && !BuildConfig.STORE) {
            // Это уведомление шлёт сама система, и приложение убрать его не может: подсказываем, где оно скрывается.
            Text(
                t("Android при этом пишет «KuwatUp поверх других приложений». Чтобы скрыть, зажмите это уведомление в шторке."),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextHint,
                modifier = Modifier.padding(end = 56.dp, bottom = 10.dp),
            )
        }
    }
}

/** Переключается нажатием на всю строку, а не только на сам переключатель. */
@Composable
internal fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .toggleable(checked, source, indication = null, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Ivory)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
        }
        AppSwitch(checked, onChange = null, source)
    }
}
