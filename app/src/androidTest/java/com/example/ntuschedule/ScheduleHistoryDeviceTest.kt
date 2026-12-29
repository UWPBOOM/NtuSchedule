package com.example.ntuschedule

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScheduleHistoryDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 8, 31)
    private val start = date.pickerMillis()
    private val later = date.plusWeeks(1).pickerMillis()
    private val spring = LocalDate.of(2027, 2, 22).pickerMillis()
    private val a = ScheduleProfile("a", "秋季", start)
    private val b = ScheduleProfile("b", "其他", start)
    private val math = Course(0, "", "数学", "王老师", "101", 3, 1, 2, "1,2,3,4", 4, IMPORTED)
    private val lab = math.copy(name = "实验", dayOfWeek = 4, colorIndex = 5)
    private val manual = math.copy(name = "自习", dayOfWeek = 5, source = MANUAL)
    private val changed = ParsedSchedule(listOf(math.copy(dayOfWeek = 2), lab))

    private fun inMemory(test: suspend (AppDatabase, AppDao) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            test(db, db.appDao())
        } finally {
            db.close()
        }
    }

    @Test fun overwriteAndUndoKeepManualEditsSourcesColorsDatesAndIgnoredRows() = inMemory { _, dao ->
        val edited = math.copy(room = "个人教室", source = math.sourceForEdit())
        dao.insertCopy(a, listOf(edited, lab, manual))
        val hidden = dao.existing(a.id).single { it.name == lab.name }
        dao.ignore(hidden, start)
        val before = dao.existing(a.id)
        val ignored = dao.ignored(a.id, 2026, 3).first()
        assertEquals(hidden, ignored.single().course)
        assertTrue(dao.ignored(a.id, 2026, 12).first().isEmpty())
        val saved = dao.importSchedule(a.id, changed, later, a, before, ignored)
        val imported = dao.existing(a.id)
        assertTrue(dao.allIgnored(a.id).isEmpty())
        val entry = dao.history(a.id).first().single()
        assertEquals(entry.id, saved.snapshotId)
        assertTrue(entry.overwrite)
        assertFalse(entry.restored)
        assertEquals(before.size, entry.courseCount)
        assertEquals(1, entry.ignoredCount)
        assertEquals(2, dao.restoreSnapshot(a.id, entry.id))
        assertEquals(before, dao.existing(a.id))
        assertEquals(start, dao.profile(a.id)?.startMillis)
        assertEquals(ignored, dao.allIgnored(a.id))
        val undo = dao.history(a.id).first().first()
        assertTrue(undo.restored)
        dao.restoreSnapshot(a.id, undo.id)
        assertEquals(imported, dao.existing(a.id))
        assertEquals(later, dao.profile(a.id)?.startMillis)
        assertTrue(dao.allIgnored(a.id).isEmpty())
    }

    @Test fun smartMergePreservesMissingAndCreatesRecoverableHistory() = inMemory { _, dao ->
        val profile = a.copy(startMillis = null)
        dao.insertCopy(profile, listOf(math, lab, manual))
        val before = dao.existing(a.id)
        val partial = ParsedSchedule(listOf(math.copy(room = "301")))
        val plan = ScheduleMerge.compare(profile, date, before, partial)
        val saved = dao.mergeSchedule(plan, emptySet(), later, keepMissing = true)
        assertEquals(3, saved.count)
        assertTrue(dao.existing(a.id).containsAll(before.filter { it.name != math.name }))
        val entry = dao.history(a.id).first().single()
        assertEquals(entry.id, saved.snapshotId)
        assertFalse(entry.overwrite)
        assertEquals(start, entry.startMillis)
        dao.restoreSnapshot(a.id, entry.id)
        assertEquals(before, dao.existing(a.id))
        assertEquals(start, dao.profile(a.id)?.startMillis)
    }

    @Test fun overwriteKeepingManualIsTermBoundAndPreservesIdsAndColors() = inMemory { _, dao ->
        dao.insertCopy(a, listOf(math, manual))
        val before = dao.existing(a.id)
        val kept = before.single { it.source == MANUAL }
        assertTrue(runCatching { dao.importSchedule(a.id, changed, spring, keepManual = true) }.isFailure)
        assertTrue(dao.history(a.id).first().isEmpty())
        val write = dao.importSchedule(a.id, changed, later, a, before, keepManual = true)
        val rows = dao.existing(a.id)
        assertEquals(3, write.count)
        assertEquals(kept, rows.single { it.source == MANUAL })
        assertEquals(2, rows.single { it.name == math.name }.dayOfWeek)
        dao.restoreSnapshot(a.id, requireNotNull(write.snapshotId))
        assertEquals(before, dao.existing(a.id))
        assertEquals(a, dao.profile(a.id))
    }

    @Test fun historyRetentionRestoresOldestAndIsolatesProfilesAndClearing() = inMemory { _, dao ->
        dao.insert(a)
        dao.insertCopy(b, listOf(manual, lab))
        assertNull(dao.importSchedule(a.id, changed, start).snapshotId)
        assertTrue(dao.history(a.id).first().isEmpty())
        dao.importSchedule(b.id, changed, start)
        val other = dao.history(b.id).first().single()
        val versions = mutableListOf<List<Course>>()
        repeat(4) { index ->
            versions += dao.existing(a.id)
            dao.importSchedule(a.id, ParsedSchedule(listOf(math.copy(room = "教室$index"))), start)
        }
        val entries = dao.history(a.id).first()
        assertEquals(3, entries.size)
        assertTrue(entries.zipWithNext().all { (first, second) -> first.id > second.id })
        assertTrue(runCatching { dao.restoreSnapshot(a.id, other.id) }.exceptionOrNull() is StaleSchedule)
        dao.restoreSnapshot(a.id, entries.last().id)
        assertEquals(versions[1], dao.existing(a.id))
        assertEquals(3, dao.history(a.id).first().size)
        assertTrue(dao.snapshotRows(entries.last().id).isEmpty())
        dao.ignore(dao.existing(a.id).first(), start)
        val current = dao.existing(a.id)
        val ignored = dao.allIgnored(a.id)
        val ids = dao.history(a.id).first().map { it.id }
        dao.clearHistory(a.id)
        assertTrue(dao.history(a.id).first().isEmpty())
        for (id in ids) assertTrue(dao.snapshotRows(id).isEmpty())
        assertEquals(current, dao.existing(a.id))
        assertEquals(ignored, dao.allIgnored(a.id))
        assertEquals(other, dao.history(b.id).first().single())
        dao.importSchedule(a.id, changed, spring)
        assertEquals(ignored, dao.ignored(a.id, 2026, 3).first())
        val last = dao.history(a.id).first().single()
        dao.delete(a.id)
        assertTrue(dao.snapshotRows(last.id).isEmpty())
        assertTrue(dao.history(a.id).first().isEmpty())
        assertTrue(dao.allIgnored(a.id).isEmpty())
        assertEquals(other, dao.history(b.id).first().single())
    }

    @Test fun ignoreIsAtomicAndStalePreviewsAreRejected() = inMemory { _, dao ->
        dao.insertCopy(a, listOf(math, lab, manual))
        val all = dao.existing(a.id)
        val row = all.single { it.name == lab.name }
        assertTrue(runCatching { dao.ignore(row, spring) }.exceptionOrNull() is StaleSchedule)
        assertTrue(runCatching { dao.ignore(all.single { it.source == MANUAL }, start) }.isFailure)
        dao.ignore(row, start)
        assertTrue(runCatching { dao.ignore(row, start) }.exceptionOrNull() is StaleSchedule)
        val before = dao.existing(a.id)
        val plan = ScheduleMerge.compare(a, date, before, changed)
        val hidden = dao.allIgnored(a.id)
        dao.unignore(b.id, hidden.single().id)
        assertEquals(hidden, dao.allIgnored(a.id))
        dao.unignore(a.id, hidden.single().id)
        assertTrue(dao.allIgnored(a.id).isEmpty())
        assertTrue(runCatching {
            dao.mergeSchedule(plan, emptySet(), start, expectedIgnored = hidden)
        }.exceptionOrNull() is StaleSchedule)
        assertTrue(runCatching {
            dao.importSchedule(a.id, changed, start, a, before, hidden)
        }.exceptionOrNull() is StaleSchedule)
        assertTrue(runCatching {
            dao.importSchedule(a.id, changed, start, a, all)
        }.exceptionOrNull() is StaleSchedule)
        assertEquals(before, dao.existing(a.id))
        assertTrue(dao.history(a.id).first().isEmpty())
    }

    @Test fun failedUpdateAndRestoreLeaveBothLiveDataAndSnapshotsIntact() = inMemory { db, dao ->
        dao.insertCopy(a, listOf(math, lab))
        repeat(3) { dao.importSchedule(a.id, changed, start) }
        dao.ignore(dao.existing(a.id).first(), start)
        val before = dao.existing(a.id)
        val ignored = dao.allIgnored(a.id)
        val history = dao.history(a.id).first()
        val oldest = history.last()
        val oldestRows = dao.snapshotRows(oldest.id)
        db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER history_failure BEFORE UPDATE OF startMillis
            ON profiles BEGIN SELECT RAISE(ABORT, 'test'); END""")
        assertTrue(runCatching { dao.importSchedule(a.id, changed, later) }.isFailure)
        assertTrue(runCatching { dao.restoreSnapshot(a.id, oldest.id) }.isFailure)
        assertEquals(before, dao.existing(a.id))
        assertEquals(ignored, dao.allIgnored(a.id))
        assertEquals(history, dao.history(a.id).first())
        assertEquals(oldestRows, dao.snapshotRows(oldest.id))
    }

    @Test fun v4UpgradeAndReopenRestoreTheLastVisibleCourseAndIgnoredState() = runBlocking {
        val name = "test-history-${System.nanoTime()}"
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.migration4To5).build()
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL("CREATE TABLE profiles (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, startMillis INTEGER)")
                old.execSQL("""CREATE TABLE courses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    profileId TEXT NOT NULL, name TEXT NOT NULL, teacher TEXT NOT NULL, room TEXT NOT NULL,
                    dayOfWeek INTEGER NOT NULL, startPeriod INTEGER NOT NULL, endPeriod INTEGER NOT NULL,
                    weeks TEXT NOT NULL, colorIndex INTEGER NOT NULL, source TEXT)""")
                old.execSQL("INSERT INTO profiles VALUES ('a','秋季',$start)")
                old.execSQL("INSERT INTO courses VALUES (42,'a','数学','王老师','101',3,1,2,'1,2,3,4',4,'school')")
                old.version = 4
            }
            val row = math.copy(id = 42, profileId = a.id)
            val upgraded = open()
            try {
                val dao = upgraded.appDao()
                assertEquals(listOf(row), dao.existing(a.id))
                dao.importSchedule(a.id, changed, later)
                for (c in dao.existing(a.id)) dao.ignore(c, later)
                dao.importSchedule(a.id, changed, start)
            } finally {
                upgraded.close()
            }
            val reopened = open()
            try {
                val dao = reopened.appDao()
                val entries = dao.history(a.id).first()
                assertEquals(2, entries.size)
                assertEquals(0, dao.restoreSnapshot(a.id, entries.first().id))
                assertEquals(2, dao.ignored(a.id, 2026, 3).first().size)
                assertEquals(1, dao.restoreSnapshot(a.id, entries.last().id))
                assertEquals(listOf(row), dao.existing(a.id))
                assertTrue(dao.allIgnored(a.id).isEmpty())
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
