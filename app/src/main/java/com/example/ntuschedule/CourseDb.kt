package com.example.ntuschedule

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.util.UUID

@Entity(tableName = "profiles")
data class ScheduleProfile(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val startMillis: Long? = null
)

data class ProfileCourses(
    @Embedded val profile: ScheduleProfile,
    @Relation(parentColumn = "id", entityColumn = "profileId") val courses: List<Course>
)

@Serializable
@Entity(tableName = "courses")
data class Course(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val profileId: String = "",
    val name: String,
    val teacher: String,
    val room: String,
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: String,
    val colorIndex: Int,
    // null for pre-2.3 rows. New rows distinguish manual additions from imported baselines.
    val source: String? = null
)

@Dao
interface AppDao {
    @Query("SELECT * FROM profiles ORDER BY rowid")
    @Transaction
    fun schedules(): Flow<List<ProfileCourses>>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun profile(id: String): ScheduleProfile?

    @Query("UPDATE profiles SET startMillis = :millis WHERE id = :id")
    suspend fun setStart(id: String, millis: Long?): Int

    @Query("UPDATE profiles SET startMillis = :millis WHERE id = :id AND startMillis IS NULL")
    suspend fun migrateStart(id: String, millis: Long)

    @Query("SELECT id FROM profiles")
    suspend fun profileIds(): List<String>

    @Query("SELECT count(*) FROM profiles")
    suspend fun count(): Int

    @Query("SELECT EXISTS (SELECT 1 FROM profiles WHERE id = :profileId)")
    suspend fun exists(profileId: String): Boolean

    @Insert
    suspend fun insert(profile: ScheduleProfile)

    @Transaction
    suspend fun initialize() {
        if (count() == 0) insert(ScheduleProfile(name = "我的课表"))
    }

    @Query("UPDATE profiles SET name = :newName WHERE id = :id")
    suspend fun rename(id: String, newName: String)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteProfile(id: String)

    @Transaction
    suspend fun delete(id: String) {
        if (count() <= 1) return
        deleteCourses(id)
        deleteProfile(id)
    }

    @Query("SELECT * FROM courses WHERE profileId = :profileId ORDER BY id")
    suspend fun existing(profileId: String): List<Course>

    @Insert
    suspend fun insertCourses(courses: List<Course>)

    @Query("UPDATE courses SET colorIndex = :color WHERE profileId = :profile AND name = :name")
    suspend fun recolor(profile: String, name: String, color: Int)

    @Update
    suspend fun update(course: Course)

    @Delete
    suspend fun remove(course: Course)

    @Query("DELETE FROM courses WHERE profileId = :profileId")
    suspend fun deleteCourses(profileId: String)

    @Query("SELECT * FROM ignored_courses WHERE profileId = :id AND year = :year AND semester = :semester ORDER BY id")
    fun ignored(id: String, year: Int, semester: Int): Flow<List<IgnoredCourse>>

    @Query("SELECT * FROM ignored_courses WHERE profileId = :id ORDER BY id")
    suspend fun allIgnored(id: String): List<IgnoredCourse>

    @Insert
    suspend fun insertIgnored(rows: List<IgnoredCourse>)

    @Query("DELETE FROM ignored_courses WHERE profileId = :id AND id = :ignoredId")
    suspend fun unignore(id: String, ignoredId: Long)

    @Query("DELETE FROM ignored_courses WHERE profileId = :id AND year = :year AND semester = :semester")
    suspend fun clearIgnoredTerm(id: String, year: Int, semester: Int)

    @Query("DELETE FROM ignored_courses WHERE profileId = :id")
    suspend fun clearIgnored(id: String)

    @Transaction
    suspend fun ignore(course: Course, monday: Long) {
        val term = checkedTerm(monday)
        require(course.source != MANUAL)
        val current = profile(course.profileId) ?: throw StaleSchedule()
        if (current.startMillis != null && current.startMillis != monday ||
            course !in existing(current.id)) throw StaleSchedule()
        insertIgnored(listOf(IgnoredCourse(profileId = current.id, year = term.year,
            semester = term.semester, course = course)))
        remove(course)
    }

    // The monotonic primary key also orders updates made within one millisecond.
    @Query("SELECT * FROM schedule_snapshots WHERE profileId = :id ORDER BY id DESC")
    fun history(id: String): Flow<List<ScheduleSnapshot>>

    @Query("DELETE FROM schedule_snapshots WHERE profileId = :id")
    suspend fun clearHistory(id: String)

    @Query("SELECT * FROM schedule_snapshots WHERE profileId = :id AND id = :snapshotId")
    suspend fun snapshot(id: String, snapshotId: Long): ScheduleSnapshot?

    @Query("SELECT * FROM snapshot_courses WHERE snapshotId = :snapshotId ORDER BY position")
    suspend fun snapshotRows(snapshotId: Long): List<SnapshotCourse>

    @Insert
    suspend fun insertSnapshot(snapshot: ScheduleSnapshot): Long

    @Insert
    suspend fun insertSnapshotCourses(rows: List<SnapshotCourse>)

    @Query("""DELETE FROM schedule_snapshots WHERE profileId = :id AND id NOT IN
        (SELECT id FROM schedule_snapshots WHERE profileId = :id ORDER BY id DESC LIMIT 3)""")
    suspend fun trimHistory(id: String)

