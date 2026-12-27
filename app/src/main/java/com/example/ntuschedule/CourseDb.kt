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

    @Transaction
    suspend fun insertCopy(profile: ScheduleProfile, courses: List<Course>) {
        insert(profile)
        insertCourses(courses.map { it.copy(id = 0, profileId = profile.id) })
    }

    // Both writes and the observable snapshot share Room's transaction boundary.
    @Transaction
    suspend fun importSchedule(id: String, schedule: ParsedSchedule, monday: Long): Int {
        val date = monday.pickerDate()
        require(date == date.monday() && date.pickerMillis() == monday && date.year in 1900..2100)
        val count = replaceCourses(id, schedule)
        check(setStart(id, monday) == 1)
        return count
    }

    @Transaction
    suspend fun mergeSchedule(plan: ScheduleMerge, acceptedLegacy: Set<Int>, monday: Long): Int {
        val date = monday.pickerDate()
        require(date == date.monday() && date.pickerMillis() == monday && date.year in 1900..2100)
        require(plan.previousMonday in AcademicTerm.at(date))
        val id = plan.target.id
        if (profile(id) != plan.target || existing(id) != plan.before) throw StaleSchedule()
        val merged = plan.merged(acceptedLegacy)
        val keep = merged.filter { it.id != 0 }.associateBy { it.id }
        for (old in plan.before) {
            val next = keep[old.id]
            if (next == null) remove(old) else if (old != next) update(next)
        }
        insertCourses(merged.filter { it.id == 0 })
        check(setStart(id, monday) == 1)
        return merged.size
    }

    @Transaction
    suspend fun replaceCourses(profileId: String, schedule: ParsedSchedule): Int {
        require(schedule.canReplace && exists(profileId))
        val colors = existing(profileId).associateTo(mutableMapOf()) { it.name to it.colorIndex }
        val fresh = schedule.courses.map {
            val index = colors.getOrPut(it.name) { colors.size }
            it.copy(profileId = profileId, id = 0, colorIndex = index, source = IMPORTED)
        }.distinct()
        deleteCourses(profileId)
        insertCourses(fresh)
        return fresh.size
    }
}

@Database(entities = [Course::class, ScheduleProfile::class], version = 4, exportSchema = false)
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

        fun open(context: Context) = Room.databaseBuilder(
            context.applicationContext, AppDatabase::class.java, "schedule_database"
        ).addMigrations(migration2To3, migration3To4).build()
    }
}
