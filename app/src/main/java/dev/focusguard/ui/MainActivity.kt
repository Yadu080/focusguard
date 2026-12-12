package dev.focusguard.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.focusguard.R
import dev.focusguard.data.UsageReader
import dev.focusguard.design.LookStore
import dev.focusguard.domain.Schedule
import dev.focusguard.domain.ScheduleRules
import dev.focusguard.protect.Protection
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // So a light theme does not flash black before the first frame.
        window.setBackgroundDrawable(ColorDrawable(LookStore.read(this).palette(this).background))
        enableEdgeToEdge()
        setContent { FocusGuardApp() }
    }
}

private const val DEFAULT_MINUTES = 30

/** Monday to Friday. */
private const val WEEKDAYS = 0b001_1111

@Composable
private fun FocusGuardApp(
    model: MainViewModel = viewModel(),
    focus: FocusViewModel = viewModel(),
    stats: StatsViewModel = viewModel(),
) {
    val state by model.home.collectAsStateWithLifecycle()
    val draft by model.draft.collectAsStateWithLifecycle()
    val statsState by stats.state.collectAsStateWithLifecycle()
    val appearance by model.appearance.collectAsStateWithLifecycle()
    val installed by model.installed.collectAsStateWithLifecycle()
    val focusState by focus.state.collectAsStateWithLifecycle()

    // Start on Limits if something is missing, else on Focus.
    val context = LocalContext.current
    var tab by rememberSaveable {
        val ready = Protection.guardOn(context) && UsageReader(context).hasAccess()
        mutableStateOf(if (ready) Tab.FOCUS else Tab.LIMITS)
    }
    val shown = tab
    var inSettings by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var settingSelected by rememberSaveable { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf(LimitSection.DAILY) }
    var pickingForSchedule by rememberSaveable { mutableStateOf(false) }
    // An app chosen on the statistics page that has no limit yet: its name and label.
    var limiting by rememberSaveable { mutableStateOf<List<String>?>(null) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    // Usage and permissions change while the app is in the background.
    LifecycleResumeEffect(Unit) {
        model.refresh()
        focus.onForeground()
        onPauseOrDispose {}
    }
    LifecycleResumeEffect(shown) {
        if (shown == Tab.STATS) stats.load()
        onPauseOrDispose {}
    }
    val heldMessage = stringResource(R.string.strict_held)
    LaunchedEffect(Unit) { model.held.collect { snackbar.showSnackbar(heldMessage) } }

    val palette = appearance.palette(isSystemInDarkTheme())
    // Status and navigation bar icons must contrast with the chosen theme, not the system's.
    val activity = LocalActivity.current as ComponentActivity
    DisposableEffect(palette.dark) {
        val style = if (palette.dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        onDispose {}
    }

    fun closePicker() {
        picking = false
        selected = emptyList()
    }

    FocusGuardTheme(palette) {
        if (inSettings) {
            BackHandler { inSettings = false }
            SettingsScreen(
                appearance = appearance,
                switches = focusState.switches,
                onBack = { inSettings = false },
                onAppearance = model::choose,
                onSwitches = focus::set,
                pending = state?.pending.orEmpty(),
                onStrict = model::setStrict,
                onApply = model::apply,
                onCancel = model::cancel,
            )
        } else if (draft != null && pickingForSchedule) {
            val schedule = draft!!
            BackHandler { pickingForSchedule = false }
            PickerScreen(
                apps = installed,
                limited = emptySet(),
                selected = schedule.apps.toList(),
                onToggle = {
                    val apps = if (it in schedule.apps) schedule.apps - it else schedule.apps + it
                    model.draft.value = schedule.copy(apps = apps)
                },
                onBack = { pickingForSchedule = false },
                onContinue = { pickingForSchedule = false },
                buttonText = if (schedule.apps.isEmpty()) stringResource(R.string.done)
                else pluralStringResource(R.plurals.schedule_use, schedule.apps.size, schedule.apps.size),
                allowNone = true,
                title = R.string.schedule_choose_title,
            )
        } else if (draft != null) {
            val schedule = draft!!
            BackHandler { model.draft.value = null }
            ScheduleEditor(
                draft = schedule,
                onChange = { model.draft.value = it },
                onPickApps = {
                    model.loadInstalled()
                    pickingForSchedule = true
                },
                onSave = {
                    model.saveSchedule(schedule.copy(name = schedule.name.trim()))
                    model.draft.value = null
                },
                onDelete = if (schedule.id == 0L) null else {
                    {
                        model.removeSchedule(schedule.id)
                        model.draft.value = null
                    }
                },
                onBack = { model.draft.value = null },
            )
        } else if (picking) {
            BackHandler { closePicker() }
            PickerScreen(
                apps = installed,
                limited = state?.rows?.map { it.packageName }?.toSet().orEmpty(),
                selected = selected,
                onToggle = { selected = if (it in selected) selected - it else selected + it },
                onBack = ::closePicker,
                onContinue = { settingSelected = true },
            )
        } else {
            val nightFocus = stringResource(R.string.schedule_night_focus)
            val mySchedule = stringResource(R.string.schedule_default_name)
            Scaffold(
                topBar = {
                    PageBar(shown, focusState, state?.protecting) { inSettings = true }
                },
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = { TabBar(shown) { tab = it } },
                floatingActionButton = {
                    if (shown == Tab.LIMITS && section == LimitSection.DAILY) {
                        AddButton(R.string.add_apps) {
                            model.loadInstalled()
                            picking = true
                        }
                    } else if (shown == Tab.LIMITS) {
                        AddButton(R.string.schedule_new) {
                            model.draft.value = Schedule(
                                name = mySchedule, startMinute = 9 * 60, endMinute = 17 * 60,
                                days = WEEKDAYS, allowOnly = false, apps = emptySet(),
                            )
                        }
                    }
                },
            ) { insets ->
                when (shown) {
                    Tab.FOCUS -> FocusScreen(
                        state = focusState,
                        padding = insets,
                        onPlan = focus::choose,
                        onStart = focus::start,
                        onStop = focus::stop,
                        onPause = focus::pause,
                        onResume = focus::resume,
                        onScene = focus::play,
                        onSwitches = focus::set,
                        onAnnounced = focus::announced,
                    )
                    Tab.LIMITS -> HomeScreen(
                        state = state,
                        padding = insets,
                        section = section,
                        onSection = { section = it },
                        onEdit = { editing = it.packageName },
                        onEnabled = { row, enabled -> model.setEnabled(row.packageName, enabled) },
                        onSchedule = { model.draft.value = it },
                        onScheduleEnabled = { schedule, on -> model.setScheduleEnabled(schedule.id, on) },
                        onNightFocus = {
                            // Everything but the chosen apps (and calls) closes overnight.
                            model.draft.value = Schedule(
                                name = nightFocus, startMinute = 21 * 60, endMinute = 7 * 60,
                                days = ScheduleRules.EVERY_DAY, allowOnly = true, apps = emptySet(),
                            )
                        },
                        onApply = model::apply,
                        onCancel = model::cancel,
                    )
                    Tab.STATS -> StatsScreen(statsState, insets) { app ->
                        if (state?.rows?.any { it.packageName == app.packageName } == true) editing = app.packageName
                        else limiting = listOf(app.packageName, app.label)
                    }
                    Tab.NIB -> NibScreen(focusState, insets)
                }
            }
        }

        val row = state?.rows?.firstOrNull { it.packageName == editing }
        if (row != null) {
            LimitSheet(
                title = row.label,
                iconPackage = row.packageName,
                initialMinutes = row.limitMinutes,
                onSave = {
                    model.setLimit(listOf(row.packageName), it)
                    editing = null
                },
                onRemove = {
                    editing = null
                    model.remove(row.packageName) {
                        scope.launch {
                            val result = snackbar.showSnackbar(
                                message = resources.getString(R.string.removed, row.label),
                                actionLabel = resources.getString(R.string.undo),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) model.restore(row)
                        }
                    }
                },
                onDismiss = { editing = null },
            )
        }

        limiting?.let { (packageName, label) ->
            LimitSheet(
                title = label,
                iconPackage = packageName,
                initialMinutes = DEFAULT_MINUTES,
                onSave = {
                    model.setLimit(listOf(packageName), it)
                    limiting = null
                    stats.load()
                },
                onRemove = null,
                onDismiss = { limiting = null },
            )
        }

        if (settingSelected && selected.isNotEmpty()) {
            val single = installed?.firstOrNull { it.packageName == selected.singleOrNull() }
            LimitSheet(
                title = single?.label
                    ?: pluralStringResource(R.plurals.apps_selected, selected.size, selected.size),
                iconPackage = single?.packageName,
                initialMinutes = DEFAULT_MINUTES,
                onSave = {
                    model.setLimit(selected, it)
                    settingSelected = false
                    closePicker()
                },
                onRemove = null,
                onDismiss = { settingSelected = false },
            )
        }
    }
}

/** The heading of the current tab, with its status pill and the gear. */
@Composable
private fun PageBar(tab: Tab, focus: FocusState, protecting: Boolean?, onSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    TopBar(
        title = stringResource(
            when (tab) {
                Tab.FOCUS -> R.string.focus_title
                Tab.STATS -> R.string.tab_stats
                Tab.NIB -> R.string.nib_title
                else -> R.string.app_name
            },
        ),
        onSettings = onSettings,
        trailing = {
            if (tab == Tab.FOCUS && focus.streak > 0) {
                Pill(pluralStringResource(R.plurals.streak, focus.streak, focus.streak), colors.primary)
            } else if (tab == Tab.LIMITS && protecting != null) {
                // Tapping the warning leads to the missing permission.
                Pill(
                    stringResource(if (protecting) R.string.protection_on else R.string.protection_off),
                    if (protecting) colors.primary else colors.error,
                    Modifier.clickable(onClick = onSettings),
                )
            }
        },
    )
}

private enum class Tab(val label: Int, val icon: Int) {
    FOCUS(R.string.tab_focus, R.drawable.ic_focus),
    LIMITS(R.string.tab_limits, R.drawable.ic_limits),
    STATS(R.string.tab_stats, R.drawable.ic_stats),
    NIB(R.string.tab_nib, R.drawable.ic_nib),
}

@Composable
private fun TabBar(current: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == current,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                    indicatorColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}

@Composable
private fun AddButton(label: Int, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
        text = { Text(stringResource(label), fontWeight = FontWeight.SemiBold) },
    )
}
