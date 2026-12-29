package com.example.ntuschedule

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImportFlowDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val monday = AcademicTerm.at(LocalDate.now(campusZone)).pickerMonth.plusDays(6).monday()
    private val profile = ScheduleProfile(name = "我的课表", startMillis = monday.pickerMillis())
    private val math = Course(0, profile.id, "高等数学", "李老师", "A101", 2, 1, 2,
        (1..20).joinToString(","), 3, IMPORTED)
    private val manual = math.copy(name = "自习", startPeriod = 6, endPeriod = 7, source = MANUAL)
    private val lab = math.copy(name = "大学物理实验", dayOfWeek = 4)
    private val repo by lazy { (compose.activity.application as ScheduleApp).repo }
    private val dao get() = repo.dao
    private lateinit var nav: NavHostController

    @After fun removeTestProfile() = runBlocking { dao.delete(profile.id) }

    private fun start(courses: List<Course>, ignoreLab: Boolean = false, dark: Boolean = false): List<Course> {
        val rows = dao.schedules().mapNotNull { all -> all.find { it.profile.id == profile.id } }
        val initial = runBlocking {
            dao.insertCopy(profile, courses)
            if (ignoreLab) dao.ignore(dao.existing(profile.id).single { it.name == lab.name }, monday.pickerMillis())
            rows.first()
        }
        compose.setContent {
            val row by rows.collectAsState(initial)
            val data = remember(row) { ScheduleData(listOf(row.profile), row.courses, emptyPreferences()) }
            NtuScheduleTheme(0, ViewOptions(night = if (dark) 2 else 1)) {
                CompositionLocalProvider(LocalRepo provides repo, LocalSchedule provides data) {
                    nav = rememberNavController()
                    Surface { ScheduleNavigation(nav) }
                }
            }
        }
        return initial.courses.sortedBy { it.id }
    }

    private fun review(vararg courses: Course) {
        compose.onNodeWithContentDescription("添加").performClick()
        compose.onNodeWithText("从教务系统导入").performScrollTo().performClick()
        compose.runOnIdle {
            val draft = ViewModelProvider(nav.getBackStackEntry("import"))[ImportDraft::class.java]
            draft.source.value = "本地文件"
            draft.preview.value = ParsedSchedule(courses.toList(), firstMonday = monday)
        }
    }

    private fun ready(label: String): SemanticsNodeInteraction {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().size == 1
        }
        return compose.onNodeWithText(label)
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureImport") != "true") return
        compose.waitForIdle()
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(compose.activity.cacheDir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun matchingImportKeepsEditsManualCoursesAndIgnoredRowsWithoutSnapshot() {
        val edited = math.copy(room = "个人教室", source = math.sourceForEdit())
        val before = start(listOf(edited, manual, lab), ignoreLab = true)
        val ignored = runBlocking { dao.allIgnored(profile.id) }
        review(math, lab)
        ready("保留当前课表").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保留手动添加的 1 条课程。").assertExists()
        compose.onNodeWithText("保留 1 条课程的个人修改。").assertExists()
        capture("unchanged")
        compose.onNodeWithText("查看全部课程").performScrollTo().performClick()
        compose.onNodeWithText(lab.name).assertIsDisplayed()
        capture("expanded")
        compose.onNodeWithText("收起全部课程").performScrollTo().performClick()
        compose.onNodeWithText("保留当前课表").performScrollTo().performClick()
        ready("已保留当前课表").assertIsDisplayed()
        compose.onNodeWithText("撤销").assertDoesNotExist()
        capture("kept")
        runBlocking {
            assertEquals(before, dao.existing(profile.id))
            assertEquals(ignored, dao.allIgnored(profile.id))
            assertTrue(dao.history(profile.id).first().isEmpty())
        }
    }

    @Test fun allIgnoredStillOffersKeep() {
        val before = start(listOf(manual, lab), ignoreLab = true)
        review(lab)
        ready("保留当前课表").performScrollTo().performClick()
        ready("已保留当前课表").assertIsDisplayed()
        runBlocking {
            assertEquals(before, dao.existing(profile.id))
            assertEquals(1, dao.allIgnored(profile.id).size)
            assertTrue(dao.history(profile.id).first().isEmpty())
        }
    }

    @Test fun matchingOverwriteOffersUndoAndRestoresOriginalRows() {
        val before = start(listOf(math, manual))
        review(math)
        ready("保留当前课表")
        compose.onNodeWithText("覆盖当前课表").performScrollTo().performClick()
        compose.onNodeWithText("确认覆盖").performClick()
        ready("已覆盖当前课表").assertIsDisplayed()
        compose.onNodeWithText("共 1 条课程记录").assertIsDisplayed()
        capture("overwrite")
        assertEquals(math.name, runBlocking { dao.existing(profile.id).single().name })
        compose.onNodeWithText("撤销").performClick()
        ready("已撤销本次课表更新").assertIsDisplayed()
        assertEquals(before, runBlocking { dao.existing(profile.id) })
        compose.onNodeWithText("撤销").assertDoesNotExist()
        compose.onNodeWithContentDescription("关闭提示").performClick()
        compose.onNodeWithText("已撤销本次课表更新").assertDoesNotExist()
    }

    @Test fun overwriteCanResetSchoolEditsAndKeepManualRowsWithoutDuplicates() {
        val edited = math.copy(room = "个人教室", source = math.sourceForEdit())
        val before = start(listOf(edited, manual))
        val local = before.single { it.source == MANUAL }
        review(math, manual.copy(source = null, colorIndex = 0))
        ready("保留当前课表")
        compose.onNodeWithText("覆盖当前课表").performScrollTo().performClick()
        compose.onNodeWithText("保留手动课程").assertIsOff().performClick()
        compose.onNodeWithText("保留手动课程").assertIsOn()
        capture("retain-manual")
        compose.onNodeWithText("确认覆盖").performClick()
        ready("已覆盖当前课表").assertIsDisplayed()
        compose.onNodeWithText("共 2 条，保留 1 条手动课程").assertIsDisplayed()
        capture("overwritten-with-manual")
        val after = runBlocking { dao.existing(profile.id) }
        assertEquals(2, after.size)
        assertEquals(local, after.single { it.source == MANUAL })
        assertEquals(math.room, after.single { it.source == IMPORTED }.room)
        compose.onNodeWithText("撤销").performClick()
        ready("已撤销本次课表更新").assertIsDisplayed()
        assertEquals(before, runBlocking { dao.existing(profile.id) })
    }

    @Test fun overwriteConflictsFollowTheManualCourseSwitch() {
        start(listOf(math, manual))
        review(math.copy(startPeriod = manual.startPeriod, endPeriod = manual.endPeriod))
        ready("确认更新")
        compose.onNodeWithText("覆盖当前课表").performScrollTo().performClick()
        // The smart-update preview behind the dialog also contains this conflict.
        val warning = compose.onNode(hasText("新增时间冲突 · 1 组") and
            hasAnyAncestor(hasAnyDescendant(hasText("保留手动课程"))))
        compose.onNodeWithText("覆盖后共 1 条", substring = true).assertIsDisplayed()
        warning.assertDoesNotExist()
        compose.onNodeWithText("保留手动课程").performClick()
        compose.onNodeWithText("覆盖后共 2 条", substring = true).assertIsDisplayed()
        warning.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("保留手动课程").performScrollTo().performClick()
        compose.onNodeWithText("覆盖后共 1 条", substring = true).assertIsDisplayed()
        warning.assertDoesNotExist()
        compose.onNode(hasText("取消") and hasAnySibling(hasText("确认覆盖"))).performClick()
        compose.onNodeWithText("确认覆盖").assertDoesNotExist()
        assertTrue(runBlocking { dao.history(profile.id).first().isEmpty() })
    }

    @Test fun firstImportAndSmartUpdateOnlyOfferUndoWithASnapshot() {
        start(emptyList(), dark = true)
        review(math)
        ready("确认导入").performScrollTo().performClick()
        ready("课表已导入").assertIsDisplayed()
        compose.onNodeWithText("撤销").assertDoesNotExist()
        compose.onNodeWithContentDescription("关闭提示").performClick()
        review(math.copy(room = "B201"))
        ready("确认更新").performScrollTo().performClick()
        ready("课表已更新").assertIsDisplayed()
        compose.onNodeWithText("撤销").assertIsDisplayed()
        capture("updated-dark")
        compose.onNodeWithContentDescription("关闭提示").performClick()
        compose.onNodeWithText("撤销").assertDoesNotExist()
        assertEquals("B201", runBlocking { dao.existing(profile.id).single().room })
    }
}
