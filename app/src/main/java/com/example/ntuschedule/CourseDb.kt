package com.example.ntuschedule

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.util.UUID

@Entity(tableName = "profiles")
data class ScheduleProfile(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String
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
    val colorIndex: Int
)

@Dao
interface AppDao {
    @Query("SELECT * FROM profiles ORDER BY rowid")
    fun profiles(): Flow<List<ScheduleProfile>>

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

    @Query("SELECT * FROM courses ORDER BY id")
    fun courses(): Flow<List<Course>>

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

    @Transaction
    suspend fun importCourses(profileId: String, courses: List<Course>, overwrite: Boolean): Int {
        require(courses.isNotEmpty() && exists(profileId))
        require(!overwrite || courses.any { !it.unscheduled })
        val original = existing(profileId)
        val known = if (overwrite) mutableSetOf() else original.mapTo(mutableSetOf()) { it.identity() }
        val colors = original.associate { it.name to it.colorIndex }.toMutableMap()
        val fresh = courses.filter { known.add(it.identity()) }.map {
            val index = colors.getOrPut(it.name) { colors.size }
            it.copy(profileId = profileId, id = 0, colorIndex = index)
        }
        if (overwrite) deleteCourses(profileId)
        insertCourses(fresh)
        return fresh.size
    }
}

fun Course.identity() = copy(id = 0, profileId = "", colorIndex = 0)

// Keep the v2 schema, database filename and keys used by the installed app.
@Database(entities = [Course::class, ScheduleProfile::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        fun open(context: Context) = Room.databaseBuilder(
            context.applicationContext, AppDatabase::class.java, "schedule_database"
        ).build()
    }
}
