package com.example.ntuschedule

import androidx.activity.ComponentActivity
import androidx.activity.BackEventCompat
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.first
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScheduleDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun aboutShowsGplV3OnlyAndTheBundledLicense() {
        val app = compose.activity.application as ScheduleApp
        val data = ScheduleData(listOf(ScheduleProfile(name = "空课表")), emptyList(), emptyPreferences())
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { AboutScreen {} }
                }
            }
        }
        compose.onNodeWithText("GPL-3.0-only").performScrollTo().performClick()
        compose.onNodeWithText("仅适用第 3 版", substring = true).assertIsDisplayed()
        val title = hasText("GNU GENERAL PUBLIC LICENSE", substring = true)
        compose.waitUntil(5000) { compose.onAllNodes(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(title).assertIsDisplayed()
        val end = hasText("END OF TERMS AND CONDITIONS", substring = true)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(end)
        compose.onNode(end).assertIsDisplayed()
    }

    @Test fun previewIsInteractiveAndDoesNotPopulateCurrentProfile() {
        val app = compose.activity.application as ScheduleApp
        val data = ScheduleData(listOf(ScheduleProfile(name = "空课表")), emptyList(), emptyPreferences())
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { ScheduleScreen({}, {}, {}, {}) }
                }
            }
        }
        compose.onNodeWithText("体验示例课表").performScrollTo().performClick()
        compose.onNodeWithText("周表").performClick()
        compose.onNodeWithContentDescription("选择周次").performClick()
        compose.onNodeWithText("第5周").performScrollTo().performClick()
        compose.onNodeWithText("第 5 周", substring = true).assertIsDisplayed()
        val firstLesson = compose.onAllNodesWithContentDescription("星期一，第 1–2 节", substring = true).onFirst()
        firstLesson.assertIsDisplayed()
        firstLesson.performTouchInput { click() }
        compose.waitForIdle()
        compose.onNodeWithText("课程详情").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭详情").performClick()
        compose.onNodeWithText("日程").performClick()
        compose.onNodeWithContentDescription("回到今天").performClick()
        compose.onNodeWithText("今日课程").assertIsDisplayed()
        compose.onNodeWithContentDescription("退出示例").performClick()
        compose.onNodeWithText("体验示例课表").assertIsDisplayed()
        assertTrue(data.calendar.courses.isEmpty())
    }

    @Test fun agendaSwitchOnImportedWeekNeverReportsTodaysDateInBetween() {
        val friday = LocalDate.of(2026, 12, 25)
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "测试课表")
        val imported = CourseParser.parse("""{"kbList":[
            {"kcmc":"计算机基础","xqj":"5","jcs":"1-2","zcd":"1-18周"}
        ]}""").courses.map { it.copy(profileId = profile.id) }
        val data = ScheduleData(listOf(profile), imported, mutablePreferencesOf(
            Prefs.start to LocalDate.of(2026, 8, 31).pickerMillis()
        ))
        val dates = mutableListOf<LocalDate>()
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface {
                        ScheduleBody(data.calendar, friday.atTime(10, 0), true, false, {}, {}, {},
                            { dates.add(it) }, previewGrid = true)
                    }
                }
            }
        }
        fun fridayHeader(day: Int) = compose.onNodeWithContentDescription("12月${day}日 星期五", substring = true)
        fridayHeader(25).assertIsSelected()
        compose.onRoot().performTouchInput { swipeRight() }
        fridayHeader(18).assertIsNotSelected()
        compose.runOnIdle { dates.clear() }
        compose.onNodeWithText("日程").performClick()
        fridayHeader(18).assertIsSelected()
        compose.runOnIdle { assertFalse(friday in dates) }
        compose.onNodeWithText("周表").performClick()
        compose.onRoot().performTouchInput { swipeLeft() }
        fridayHeader(25).assertIsSelected()
        compose.runOnIdle { assertEquals(friday, dates.last()) }
    }

    @Test fun predictiveBackCanCancelThePreviewAndTheDraftThenCommitEachOnce() {
        val app = compose.activity.application as ScheduleApp
        val data = ScheduleData(listOf(ScheduleProfile(name = "返回测试")), emptyList(), emptyPreferences())
        var exits = 0
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { LayoutEditor(null) { exits++ } }
                }
            }
        }
        val dispatcher = compose.activity.onBackPressedDispatcher
        fun gesture(cancel: Boolean) {
            compose.runOnIdle {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 540f, 0f, BackEventCompat.EDGE_LEFT))
            }
            compose.runOnIdle {
                dispatcher.dispatchOnBackProgressed(BackEventCompat(205f, 540f, .5f, BackEventCompat.EDGE_LEFT))
            }
            compose.runOnIdle {
                if (cancel) dispatcher.dispatchOnBackCancelled() else dispatcher.onBackPressed()
            }
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription("右下").performScrollTo().performClick()
        compose.onNodeWithContentDescription("整周预览").performClick()
        gesture(cancel = true)
        compose.onNodeWithText("继续调整").assertIsDisplayed()
        gesture(cancel = false)
        compose.onNodeWithText("继续调整").assertDoesNotExist()
        compose.onNodeWithContentDescription("右下").assertIsSelected()
        gesture(cancel = true)
        compose.onNodeWithText("保存样式修改？").assertDoesNotExist()
        compose.onNodeWithContentDescription("右下").assertIsSelected()
        gesture(cancel = false)
        compose.onNodeWithText("保存样式修改？").assertIsDisplayed()
        compose.onNodeWithText("放弃修改").performClick()
        compose.runOnIdle { assertEquals(1, exits) }
    }

    @Test fun independentStyleShortNamesAndBellsNeverLeakAcrossProfiles() {
        val a = ScheduleProfile(name = "A")
        val b = ScheduleProfile(name = "B")
        val auto = BellSchedule()
        val fixed = BellSchedule(ClockMode.SUMMER)
        val prefs = mutablePreferencesOf(
            Prefs.layout to GridLayout.compact.encode(),
            Prefs.layoutFor(b.id) to GridLayout.outline.encode(),
            Prefs.bellsFor(b.id) to fixed.encode()
        )
        val course = exampleCalendar(LocalDate.now()).courses.first().copy(profileId = a.id)
        prefs.setShortName(b.id, course.name, "高数")
        val data = ScheduleData(listOf(a, b), listOf(course, course.copy(profileId = b.id)), prefs)
        assertEquals(a, data.current)
        assertEquals(GridLayout.compact, data.grid)
        assertEquals(auto, data.bells)
        assertEquals(course.title, data.gridTitle(course))
        assertEquals(GridLayout.outline, data.layoutFor(b.id))
        val draft = data.preview(b.id, GridLayout.clear)
        assertEquals(b, draft.current)
        assertEquals(GridLayout.clear, draft.grid)
        assertEquals(fixed, draft.bells)
        assertEquals("高数", draft.gridTitle(draft.calendar.courses.single()))
        assertEquals(course.title, draft.calendar.courses.single().title)
        assertEquals(GridLayout.outline, data.layoutFor(b.id))
        assertEquals(a.id, data.calendar.courses.single().profileId)
        prefs.setShortName(b.id, course.name, "  ")
        assertNull(prefs[Prefs.nicknamesFor(b.id)])
    }

    @Test fun viewTheWholeDraftThenDiscardItWithoutWritingToTheStore() {
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "临时课表")
        val data = ScheduleData(listOf(profile), emptyList(), emptyPreferences())
        var left = false
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { LayoutEditor(profile.id) { left = true } }
                }
            }
        }
        compose.onNodeWithText("舒展").performClick()
        compose.onNodeWithContentDescription("靠左").assertIsSelected()
        for (alignment in listOf("左上", "顶部居中", "右上", "靠左", "居中", "靠右", "左下", "底部居中", "右下")) {
            compose.onNodeWithContentDescription(alignment).performScrollTo().performClick()
            compose.onNodeWithContentDescription(alignment).assertIsSelected()
        }
        compose.onNodeWithContentDescription("增大单节高度").performScrollTo().performClick()
        compose.onNodeWithText("77 dp").assertIsDisplayed()
        compose.onNodeWithText("文字").performClick()
        compose.onNodeWithText("加粗课程名").performScrollTo().performClick()
        compose.onNodeWithText("周表").performClick()
        compose.onNodeWithText("隐藏").performScrollTo().performClick()
        compose.onNodeWithContentDescription("整周预览").performClick()
        compose.onNodeWithText("预览 · 示例课表").assertIsDisplayed()
        compose.onNodeWithText("07:50").assertDoesNotExist()
        compose.onNodeWithText("继续调整").performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("放弃修改").performClick()
        compose.runOnIdle { assertTrue(left) }
        assertNull(runBlocking { app.dataStore.data.first()[Prefs.layoutFor(profile.id)] })
    }

    @Test fun agendaDraftSurvivesRestorationAndPreviewsWithoutSaving() {
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "日程草稿")
        val before = runBlocking { app.dataStore.data.first()[Prefs.options] }
        val data = ScheduleData(listOf(profile), emptyList(), emptyPreferences())
        var left = false
        val restore = StateRestorationTester(compose)
        restore.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { AgendaOptionsScreen { left = true } }
                }
            }
        }
        compose.onNodeWithText("舒展").performClick()
        compose.onNodeWithContentDescription("右下").performScrollTo().performClick()
        compose.onNodeWithContentDescription("增大最小高度").performScrollTo().performClick()
        compose.onNodeWithText("文字").performClick()
        compose.onNodeWithContentDescription("增大辅助信息字号").performScrollTo().performClick()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("16 sp").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("信息").performClick()
        compose.onNodeWithText("教师排在地点前面").performScrollTo().performClick()
        compose.onNodeWithText("仅显示房间号").performScrollTo().performClick()
        compose.onNodeWithContentDescription("日程预览").performClick()
        compose.onNodeWithText("预览 · 示例课表").assertIsDisplayed()
        compose.onNodeWithText("继续调整").performClick()
        compose.onNodeWithText("布局").performClick()
        compose.onNodeWithContentDescription("右下").assertIsSelected()
        compose.onNodeWithText("111 dp").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("放弃修改").performClick()
        compose.runOnIdle { assertTrue(left) }
        assertEquals(before, runBlocking { app.dataStore.data.first()[Prefs.options] })
    }

    @Test fun agendaSaveChangesOnlyTheCardStyle() {
        val app = compose.activity.application as ScheduleApp
        val stored = runBlocking { app.dataStore.data.first() }
        val before = ViewOptions.read(stored[Prefs.options])
        val profile = ScheduleProfile(name = "日程保存")
        val data = ScheduleData(listOf(profile), emptyList(), stored)
        val target = if (before.agenda.position == 0) 8 else 0
        val expected = before.copy(agenda = before.agenda.aligned(target))
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { AgendaOptionsScreen { } }
                }
            }
        }
        try {
            compose.onNodeWithContentDescription(if (target == 0) "左上" else "右下").performScrollTo().performClick()
            compose.onNodeWithText("完成").performClick()
            compose.waitUntil(5000) {
                ViewOptions.read(runBlocking { app.dataStore.data.first()[Prefs.options] }) == expected
            }
            val preview = data.previewAgenda(expected.agenda)
            assertEquals(before, data.options)
            assertEquals(expected, preview.options)
            assertEquals(data.grid, preview.grid)
        } finally {
            runBlocking { app.dataStore.edit { prefs ->
                val previous = stored[Prefs.options]
                if (previous != null) prefs[Prefs.options] = previous else prefs.remove(Prefs.options)
            } }
        }
    }

    @Test fun namedPresetsCanBeReappliedAndDiscardedAsADraft() {
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "预设测试")
        val data = ScheduleData(listOf(profile), emptyList(), emptyPreferences())
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { LayoutEditor(profile.id) { } }
                }
            }
        }
        compose.onNodeWithContentDescription("右下").performScrollTo().performClick()
        compose.onNodeWithContentDescription("样式选项").performClick()
        compose.onNodeWithText("另存为预设").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("LAB")
        compose.onNodeWithText("确定").performClick()
        compose.onNodeWithText("紧凑").performClick()
        compose.onNodeWithContentDescription("左上").assertIsSelected()
        compose.onNodeWithContentDescription("样式选项").performClick()
        compose.onNodeWithText("管理预设").performClick()
        compose.onNode(hasText("LAB") and hasText("自动高度", substring = true)).performClick()
        compose.onNodeWithContentDescription("右下").assertIsSelected()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("放弃修改").performClick()
        assertTrue(data.presets.items.isEmpty())
    }

    @Test fun editorSavesSelectedAlignmentAndSizeToAnIsolatedProfile() {
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "保存测试")
        val data = ScheduleData(listOf(profile), emptyList(), runBlocking { app.dataStore.data.first() })
        val key = Prefs.layoutFor(profile.id)
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { LayoutEditor(profile.id) { } }
                }
            }
        }
        try {
            compose.onNodeWithText("紧凑").performScrollTo().performClick()
            compose.onNodeWithContentDescription("右上").performScrollTo().performClick()
            compose.onNodeWithContentDescription("增大单节高度").performScrollTo().performClick()
            compose.onNodeWithText("完成").performClick()
            compose.waitUntil(5000) { runBlocking { app.dataStore.data.first()[key] != null } }
            val stored = ScheduleData(listOf(profile), emptyList(), runBlocking { app.dataStore.data.first() })
            assertEquals(GridLayout.compact.copy(align = 2, height = 46), stored.grid)
        } finally {
            runBlocking { app.dataStore.edit { it.remove(key) } }
        }
    }

    @Test fun importPreviewBlocksPartialDataAndLetsUsersCancelReplacement() {
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "导入测试", startMillis = AcademicTerm.at(LocalDate.now(campusZone)).pickerMonth.plusDays(6).monday().pickerMillis())
        val original = exampleCalendar(LocalDate.now()).courses.first().copy(profileId = profile.id)
        val data = ScheduleData(listOf(profile), listOf(original), emptyPreferences())
        val schedule = ParsedSchedule(listOf(original.copy(dayOfWeek = 3)))
        val draft = compose.runOnUiThread { ViewModelProvider(compose.activity)[ImportDraft::class.java] }
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { LoginScreen { fail("Unexpected save") } }
                }
            }
        }
        compose.runOnIdle { draft.preview.value = schedule.copy(skipped = 1) }
        compose.onNodeWithText("覆盖当前课表").assertIsNotEnabled()
        compose.runOnIdle { draft.preview.value = schedule }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("覆盖当前课表") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("覆盖当前课表").performScrollTo().performClick()
        compose.onNodeWithText("手动添加或修改的课程", substring = true).assertIsDisplayed()
        compose.onNode(hasText("取消") and hasAnySibling(hasText("确认覆盖"))).performClick()
        compose.onNodeWithText("确认覆盖").assertDoesNotExist()
        compose.onNodeWithText("覆盖当前课表").assertIsEnabled()
    }

    @Test fun importReplacesOldLessonsAndProtectsOtherProfiles() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(compose.activity, AppDatabase::class.java).build()
        try {
            val dao = db.appDao()
            val a = ScheduleProfile(name = "A")
            val b = ScheduleProfile(name = "B")
            dao.insert(a)
            dao.insert(b)
            val (math, english) = exampleCalendar(LocalDate.now()).courses
            val original = ParsedSchedule(listOf(math, english))
            assertEquals(2, dao.replaceCourses(a.id, original))
            assertEquals(2, dao.replaceCourses(a.id, original))
            assertEquals(1, dao.replaceCourses(b.id, ParsedSchedule(listOf(math))))
            val before = dao.existing(a.id)
            assertEquals(2, before.size)
            val practice = math.copy(dayOfWeek = 0, startPeriod = 0, endPeriod = 0)
            for (invalid in listOf(ParsedSchedule(emptyList()), ParsedSchedule(listOf(practice)), original.copy(skipped = 1))) {
                assertTrue(runCatching { dao.replaceCourses(a.id, invalid) }.exceptionOrNull() is IllegalArgumentException)
                assertEquals(before, dao.existing(a.id))
            }
            dao.recolor(a.id, math.name, 6)
            val shortened = math.copy(weeks = "1,2,3,4")
            val moved = math.copy(dayOfWeek = 3, startPeriod = 3, endPeriod = 4, weeks = "5", room = "新教室")
            val extra = math.copy(dayOfWeek = 5, weeks = "6")
            val revised = listOf(shortened, moved, extra)
            assertEquals(3, dao.replaceCourses(a.id, ParsedSchedule(revised + extra)))
            assertEquals(revised.map { it.copy(id = 0, profileId = a.id, colorIndex = 6, source = IMPORTED) },
                dao.existing(a.id).map { it.copy(id = 0) })
            assertEquals(0, dao.existing(b.id).first().colorIndex)
            assertEquals(1, dao.existing(b.id).size)
            dao.delete(a.id)
            dao.delete(b.id)
            assertEquals(1, dao.count())
            assertTrue(dao.existing(a.id).isEmpty())
            assertEquals(1, dao.existing(b.id).size)
        } finally { db.close() }
    }
}
