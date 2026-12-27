package com.example.ntuschedule

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import com.example.ntuschedule.portal.LoginVault
import com.example.ntuschedule.portal.LoginStatus
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StabilityDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val start = LocalDate.of(2026, 8, 31).pickerMillis()
    private val next = LocalDate.of(2027, 2, 22).pickerMillis()

    @Test fun upgradeRetainsV2CoursesAndMigratesLegacyDatesOnlyOnce() = runBlocking {
        val context = compose.activity.applicationContext
        val name = "upgrade-test-${System.nanoTime()}"
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            old.execSQL("CREATE TABLE profiles (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
            old.execSQL("""CREATE TABLE courses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                profileId TEXT NOT NULL, name TEXT NOT NULL, teacher TEXT NOT NULL, room TEXT NOT NULL,
                dayOfWeek INTEGER NOT NULL, startPeriod INTEGER NOT NULL, endPeriod INTEGER NOT NULL,
                weeks TEXT NOT NULL, colorIndex INTEGER NOT NULL)""")
            old.execSQL("INSERT INTO profiles VALUES ('a','原课表'), ('b','其他课表')")
            old.execSQL("INSERT INTO courses VALUES (42,'a','数学','教师','101',1,1,2,'1,3',5)")
            old.version = 2
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.migration2To3, AppDatabase.migration3To4, AppDatabase.migration4To5).build()
        try {
            val dao = db.appDao()
            val prefs = mutablePreferencesOf(Prefs.startFor("a") to start)
            dao.migrateStarts(prefs)
            assertNull(prefs[Prefs.startFor("a")])
            val rows = dao.schedules().first()
            assertEquals(listOf("原课表", "其他课表"), rows.map { it.profile.name })
            assertEquals(start, rows.first().profile.startMillis)
            assertNull(rows.last().profile.startMillis)
            assertEquals(42, rows.first().courses.single().id)
            assertEquals(5, rows.first().courses.single().colorIndex)
            dao.setStart("a", next)
            prefs[Prefs.startFor("a")] = start
            dao.migrateStarts(prefs)
            assertEquals(next, dao.schedules().first().first().profile.startMillis)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun dateWriteFailureRollsBackCourseReplacement() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(compose.activity, AppDatabase::class.java).build()
        try {
            val dao = db.appDao()
            val profile = ScheduleProfile(name = "原课表", startMillis = start)
            val course = Course(name = "原课程", teacher = "", room = "", dayOfWeek = 1,
                startPeriod = 1, endPeriod = 2, weeks = "1,2", colorIndex = 0)
            dao.insertCopy(profile, listOf(course))
            val before = dao.schedules().first()
            val revised = ParsedSchedule(listOf(course.copy(name = "新课程")))
            db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_date BEFORE UPDATE OF startMillis
                ON profiles BEGIN SELECT RAISE(ABORT, 'simulated date failure'); END""")
            assertTrue(runCatching { dao.importSchedule(profile.id, revised, next) }.isFailure)
            assertEquals(before, dao.schedules().first())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_date")
            assertTrue(runCatching { dao.importSchedule(profile.id, revised, next + 1) }.isFailure)
            assertEquals(before, dao.schedules().first())
            assertEquals(1, dao.importSchedule(profile.id, revised, next).count)
            val after = dao.schedules().first().single()
            assertEquals(next, after.profile.startMillis)
            assertEquals("新课程", after.courses.single().name)
        } finally { db.close() }
    }

    @Test fun switchingYearRequiresANewMondayBeforeImport() {
        val app = compose.activity.application as ScheduleApp
        val current = AcademicTerm.at(LocalDate.now(campusZone))
        val monday = current.pickerMonth.plusDays(6).monday()
        val profile = ScheduleProfile(name = "跨学年", startMillis = monday.pickerMillis())
        val data = ScheduleData(listOf(profile), emptyList(), mutablePreferencesOf())
        val draft = compose.runOnUiThread { ViewModelProvider(compose.activity)[ImportDraft::class.java] }
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { LoginScreen { fail("Unexpected import") } }
                }
            }
        }
        compose.onNodeWithText("${current.yearLabel} 学年").performScrollTo().performClick()
        val another = current.year + if (current.year == 2025) 2 else 1
        compose.onNodeWithText("$another–${another + 1}").performScrollTo().performClick()
        compose.onNodeWithText("请选择开学日期").assertExists()
        compose.runOnIdle { draft.preview.value = ParsedSchedule(exampleCalendar(monday).courses) }
        compose.onNodeWithText("确认导入").assertIsNotEnabled()
        compose.onNodeWithText("修改开学日期").performScrollTo().performClick()
        compose.onNodeWithText("确定").assertExists()
    }

    @Test fun returningWithDifferentWebSessionHidesPreviouslyVisibleExam() {
        val app = compose.activity.application as ScheduleApp
        val term = AcademicTerm.at(LocalDate.now(campusZone))
        val raw = """{"year":${term.year},"semester":${term.semester},"updated":12345,
            "rows":[{"kcmc":"旧账号独有考试","kssj":"另行通知"}]}"""
        val prefs = mutablePreferencesOf().also { it.storeExams("A", term, raw) }
        val data = ScheduleData(listOf(ScheduleProfile(name = "测试")), emptyList(), prefs)
        var session = "A"
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { ExamScreen(readSession = { session }) {} }
                }
            }
        }
        compose.onNodeWithText("旧账号独有考试").assertExists()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        session = "B"
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText("旧账号独有考试").assertDoesNotExist()
        compose.onNodeWithText("查询考试安排").assertExists()
    }

    @Test fun accountEditsAndLogoutClearExamsButRetainTimetableSettings() = runBlocking {
        val file = File.createTempFile("exam-scope", ".preferences_pb", compose.activity.cacheDir)
        val scope = CoroutineScope(Dispatchers.IO)
        val store = PreferenceDataStoreFactory.create(scope = scope) { file }
        val vault = LoginVault(store, "schedule_test_${System.nanoTime()}")
        val term = AcademicTerm(2026, 3)
        suspend fun seed() {
            store.edit {
                it[Prefs.selected] = "my-profile"
                it.storeExams("previous", term, "test")
            }
        }
        suspend fun verify() {
            val prefs = store.data.first()
            assertNull(prefs[Prefs.examSession])
            assertNull(prefs[Prefs.examTerm(term)])
            assertEquals("my-profile", prefs[Prefs.selected])
        }
        try {
            seed()
            assertTrue(vault.save("demo", "example"))
            verify()
            seed()
            assertTrue(vault.clearSession())
            assertEquals(LoginStatus.PAUSED, vault.status.value)
            verify()
            seed()
            assertTrue(vault.forget())
            verify()
        } finally {
            vault.forget()
            scope.cancel()
            file.delete()
        }
    }

    @Test fun wallpaperDragPreviewsButCommitsOnlyOnceAndButtonsStillCommit() {
        var value by mutableIntStateOf(10)
        val previews = mutableListOf<Int>()
        val writes = mutableListOf<Int>()
        compose.setContent {
            NtuScheduleTheme(0) {
                Surface {
                    NumberOption("壁纸不透明度", value, 0..75, "%",
                        preview = { previews.add(it); value = it }) { writes.add(it); value = it }
                }
            }
        }
        compose.onNodeWithContentDescription("壁纸不透明度").performTouchInput {
            swipe(percentOffset(.15f, .5f), percentOffset(.8f, .5f), 450)
        }
        compose.runOnIdle {
            assertTrue(previews.size > 1)
            assertEquals(listOf(previews.last()), writes)
        }
        compose.onNodeWithContentDescription("减小壁纸不透明度").performClick()
        compose.runOnIdle { assertEquals(listOf(previews.last(), previews.last() - 1), writes) }
    }
}
