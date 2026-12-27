package com.example.ntuschedule

import android.app.job.JobScheduler
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartUpdateDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val monday = LocalDate.of(2026, 8, 31)
    private val profile = ScheduleProfile("profile", "我的课表", monday.pickerMillis())
    private val math = Course(1, profile.id, "高等数学", "王老师", "A101", 3, 1, 2, "1,2,3", 4, IMPORTED)
    private val lab = math.copy(id = 2, name = "大学物理实验", dayOfWeek = 5)
    private val manual = math.copy(id = 3, name = "自习", source = MANUAL)
    private val old = listOf(math, lab, manual)
    private val new = ParsedSchedule(listOf(math.copy(dayOfWeek = 4), lab.copy(name = "大学英语")))
    private val notice = UpdateNotice(10, ReleaseVersion(99,1,2), UpdateSource.GITHUB)

    @Test fun mergedRowsSurviveReopenAndStalePreviewCanNeverOverwriteEdits() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(compose.activity, AppDatabase::class.java).build()
        try {
            val dao = db.appDao()
            dao.insertCopy(profile, old)
            val b = ScheduleProfile(name = "其他")
            dao.insertCopy(b, listOf(lab))
            val other = dao.existing(b.id)
            val diff = ScheduleMerge.compare(profile, monday, dao.existing(profile.id), new)
            assertTrue(runCatching { dao.mergeSchedule(diff, emptySet(), LocalDate.of(2027, 2, 22).pickerMillis()) }.isFailure)
            val updatedMonday = monday.plusWeeks(1)
            assertEquals(3, dao.mergeSchedule(diff, emptySet(), updatedMonday.pickerMillis()).count)
            val data = dao.schedules().first().first()
            assertEquals(updatedMonday.pickerMillis(), data.profile.startMillis)
            assertEquals(3, data.courses.size)
            assertTrue(data.courses.contains(manual))
            assertTrue(data.courses.contains(math.copy(dayOfWeek = 4)))
            assertFalse(data.courses.any { it.name == lab.name })
            assertEquals(IMPORTED, data.courses.single { it.name == "大学英语" }.source)
            assertEquals(other, dao.existing(b.id))
            val next = ScheduleMerge.compare(data.profile, updatedMonday, dao.existing(profile.id), new)
            assertTrue(next.changes.isEmpty())
            dao.recolor(profile.id, math.name, 6)
            assertTrue(runCatching { dao.mergeSchedule(next, emptySet(), monday.pickerMillis()) }.exceptionOrNull() is StaleSchedule)
            assertEquals(6, dao.existing(profile.id).single { it.name == math.name }.colorIndex)
        } finally { db.close() }
    }

    @Test fun mergeRollsBackAddRemoveEditAndDateTogether() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(compose.activity, AppDatabase::class.java).build()
        try {
            val dao = db.appDao()
            dao.insertCopy(profile, old)
            val before = dao.schedules().first()
            val diff = ScheduleMerge.compare(profile, monday, dao.existing(profile.id), new)
            db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_change BEFORE UPDATE OF startMillis
                ON profiles BEGIN SELECT RAISE(ABORT, 'test'); END""")
            assertTrue(runCatching { dao.mergeSchedule(diff, emptySet(), monday.plusWeeks(1).pickerMillis()) }.isFailure)
            assertEquals(before, dao.schedules().first())
        } finally { db.close() }
    }

    @Test fun reviewShowsBothTimesAndLegacyRemovalIsExplicitAndRestorable() {
        val diff = ScheduleMerge.compare(profile, monday, listOf(math, lab.copy(source = null), manual), new)
        var result: Set<Int>? = null
        val restore = StateRestorationTester(compose)
        restore.setContent {
            NtuScheduleTheme(0) {
                val review = rememberMergeReview(diff)
                Surface { Sheet({}) { MergeSummary(diff, monday, false, review) { result = it } } }
            }
        }
        compose.onNodeWithText("核对 3 项课表差异").assertExists()
        compose.onNodeWithText("周三 → 周四").assertExists()
        compose.onNodeWithText("查看详情").performScrollTo().performClick()
        compose.onNodeWithText("原安排  周三", substring = true).assertExists()
        compose.onNodeWithText("新安排  周四", substring = true).assertExists()
        compose.onNodeWithText("移除这条旧记录").assertIsOff().performClick()
        compose.onNodeWithText("移除这条旧记录").assertIsOn()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("移除这条旧记录").assertIsOn()
        compose.onNodeWithText("完成核对").performClick()
        compose.onNodeWithText("发现 3 项课表变化").assertExists()
        compose.runOnIdle { assertNull(result) }
        compose.onNodeWithText("确认更新").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(setOf(2), result) }
    }

    @Test fun dailyNoticeCancelNeverOpensBrowserAndDownloadUsesTheSelectedSource() {
        var closed = 0
        val links = mutableListOf<String>()
        var current by mutableStateOf(notice)
        compose.setContent {
            NtuScheduleTheme(0) { UpdatePrompt(current, { closed++ }, { links.add(it) }) }
        }
        compose.onNodeWithText("发现新版本 99.1.2").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("浏览器下载").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, closed)
            assertTrue(links.isEmpty())
            current = notice.copy(day = 11, source = UpdateSource.GH_PROXY_NET)
        }
        compose.onNodeWithText("浏览器下载").performClick()
        compose.runOnIdle {
            assertEquals(2, closed)
            assertEquals(listOf(UpdateSource.GH_PROXY_NET.apkUrl(notice.version)), links)
        }
    }

    @Test fun standardReviewSummarizesManualCourseAndThreeChanges() {
        val diff = ScheduleMerge.compare(profile, monday, old, new)
        var result: List<Course>? = null
        compose.setContent {
            NtuScheduleTheme(0) {
                val review = rememberMergeReview(diff)
                Surface { Sheet({}) { MergeSummary(diff, monday, false, review) { result = diff.merged(it) } } }
            }
        }
        compose.onNodeWithText("发现 3 项课表变化").assertExists()
        compose.onNodeWithText("保留手动添加的 1 条课程。").assertExists()
        compose.onNodeWithText("周三 → 周四").assertExists()
        compose.onNodeWithText("确认更新").performScrollTo().performClick()
        compose.runOnIdle {
            val after = requireNotNull(result)
            assertTrue(after.contains(manual))
            assertEquals(3, after.size)
            assertFalse(after.contains(lab))
        }
    }

    @Test fun jobIsUniquePersistedNetworkBoundAndCanBeDisabled() {
        val app = compose.activity.application
        val scheduler = requireNotNull(app.getSystemService(JobScheduler::class.java))
        fun jobs() = scheduler.allPendingJobs.filter { it.service.className == DailyUpdateJob::class.java.name }
        try {
            app.scheduleUpdates(true)
            app.scheduleUpdates(true)
            val job = jobs().single()
            assertTrue(job.isPeriodic && job.isPersisted)
            assertEquals(TimeUnit.DAYS.toMillis(1), job.intervalMillis)
            if (android.os.Build.VERSION.SDK_INT >= 28) assertNotNull(job.requiredNetwork)
            else {
                @Suppress("DEPRECATION")
                assertEquals(android.app.job.JobInfo.NETWORK_TYPE_ANY, job.networkType)
            }
        } finally { app.scheduleUpdates(false) }
        assertTrue(jobs().isEmpty())
    }
}
