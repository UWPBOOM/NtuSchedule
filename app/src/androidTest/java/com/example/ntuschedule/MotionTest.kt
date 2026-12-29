package com.example.ntuschedule

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MotionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val date = LocalDate.of(2026, 12, 24)

    private fun schedule(options: ViewOptions = ViewOptions()): ScheduleData {
        val profile = ScheduleProfile(name = "动画测试")
        val course = CourseParser.parse("""{"kbList":[
            {"kcmc":"排版实践","xqj":"4","jcs":"1-2","zcd":"1-16周"}
        ]}""").courses.single().copy(profileId = profile.id)
        return ScheduleData(listOf(profile), listOf(course), mutablePreferencesOf(
            Prefs.start to date.monday().pickerMillis(), Prefs.options to options.encode()
        ))
    }

    @Test fun wholeWeekPracticesUseTheDisplayedRowInBothViews() {
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "整周实践")
        val names = listOf("专业实习", "工程训练", "课程设计")
        val courses = names.mapIndexed { i, name ->
            Course(i + 1, profile.id, name, "李老师", "实验室", 0, 0, 0,
                if (i == 0) "1,2" else "1", i)
        }
        val data = ScheduleData(listOf(profile), courses, mutablePreferencesOf(Prefs.start to date.monday().pickerMillis()))
        val selection = mutableStateOf(false to 1)
        val hit = mutableStateOf<CourseHit?>(null)
        var background = Color.Unspecified
        compose.setContent {
            NtuScheduleTheme(0) {
                background = MaterialTheme.colorScheme.surfaceContainerLowest
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface {
                        Box(Modifier.fillMaxSize()) {
                            val (grid, week) = selection.value
                            val day = date.plusWeeks(week - 1L)
                            val now = day.atTime(9, 30)
                            androidx.compose.runtime.key(grid, week) {
                                if (grid) WeekGrid(data.calendar, week, now) { hit.value = it }
                                else Agenda(data.calendar, day, now, { hit.value = it }, { 0f })
                            }
                            hit.value?.let { CourseDetails(it, false, onClose = { hit.value = null }, onEdit = {}) }
                        }
                    }
                }
            }
        }
        for (grid in listOf(false, true)) {
            for (week in 1..2) {
                compose.runOnIdle { selection.value = grid to week }
                val count = if (week == 1) 3 else 1
                repeat(count) { index ->
                    val row = compose.onNodeWithText(names[index])
                    row.performScrollTo().assertIsDisplayed()
                    val bounds = row.fetchSemanticsNode().boundsInRoot
                    row.performClick()
                    compose.onNodeWithText("实践课程，时间待定").assertIsDisplayed()
                    val origin = compose.runOnIdle { requireNotNull(hit.value?.origin) }
                    assertEquals(background, origin.surface.color)
                    assertEquals(groupShape(index, count), origin.surface.shape)
                    assertEquals(bounds.height, origin.bounds.height, 1f)
                    assertTrue(origin.lifted)
                    if (grid) compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
                    else compose.onNodeWithContentDescription("关闭详情").performClick()
                    compose.onNodeWithText("课程详情").assertDoesNotExist()
                    row.assertIsDisplayed()
                    assertFalse(origin.lifted)
                }
            }
        }
    }

    private fun weekWithDetails(grid: Modifier = Modifier, schedule: () -> ScheduleData): State<CourseHit?> {
        val app = compose.activity.application as ScheduleApp
        val hit = mutableStateOf<CourseHit?>(null)
        compose.setContent {
            val data = schedule()
            NtuScheduleTheme(0, data.options) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface {
                        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            Box(grid) { WeekGrid(data.calendar, 1, date.atTime(12, 30)) { hit.value = it } }
                            hit.value?.let { CourseDetails(it, false, onClose = { hit.value = null }, onEdit = {}) }
                        }
                    }
                }
            }
        }
        return hit
    }

    @Test fun weeklyCardKeepsItsPixelsWhenDetailsTakeOverAndWhenTheyReturn() {
        val base = schedule(ViewOptions(night = 2))
        val styles = listOf(
            GridLayout.outline.copy(radius = 26, width = 70, opacity = 46),
            GridLayout.clear.copy(radius = 8, opacity = 70),
            GridLayout(radius = 0)
        )
        val style = mutableStateOf(styles.first())
        val hit = weekWithDetails { base.preview(base.current.id, style.value) }
        val cell = compose.onNodeWithContentDescription("排版实践", substring = true)
        for (layout in styles) {
            compose.runOnIdle { style.value = layout }
            val bounds = cell.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val width = bounds.width.toInt()
            val height = bounds.height.toInt()
            fun pixels() = IntArray(width * height).also {
                compose.onRoot().captureToImage().readPixels(it, bounds.left.toInt(), bounds.top.toInt(), width, height)
            }
            val before = pixels()
            val clock = compose.mainClock
            clock.autoAdvance = false
            try {
                // Bypass the platform ripple so the handoff frame can be compared to the resting card.
                cell.performSemanticsAction(SemanticsActions.OnClick)
                val origin = compose.runOnUiThread { requireNotNull(hit.value).origin }
                repeat(5) { if (!origin.lifted) clock.advanceTimeByFrame() }
                assertTrue(origin.lifted)
                assertEquals(RoundedCornerShape(layout.radius.dp), origin.surface.shape)
                assertEquals(layout.opacity / 100f, origin.surface.color.alpha, .005f)
                assertEquals(layout.cardStyle == 2, origin.surface.border != null)
                assertEquals(layout.cardStyle == 1, origin.surface.stripe != null)
                val handoff = pixels()
                val changed = before.indices.count { before[it] != handoff[it] }
                // Allow subpixel antialiasing at the perimeter, but no lost text or new fill.
                assertTrue("Style ${layout.cardStyle} changed $changed of ${before.size} pixels",
                    changed < before.size * .02f)
                clock.advanceTimeBy(if (layout.cardStyle == 1) 112 else 550)
                compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
                clock.advanceTimeBy(550)
                assertFalse(origin.lifted)
                assertNull(hit.value)
                assertArrayEquals(before, pixels())
            } finally {
                clock.autoAdvance = true
            }
        }
    }

    @Test fun partiallyScrolledConflictKeepsItsFullShapeAndBothCourses() {
        val base = schedule()
        val first = base.all.single().copy(id = 1)
        val data = ScheduleData(base.profiles, listOf(first, first.copy(id = 2, name = "设计基础")),
            mutablePreferencesOf(Prefs.start to date.monday().pickerMillis(), Prefs.layout to GridLayout.outline.encode()))
        val hit = weekWithDetails(Modifier.height(260.dp)) { data }
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 45f) }
        compose.onNodeWithContentDescription("共2门课程冲突", substring = true).performTouchInput { click() }
        compose.onNodeWithText("2 门课程时间冲突").assertIsDisplayed()
        compose.onNodeWithText("设计基础").assertExists()
        val selected = compose.runOnIdle { requireNotNull(hit.value) }
        assertEquals(2, selected.group.allCourses.size)
        assertTrue(selected.origin.fullBounds.top < selected.origin.bounds.top)
        assertTrue(selected.origin.lifted)
        compose.onNodeWithContentDescription("关闭详情").performClick()
        compose.waitForIdle()
        assertFalse(selected.origin.lifted)
    }

    @Test fun reducedMotionFadesDetailsWithoutMovingTheWeeklyCell() {
        val data = schedule(ViewOptions(reduceMotion = true))
        val hit = weekWithDetails { data }
        val cell = compose.onNodeWithContentDescription("排版实践", substring = true)
        cell.performClick()
        compose.onNodeWithText("课程详情").assertIsDisplayed()
        assertFalse(compose.runOnIdle { requireNotNull(hit.value).origin.lifted })
        compose.onNodeWithContentDescription("关闭详情").performClick()
        compose.onNodeWithText("课程详情").assertDoesNotExist()
        cell.assertIsDisplayed()
    }

    @Test fun newCourseStartsEmptyAndEditsKeepSavedWeeks() {
        val app = compose.activity.application as ScheduleApp
        val data = schedule()
        val editing = mutableStateOf(false)
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    androidx.compose.runtime.key(editing.value) {
                        val existing = if (editing.value) data.all.single().copy(weeks = "2,7,14") else null
                        CourseEditor(existing, date.plusWeeks(17)) {}
                    }
                }
            }
        }
        fun checkWeeks(expected: Set<Int>) {
            for (week in 1..data.calendar.term.weeks) {
                val item = compose.onNodeWithText(week.toString())
                if (week in expected) item.assertIsSelected() else item.assertIsNotSelected()
            }
        }
        checkWeeks(emptySet())
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("新课程")
        compose.onNodeWithText("保存课程").assertIsNotEnabled()
        compose.onNodeWithText("7").performScrollTo().performClick()
        compose.onNodeWithText("保存课程").assertIsEnabled()
        checkWeeks(setOf(7))
        val available = (1..data.calendar.term.weeks).toSet()
        compose.onNodeWithText("单周").performScrollTo().performClick()
        checkWeeks(available.filter { it % 2 == 1 }.toSet())
        compose.onNodeWithText("双周").performClick()
        checkWeeks(available.filter { it % 2 == 0 }.toSet())
        compose.onNodeWithText("全选").performClick()
        checkWeeks(available)
        compose.onNodeWithText("清空").performClick()
        checkWeeks(emptySet())
        compose.runOnIdle { editing.value = true }
        compose.onNodeWithText("编辑课程").assertExists()
        checkWeeks(setOf(2,7,14))
    }

    @Test fun sameShortReturnOnBothEdgesAfterScrollingAndCancelling() {
        val app = compose.activity.application as ScheduleApp
        val data = schedule()
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { ScheduleNavigation(rememberNavController()) }
                }
            }
        }
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.onNodeWithContentDescription("设置").performClick()
        val title = compose.onNodeWithText("设置")
        val x = title.getUnclippedBoundsInRoot().left
        fun hold(edge: Int, cancel: Boolean) {
            val start = if (edge == BackEventCompat.EDGE_LEFT) 0f else 720f
            compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(start, 420f, 0f, edge)) }
            compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(360f, 420f, .52f, edge)) }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("添加").assertExists()
            val moved = title.getUnclippedBoundsInRoot().left - x
            assertTrue("Unexpected translation $moved", moved in 0.dp..37.dp)
            compose.runOnIdle {
                if (cancel) dispatcher.dispatchOnBackCancelled() else dispatcher.onBackPressed()
            }
            compose.waitForIdle()
        }
        hold(BackEventCompat.EDGE_LEFT, true)
        title.assertIsDisplayed()
        compose.onRoot().performTouchInput { swipeUp(startY = height * .76f, endY = height * .25f) }
        compose.onNodeWithText("关于 NTU 课程表").assertIsDisplayed()
        hold(BackEventCompat.EDGE_RIGHT, true)
        compose.onNodeWithText("关于 NTU 课程表").assertIsDisplayed()
        hold(BackEventCompat.EDGE_LEFT, false)
        compose.onNodeWithContentDescription("设置").assertIsDisplayed()
        title.assertDoesNotExist()
    }

    @Test fun focusAndCustomAgendaCardRecoverTheirOwnShapeAndColorInDarkMode() {
        val data = schedule(ViewOptions(night = 2, agenda = AgendaStyle(radius = 37, opacity = 63, cardStyle = 2)))
        val app = compose.activity.application as ScheduleApp
        val hit = mutableStateOf<CourseHit?>(null)
        var primary = Color.Unspecified
        compose.setContent {
            NtuScheduleTheme(0, data.options) {
                primary = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface {
                        Box(Modifier.fillMaxSize()) {
                            Agenda(data.calendar, date, date.plusDays(1).atStartOfDay(), { hit.value = it }, { 0f })
                            hit.value?.let { CourseDetails(it, false, onClose = { hit.value = null }, onEdit = {}) }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("第一节课").performClick()
        compose.onNodeWithText("课程详情").assertIsDisplayed()
        val focus = compose.runOnIdle { requireNotNull(hit.value?.origin) }
        assertEquals(RoundedCornerShape(32.dp), focus.surface.shape)
        assertEquals(primary, focus.surface.color)
        assertTrue(focus.lifted)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("课程详情").assertDoesNotExist()
        assertFalse(focus.lifted)
        compose.onAllNodesWithText("排版实践").onLast().performClick()
        compose.onNodeWithText("课程详情").assertIsDisplayed()
        val card = compose.runOnIdle { requireNotNull(hit.value?.origin) }
        assertNotSame(focus, card)
        assertEquals(RoundedCornerShape(37.dp), card.surface.shape)
        assertEquals(.63f, card.surface.color.alpha, .005f)
        assertTrue(card.lifted)
        compose.onNodeWithContentDescription("关闭详情").performClick()
        compose.onNodeWithText("课程详情").assertDoesNotExist()
        assertFalse(card.lifted)
        compose.onAllNodesWithText("排版实践").assertCountEquals(2)
        // Interrupt the next expansion before the new surface has settled.
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("第一节课").performClick()
            compose.mainClock.advanceTimeBy(96)
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.mainClock.advanceTimeBy(650)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText("课程详情").assertDoesNotExist()
        compose.onNodeWithText("第一节课").assertIsDisplayed()
        assertFalse(focus.lifted)
    }
}
