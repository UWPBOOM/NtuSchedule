package com.example.ntuschedule

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json

// Keep each course in its own row. A whole timetable can exceed SQLite's cursor window.
// These private database records keep IDs and source fields that portable backups omit.
class StoredCourseConverter {
    @TypeConverter fun encode(value: Course): String = Json.encodeToString(value)
    @TypeConverter fun decode(value: String): Course = Json.decodeFromString(value)
}

@Entity(
    tableName = "ignored_courses",
    foreignKeys = [ForeignKey(entity = ScheduleProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "year", "semester"])]
)
@TypeConverters(StoredCourseConverter::class)
data class IgnoredCourse(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: String,
    val year: Int,
    val semester: Int,
    val course: Course
)

@Entity(
    tableName = "schedule_snapshots",
    foreignKeys = [ForeignKey(entity = ScheduleProfile::class, parentColumns = ["id"],
        childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId"])]
)
data class ScheduleSnapshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: String,
    val createdAt: Long,
    val startMillis: Long?,
    val courseCount: Int,
    val ignoredCount: Int,
    val overwrite: Boolean,
    val restored: Boolean
)

@Entity(
    tableName = "snapshot_courses",
    primaryKeys = ["snapshotId", "position"],
    foreignKeys = [ForeignKey(entity = ScheduleSnapshot::class, parentColumns = ["id"],
        childColumns = ["snapshotId"], onDelete = ForeignKey.CASCADE)]
)
@TypeConverters(StoredCourseConverter::class)
data class SnapshotCourse(
    val snapshotId: Long,
    val position: Int,
    val course: Course,
    val ignoredId: Long? = null,
    val year: Int? = null,
    val semester: Int? = null
)

internal fun createHistoryTables(db: SupportSQLiteDatabase) {
    db.execSQL("""CREATE TABLE ignored_courses (
        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId TEXT NOT NULL,
        year INTEGER NOT NULL, semester INTEGER NOT NULL, course TEXT NOT NULL,
        FOREIGN KEY(profileId) REFERENCES profiles(id) ON DELETE CASCADE)""")
    db.execSQL("""CREATE INDEX index_ignored_courses_profileId_year_semester
        ON ignored_courses (profileId, year, semester)""")
    db.execSQL("""CREATE TABLE schedule_snapshots (
        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, profileId TEXT NOT NULL,
        createdAt INTEGER NOT NULL, startMillis INTEGER, courseCount INTEGER NOT NULL,
        ignoredCount INTEGER NOT NULL, overwrite INTEGER NOT NULL, restored INTEGER NOT NULL,
        FOREIGN KEY(profileId) REFERENCES profiles(id) ON DELETE CASCADE)""")
    db.execSQL("CREATE INDEX index_schedule_snapshots_profileId ON schedule_snapshots (profileId)")
    db.execSQL("""CREATE TABLE snapshot_courses (
        snapshotId INTEGER NOT NULL, position INTEGER NOT NULL, course TEXT NOT NULL,
        ignoredId INTEGER, year INTEGER, semester INTEGER, PRIMARY KEY(snapshotId, position),
        FOREIGN KEY(snapshotId) REFERENCES schedule_snapshots(id) ON DELETE CASCADE)""")
}

data class ScheduleWrite(val count: Int, val snapshotId: Long?)

// Must run inside the caller's Room transaction, before any live data are changed.
internal suspend fun AppDao.saveSnapshot(
    profile: ScheduleProfile,
    before: List<Course>,
    previousMonday: Long?,
    overwrite: Boolean,
    restored: Boolean = false,
    term: AcademicTerm? = null,
    expectedIgnored: List<IgnoredCourse>? = null
): Long? {
    val ignored = allIgnored(profile.id)
    if (expectedIgnored != null) {
        requireNotNull(term)
        if (ignored.filter { it.year == term.year && it.semester == term.semester } != expectedIgnored) throw StaleSchedule()
    }
    if (!restored && before.isEmpty() && ignored.isEmpty()) return null
    val snapshot = ScheduleSnapshot(
        profileId = profile.id, createdAt = System.currentTimeMillis(),
        startMillis = profile.startMillis ?: previousMonday,
        courseCount = before.size, ignoredCount = ignored.size,
        overwrite = overwrite, restored = restored
    )
    val key = insertSnapshot(snapshot)
    insertSnapshotCourses(buildList {
        for (row in before) add(SnapshotCourse(key, size, row))
        for (row in ignored) add(SnapshotCourse(key, size, row.course, row.id, row.year, row.semester))
    })
    trimHistory(profile.id)
    return key
}
