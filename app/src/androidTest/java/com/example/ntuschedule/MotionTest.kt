package com.example.ntuschedule

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
                    val origin = compose.runOnIdle { requireNotNull(hit.value?.agenda) }
                    assertEquals(background, origin.color)
                    assertEquals(groupShape(index, count), origin.shape)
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
        val focus = compose.runOnIdle { requireNotNull(hit.value?.agenda) }
        assertEquals(RoundedCornerShape(32.dp), focus.shape)
        assertEquals(primary, focus.color)
        assertTrue(focus.lifted)
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("课程详情").assertDoesNotExist()
        assertFalse(focus.lifted)
        compose.onAllNodesWithText("排版实践").onLast().performClick()
        compose.onNodeWithText("课程详情").assertIsDisplayed()
        val card = compose.runOnIdle { requireNotNull(hit.value?.agenda) }
        assertNotSame(focus, card)
        assertEquals(RoundedCornerShape(37.dp), card.shape)
        assertEquals(.63f, card.color.alpha, .005f)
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
