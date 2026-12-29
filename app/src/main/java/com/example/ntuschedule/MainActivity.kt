package com.example.ntuschedule

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import com.ntu.electricity.EcoCheck
import kotlinx.coroutines.launch

val LocalRepo = staticCompositionLocalOf<CourseRepository> { error("Missing repository") }
val LocalSchedule = compositionLocalOf<ScheduleData> { error("Missing schedule") }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as ScheduleApp).repo
        setContent {
            val data by repo.data.collectAsStateWithLifecycle()
            NtuScheduleTheme(data?.accent ?: 0, data?.options ?: ViewOptions()) {
                Surface(Modifier.fillMaxSize()) {
                    val model = data
                    if (model == null) Box(contentAlignment = Alignment.Center) { LoadingIndicator() }
                    else CompositionLocalProvider(LocalRepo provides repo, LocalSchedule provides model) {
                        val nav = rememberNavController()
                        ScheduleNavigation(nav)
                        val entry by nav.currentBackStackEntryAsState()
                        DailyUpdateHost(onHome = entry?.destination?.route == "schedule")
                    }
                }
            }
        }
    }
}

private fun NavGraphBuilder.page(route: String, content: @Composable (NavBackStackEntry) -> Unit) {
    composable(route) { entry ->
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { content(entry) }
    }
}

@Composable
internal fun ScheduleNavigation(nav: NavHostController) {
    val repo = LocalRepo.current
    val profileId = LocalSchedule.current.current.id
    val scope = key(profileId) { rememberCoroutineScope() }
    val notices = remember(profileId) { SnackbarHostState() }
    val reduced = LocalSchedule.current.options.reduceMotion
    val travel = with(LocalDensity.current) { 36.dp.roundToPx() }
    val motion = MaterialTheme.motionScheme
    // Separate the two fades so text from adjacent screens stays legible.
    fun arrive(sign: Int): EnterTransition {
        if (reduced) return fadeIn(tween(110, 45))
        return fadeIn(tween(210, 80, LinearOutSlowInEasing)) +
            slideInHorizontally(motion.defaultSpatialSpec()) { sign * travel }
    }
    fun depart(sign: Int): ExitTransition {
        if (reduced) return fadeOut(tween(75))
        return fadeOut(tween(115, easing = FastOutLinearInEasing)) +
            slideOutHorizontally(tween(245, easing = FastOutSlowInEasing)) { sign * travel }
    }
    // Navigation can start a predictive pop and finish it as a regular pop.
    // Seek the very same transitions on either edge, including after a fling.
    val returnEnter = arrive(-1)
    val returnExit = depart(1)
    val back: () -> Unit = { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
    NavHost(
        navController = nav,
        startDestination = "schedule",
        enterTransition = { arrive(1) },
        exitTransition = { depart(-1) },
        popEnterTransition = { returnEnter },
        popExitTransition = { returnExit },
        predictivePopEnterTransition = { _ -> returnEnter },
        predictivePopExitTransition = { _ -> returnExit }
    ) {
        page("schedule") {
            ScheduleScreen(onImport = { go("import") }, onSettings = { go("settings") },
                onProfile = { go("profile/$it") }, onElectricity = { go("electricity") },
                onExams = { go("exams") }, onRooms = { go("rooms") })
        }
        page("electricity") { EcoCheck(onBack = back) }
        page("exams") { ExamScreen(back = back) }
        page("rooms") { RoomScreen(back) }
        page("settings") {
            SettingsScreen(back, { go("appearance") }, { go("profile/$it") }, { go("about") },
                { go("layout") }, { go("options") }, { go("bells/$it") }, { go("subjects") }, { go("backup") })
        }
        page("layout") { LayoutEditor(null, back) }
        page("layout/{id}") { entry -> LayoutEditor(entry.arguments?.getString("id"), back) }
        page("bells/{id}") { BellSettingsScreen(it.arguments?.getString("id").orEmpty(), back) }
        page("backup") { BackupScreen(back) }
        page("subjects") { SubjectScreen(back) }
        page("options") { OptionsScreen(back) { go("agendaOptions") } }
        page("agendaOptions") { AgendaOptionsScreen(back) }
        page("appearance") { AppearanceScreen(back) }
        page("about") { AboutScreen(back) }
        page("profile/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            ProfileSettingsScreen(id, back, { go("layout/$id") }, { go("bells/$id") })
        }
        page("import") {
            LoginScreen(back) { id, notice ->
                scope.launch {
                    notices.currentSnackbarData?.dismiss()
                    val action = notices.showSnackbar(notice)
                    val snapshot = notice.snapshotId
                    if (snapshot != null && action == SnackbarResult.ActionPerformed) {
                        repo.write {
                            val count = repo.dao.restoreSnapshot(id, snapshot)
                            scope.launch { notices.showSnackbar(ImportNotice("已撤销本次课表更新", "已恢复 $count 条课程记录")) }
                        }
                    }
                }
            }
        }
    }
    val current by nav.currentBackStackEntryAsState()
    if (current?.destination?.route == "schedule") Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        ImportNoticeHost(notices, Modifier.align(Alignment.BottomCenter))
    } else LaunchedEffect(current) { notices.currentSnackbarData?.dismiss() }
}
