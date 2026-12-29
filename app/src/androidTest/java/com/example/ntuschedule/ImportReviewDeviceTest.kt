package com.example.ntuschedule

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImportReviewDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val monday = LocalDate.of(2026, 8, 31)
    private val profile = ScheduleProfile("p", "测试课表")
    private val old = Course(1, "p", "高等数学", "李老师", "A101", 3, 1, 2, "1,2,3", 0, IMPORTED)

    private fun waitFor(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun courseListAnimatesInBothDirections() {
        val incoming = ParsedSchedule(listOf(old, old.copy(name = "实验课")))
        compose.setContent {
            NtuScheduleTheme(0) {
                Column {
                    ImportCourseList(incoming, collapsible = true, reduceMotion = false)
                    Text("底部操作")
                }
            }
        }
        fun bottom() = compose.onNodeWithText("底部操作").fetchSemanticsNode().positionInRoot.y
        val closed = bottom()
        compose.onNodeWithText(old.name).assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("查看全部课程").performClick()
            compose.mainClock.advanceTimeBy(80)
            val expanding = bottom()
            compose.mainClock.advanceTimeBy(900)
            val open = bottom()
            assertTrue("Expand: $closed, $expanding, $open", expanding > closed && expanding < open)
            compose.onNodeWithText(old.name).assertIsDisplayed()
            compose.onNodeWithText("收起全部课程").performClick()
            compose.mainClock.advanceTimeBy(64)
            val closing = bottom()
            assertTrue("Collapse: $open, $closing, $closed", closing < open && closing > closed)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText(old.name).assertDoesNotExist()
        assertEquals(closed, bottom(), 1f)
    }

    @Test fun reductionProtectionIsOnUntilUserExplicitlyAcceptsRemoval() {
        val loss = requireNotNull(detectScheduleLoss(listOf(old, old.copy(id=2,name="英语")), listOf(old)))
        var retried = false
        val restore = StateRestorationTester(compose)
        restore.setContent {
            NtuScheduleTheme(0) {
                Surface { LossWarning(loss, rememberMergeReview(loss), false, false) { retried = true } }
            }
        }
        compose.onNodeWithText("保留缺失课程").assertIsOn().performClick()
        compose.onNodeWithText("继续保留").performClick()
        compose.onNodeWithText("保留缺失课程").assertIsOn().performClick()
        compose.onNodeWithText("允许移除").performClick()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("保留缺失课程").assertIsOff().performClick()
        compose.onNodeWithText("保留缺失课程").assertIsOn()
        compose.onNodeWithText("重新查询").performClick()
        compose.runOnIdle { assertTrue(retried) }
    }

    @Test fun ambiguousMatchMustBeChosenBeforeSavingAndMovesOnlyPersonalRoom() {
        val local = old.copy(room = "自选教室", source = old.sourceForEdit())
        val calendar = ScheduleCalendar(monday, listOf(local), emptyList())
        val incoming = ParsedSchedule(listOf(old.copy(dayOfWeek=2), old.copy(dayOfWeek=5)))
        var saved = emptyList<Course>()
        compose.setContent {
            NtuScheduleTheme(0) {
                val review = rememberMergeReview(incoming)
                Surface { Sheet({}) {
                    MergePreview(profile, calendar, incoming, monday, false, review, emptyList(), false) { plan, ids ->
                        saved = plan.merged(ids)
                    }
                } }
            }
        }
        waitFor("选择对应课程")
        compose.onNodeWithText("确认更新").assertDoesNotExist()
        compose.onNodeWithText("选择对应课程").performScrollTo().performClick()
        compose.onNodeWithText("应用选择").assertIsNotEnabled()
        compose.onNodeWithText("周五", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("应用选择").performClick()
        waitFor("确认更新")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("确认更新") and isEnabled()).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("确认更新").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(2, saved.size)
            assertEquals(5, saved.single { it.room == "自选教室" }.dayOfWeek)
        }
    }

    @Test fun manualCollisionShowsAffectedWeekAndBothNamesBeforeApplying() {
        val manual = old.copy(id=2, name="自习", dayOfWeek=4, source=MANUAL)
        val calendar = ScheduleCalendar(monday, listOf(old, manual), emptyList())
        val incoming = ParsedSchedule(listOf(old.copy(dayOfWeek=4)))
        var applied = false
        compose.setContent {
            NtuScheduleTheme(0) {
                val review = rememberMergeReview(incoming)
                Surface { Sheet({}) {
                    MergePreview(profile, calendar, incoming, monday, false, review, emptyList(), false) { _, _ -> applied = true }
                } }
            }
        }
        waitFor("新增时间冲突 · 1 组")
        compose.onNode(hasText("自习", substring=true) and hasText("高等数学", substring=true) and
            hasText("1–3 周", substring=true)).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertFalse(applied) }
    }
}
