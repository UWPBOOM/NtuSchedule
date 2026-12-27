package com.example.ntuschedule

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import com.example.ntuschedule.portal.LoginVault
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.Channel

internal suspend fun AppDao.migrateStarts(prefs: MutablePreferences) {
    for (id in profileIds()) {
        val key = Prefs.startFor(id)
        val value = prefs[key] ?: continue
        if (value > 0) migrateStart(id, value.pickerDate().monday().pickerMillis())
        prefs.remove(key)
    }
}

class ScheduleApp : Application() {
    val repo by lazy { CourseRepository(this) }
    override fun onCreate() {
        super.onCreate()
        repo.start()
    }
}

class CourseRepository(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val dao = AppDatabase.open(context).appDao()
    val vault = LoginVault(context) { edit { it.clearExamCache() } }
    private val store = context.dataStore
    val data = combine(dao.schedules().filter { it.isNotEmpty() }, store.data) { rows, prefs ->
        ScheduleData(rows.map { it.profile }, rows.flatMap { it.courses }.sortedBy { it.id }, prefs)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    internal fun checkForDailyUpdate(day: Long) {
        scope.launch { checkDaily(store, day, context.connected()) }
    }

    fun start() {
        write {
            dao.initialize()
            store.edit { prefs ->
                // Retrying after a process death must never overwrite a later Room import.
                dao.migrateStarts(prefs)
                prefs.migrateExamCache()
                if (prefs[Prefs.start] == null) {
                    val today = LocalDate.now(campusZone)
                    prefs[Prefs.start] = (AcademicTerm.at(today).knownMonday ?: today.monday()).pickerMillis()
                }
            }
            vault.initialize()
        }
    }

    // Serialize independent edits without dropping a user action.
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    init {
        scope.launch {
            for (action in writes) try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "保存失败，请检查存储空间后重试", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun write(block: suspend () -> Unit) {
        check(writes.trySend(block).isSuccess)
    }

    fun changeSubject(course: Course, label: String, color: Int?) = write {
        if (color != null) dao.recolor(course.profileId, course.name, color)
        store.edit { it.setShortName(course.profileId, course.name, label) }
    }

    fun edit(change: (MutablePreferences) -> Unit) = write { store.edit { change(it) } }

    internal suspend fun restore(archive: ScheduleBackup, name: String, appearance: Boolean) {
        val profile = archive.newProfile(name)
        require(profile.name.isNotBlank())
        withContext(Dispatchers.IO + NonCancellable) {
            dao.insertCopy(profile, archive.courses)
            try {
                store.edit { archive.applyTo(it, profile.id, appearance) }
            } catch (error: Exception) {
                // Only remove the new copy if its profile settings could not be saved.
                dao.delete(profile.id)
                throw error
            }
        }
    }

    fun newProfile(name: String) = write {
        val profile = ScheduleProfile(name = name)
        dao.insert(profile)
        store.edit { it[Prefs.selected] = profile.id }
    }

    fun deleteProfile(id: String) = write {
        dao.delete(id)
        if (!dao.exists(id)) store.edit {
            it.remove(Prefs.startFor(id))
            it.remove(Prefs.movesFor(id))
            it.remove(Prefs.layoutFor(id))
            it.remove(Prefs.bellsFor(id))
            it.remove(Prefs.nicknamesFor(id))
            if (it[Prefs.selected] == id) it.remove(Prefs.selected)
        }
    }
}