    @Transaction
    suspend fun restoreSnapshot(id: String, snapshotId: Long, previousMonday: Long? = null): Int {
        val target = profile(id) ?: throw StaleSchedule()
        val entry = snapshot(id, snapshotId) ?: throw StaleSchedule()
        // Read the selected rows before saving the current state, which may evict this entry.
        val items = snapshotRows(snapshotId)
        val (visible, hidden) = items.partition { it.ignoredId == null }
        check(visible.size == entry.courseCount && hidden.size == entry.ignoredCount)
        check(items.all { it.course.profileId == id })
        val ignored = hidden.map {
            IgnoredCourse(checkNotNull(it.ignoredId), id, checkNotNull(it.year),
                checkNotNull(it.semester), it.course)
        }
        saveSnapshot(target, existing(id), previousMonday, overwrite = false, restored = true)
        deleteCourses(id)
        clearIgnored(id)
        insertCourses(visible.map { it.course })
        insertIgnored(ignored)
        check(setStart(id, entry.startMillis) == 1)
        return visible.size
    }

    @Transaction
    suspend fun insertCopy(profile: ScheduleProfile, courses: List<Course>) {
        insert(profile)
        insertCourses(courses.map { it.copy(id = 0, profileId = profile.id) })
    }

    // Both writes and the observable snapshot share Room's transaction boundary.
    @Transaction
    suspend fun importSchedule(
        id: String, schedule: ParsedSchedule, monday: Long,
        expectedProfile: ScheduleProfile? = null, expectedCourses: List<Course>? = null,
        expectedIgnored: List<IgnoredCourse>? = null, previousMonday: Long? = null, keepManual: Boolean = false
    ): ScheduleWrite {
        val term = checkedTerm(monday)
        require(schedule.canReplace)
        val current = profile(id) ?: throw StaleSchedule()
        val before = existing(id)
        if (expectedProfile != null && current != expectedProfile ||
            expectedCourses != null && before != expectedCourses.sortedBy { it.id }) throw StaleSchedule()
        if (keepManual) {
            val previous = requireNotNull(current.startMillis ?: previousMonday).pickerDate()
            require(previous in term && (schedule.firstMonday == null || schedule.firstMonday in term))
        }
        val snapshot = saveSnapshot(current, before, previousMonday, overwrite = true, term = term, expectedIgnored = expectedIgnored)
        clearIgnoredTerm(id, term.year, term.semester)
        val count = replaceRows(id, before, schedule, keepManual)
        check(setStart(id, monday) == 1)
        return ScheduleWrite(count, snapshot)
    }

    @Transaction
    suspend fun mergeSchedule(
        plan: ScheduleMerge, acceptedLegacy: Set<Int>, monday: Long,
        keepMissing: Boolean = false, expectedIgnored: List<IgnoredCourse>? = null
    ): ScheduleWrite {
        val term = checkedTerm(monday)
        require(plan.previousMonday in term && !plan.needsChoice)
        val id = plan.target.id
        if (profile(id) != plan.target || existing(id) != plan.before) throw StaleSchedule()
        val merged = plan.merged(acceptedLegacy, keepMissing)
        val snapshot = saveSnapshot(plan.target, plan.before, plan.previousMonday.pickerMillis(), overwrite = false,
            term = term, expectedIgnored = expectedIgnored)
        val keep = merged.filter { it.id != 0 }.associateBy { it.id }
        for (old in plan.before) {
            val next = keep[old.id]
            if (next == null) remove(old) else if (old != next) update(next)
        }
        insertCourses(merged.filter { it.id == 0 })
        check(setStart(id, monday) == 1)
        return ScheduleWrite(merged.size, snapshot)
    }

    @Transaction
    suspend fun replaceCourses(profileId: String, schedule: ParsedSchedule): Int {
        require(schedule.canReplace)
        val current = requireNotNull(profile(profileId))
        val before = existing(profileId)
        saveSnapshot(current, before, previousMonday = null, overwrite = true)
        return replaceRows(profileId, before, schedule)
    }
}

private suspend fun AppDao.replaceRows(
    profileId: String, before: List<Course>, schedule: ParsedSchedule, keepManual: Boolean = false
): Int {
    val colors = before.associateTo(mutableMapOf()) { it.name to it.colorIndex }
    val fresh = schedule.replacementRows(before, keepManual).map {
        if (it.source == MANUAL) it
        else it.copy(profileId = profileId, colorIndex = colors.getOrPut(it.name) { colors.size })
    }
    deleteCourses(profileId)
    insertCourses(fresh)
    return fresh.size
}

private fun checkedTerm(monday: Long): AcademicTerm {
    val date = monday.pickerDate()
    require(date == date.monday() && date.pickerMillis() == monday && date.year in 1900..2100)
    return AcademicTerm.at(date)
}

@Database(entities = [Course::class, ScheduleProfile::class, IgnoredCourse::class,
    ScheduleSnapshot::class, SnapshotCourse::class], version = 5, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE profiles ADD COLUMN startMillis INTEGER")
            }
        }

        val migration3To4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE courses ADD COLUMN source TEXT")
            }
        }

        val migration4To5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = createHistoryTables(db)
        }

        fun open(context: Context) = Room.databaseBuilder(
            context.applicationContext, AppDatabase::class.java, "schedule_database"
        ).addMigrations(migration2To3, migration3To4, migration4To5).build()
    }
}
