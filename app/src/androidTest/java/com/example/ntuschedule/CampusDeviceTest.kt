package com.example.ntuschedule

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class CampusDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        File(compose.activity.cacheDir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun campusDrawerShowsBothPalettesAndNavigatesOnlyAfterClosing() {
        val term = Term(LocalDate.of(2026, 8, 31))
        val today = LocalDate.of(2026, 12, 26)
        var night by mutableIntStateOf(1)
        var enteredExams = false
        compose.setContent {
            NtuScheduleTheme(7, ViewOptions(night = night)) {
                val state = rememberDrawerState(DrawerValue.Open)
                Surface(Modifier.fillMaxSize()) {
                    HomeDrawer(state, term, today, {}, { enteredExams = state.isClosed }, {}) {}
                }
            }
        }
        compose.onNodeWithText("EasierNTU").assertIsDisplayed()
        compose.onNodeWithText(term.drawerDate(today)).assertIsDisplayed()
        compose.onNodeWithText("课程表").assertIsSelected()
        compose.onNodeWithContentDescription("关闭侧栏").assertHasClickAction()
        capture("drawer-light")
        compose.runOnIdle { night = 2 }
        compose.waitForIdle()
        capture("drawer-dark")
        compose.onNodeWithText("2026–2027 学年 · 第一学期").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("空闲教室").assertHasClickAction()
        compose.onNodeWithText("宿舍电量").assertHasClickAction()
        compose.onNodeWithText("考试安排").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(enteredExams) }
    }

    @Test fun shortDrawerCanScrollToAllEntriesAndBackToTheHeader() {
        val term = Term(LocalDate.of(2026, 8, 31))
        var enteredRooms = false
        compose.setContent {
            NtuScheduleTheme(0) {
                Column(Modifier.height(360.dp)) {
                    val state = rememberDrawerState(DrawerValue.Open)
                    HomeDrawer(state, term, term.start, {}, {}, { enteredRooms = state.isClosed }) {}
                }
            }
        }
        compose.onNodeWithText("宿舍电量").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("EasierNTU").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("空闲教室").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(enteredRooms) }
    }

    @Test fun countdownUpdatesInsideExamPageAndStopsAfterTheEnd() {
        val start = LocalDate.now(campusZone).atTime(10, 0)
        val exam = Exam("工程力学", "${start.toLocalDate()}(10:00-12:00)", "JX03-109", "啬园校区", "11", "")
        var local by mutableStateOf(start.minusMinutes(5))
        compose.setContent {
            NtuScheduleTheme(0) {
                Column { ExamCards(ExamList(AcademicTerm(2026,3), 0L, listOf(exam)), local) }
            }
        }
        compose.onNodeWithText("5 分钟").assertIsDisplayed()
        compose.runOnIdle { local = start }
        compose.onNodeWithText("考试中").assertExists()
        compose.runOnIdle { local = start.plusHours(2) }
        compose.onNodeWithText("考试中").assertDoesNotExist()
        compose.onNodeWithText("已结束 · 1").assertExists()
        compose.onNodeWithText("工程力学").assertExists()
    }

    @Test fun rangeAndTermControls() {
        val schedule = ScheduleData(listOf(ScheduleProfile(name = "测试")), emptyList(), emptyPreferences())
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalSchedule provides schedule) { Surface { RoomScreen {} } }
            }
        }
        compose.onNodeWithText("启秀校区").performClick().assertIsSelected()
        compose.onNodeWithText("3").performScrollTo().performClick()
        compose.onNodeWithText("5").performScrollTo().performClick()
        compose.onNodeWithText("第 3–5 节").assertExists()
        compose.onNodeWithText("4").assertIsSelected()
        compose.onNodeWithText("2").assertIsNotSelected()
        capture("room-filter")
        compose.onNodeWithText("查询空闲教室").performScrollTo().assertIsEnabled()
    }

    @Test fun darkRoomSearchMatchesAcrossBuildingsAndFiltersRestrictions() {
        val result = RoomResult(CampusQuery(AcademicTerm(2026,3),RoomFilter(17,1,1,2,"啬园校区","多媒体教室")),
            listOf(CampusRoom("1","JX03-109","3号楼","多媒体教室",72,""),
                CampusRoom("2","JX05-302","5号楼","多媒体教室",36,""),
                CampusRoom("3","JX03-110","3号楼","多媒体教室",90,"维修中")),System.currentTimeMillis())
        compose.setContent {
            NtuScheduleTheme(0, ViewOptions(night = 2)) {
                var search by remember { mutableStateOf("") }
                RoomResults(result, search, { search = it }, {}, {}, {})
            }
        }
        val field = compose.onNode(hasSetTextAction())
        capture("room-results")
        field.performTextInput("jx03109")
        compose.onNodeWithText("JX03-109").assertExists()
        compose.onNodeWithText("JX05-302").assertDoesNotExist()
        field.performTextReplacement("jx")
        field.performImeAction()
        compose.waitUntil(5000) { compose.onAllNodesWithText("50 座及以上").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("JX05-302"))
        compose.onNodeWithText("JX05-302").assertIsDisplayed()
        compose.onNodeWithText("JX03-110").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithText("50 座及以上").performClick()
        compose.onNodeWithText("JX05-302").assertDoesNotExist()
        compose.onNodeWithText("含受限场地 1").performClick()
        compose.onNodeWithText("维修中").assertExists()
    }

    @Test fun semesterCacheDisplaysAllEightExamsWithoutSaveDialog() {
        val app = compose.activity.application as ScheduleApp
        val profile = ScheduleProfile(name = "春季课表")
        val tomorrow = LocalDate.now(campusZone).plusDays(1)
        val past = tomorrow.minusDays(3)
        val term = AcademicTerm.at(LocalDate.now(campusZone))
        val examData = """{"year":${term.year},"semester":${term.semester},"updated":${System.currentTimeMillis()},"rows":[
            {"kcmc":"大学物理","kssj":"$past(10:30-12:30)","cdmc":"JX03-103"},
            {"kcmc":"高等数学","kssj":"${tomorrow.plusDays(1)}(10:30-12:30)"},
            {"kcmc":"机械设计","kssj":"${tomorrow.plusDays(2)}(10:30-12:30)"},
            {"kcmc":"电工技术","kssj":"${tomorrow.plusDays(3)}(10:30-12:30)"},
            {"kcmc":"线性代数","kssj":"${tomorrow.plusDays(4)}(10:30-12:30)"},
            {"kcmc":"英语听力","kssj":"${tomorrow.plusDays(5)}(10:30-12:30)"},
            {"kcmc":"工程制图","kssj":"另行通知"},
            {"kcmc":"工程力学","kssj":"$tomorrow(10:30-12:30)","cdmc":"JX03-109","zwh":"11","cdxqmc":"啬园校区"}]}"""
        val data = ScheduleData(listOf(profile), emptyList(), mutablePreferencesOf(Prefs.examSession to "test", Prefs.examTerm(term) to examData))
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { ExamScreen(readSession = { "test" }) {} }
                }
            }
        }
        compose.onNodeWithText("距离下一场考试").assertIsDisplayed()
        compose.onNodeWithText("共 8 场").assertIsDisplayed()
        compose.onNodeWithText("保存安排").assertDoesNotExist()
        compose.onNodeWithText("工程力学").assertIsDisplayed()
        compose.onNodeWithText("11 号座", substring = true).assertExists()
        capture("exam-schedule")
        compose.onNodeWithText("英语听力").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("工程制图").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("大学物理").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("清除本学期缓存").performScrollTo().performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("工程力学").assertExists()
    }
}
