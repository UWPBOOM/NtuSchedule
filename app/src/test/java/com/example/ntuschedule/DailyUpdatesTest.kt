package com.example.ntuschedule

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test

class DailyUpdatesTest {
    private class MemoryStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        private val lock = Mutex()
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            lock.withLock { transform(data.value).also { data.value = it } }
    }
    private val store = MemoryStore()
    private val latest = ReleaseInfo(ReleaseVersion(99, 1, 2), "• 改进课表更新")
    private val prefs get() = store.data.value

    @Test fun concurrentForegroundAndBackgroundMakeOneRequestAndDismissalSurvivesReentry() = runBlocking {
        var calls = 0
        store.edit { it[Prefs.updateSource] = UpdateSource.GITHUB.host }
        coroutineScope {
            repeat(10) {
                launch {
                    checkDaily(store, 500, true) { source ->
                        calls++
                        assertEquals(UpdateSource.GITHUB, source)
                        yield()
                        latest
                    }
                }
            }
        }
        assertEquals(1, calls)
        assertEquals(UpdateNotice(500, latest.version, UpdateSource.GITHUB, latest.notes), prefs.updateNotice())
        store.edit { it.clearUpdateNotice() }
        assertNull(prefs[Prefs.pendingNotes])
        checkDaily(store, 500, true) { calls++; latest }
        assertNull(prefs.updateNotice())
        assertEquals(1, calls)
        checkDaily(store, 501, true) { calls++; latest }
        assertEquals(2, calls)
        assertEquals(501L, prefs.updateNotice()?.day)
    }

    @Test fun offlineAndDisabledDoNotClaimADayAndErrorsStaySilent() = runBlocking {
        var calls = 0
        checkDaily(store, 40, false) { calls++; latest }
        store.edit { it[Prefs.autoUpdate] = false }
        checkDaily(store, 40, true) { calls++; latest }
        assertNull(prefs[Prefs.updateDay])
        assertEquals(0, calls)
        store.edit { it[Prefs.autoUpdate] = true }
        checkDaily(store, 40, true) { calls++; throw IOException("test") }
        checkDaily(store, 40, true) { calls++; latest }
        assertEquals(1, calls)
        assertNull(prefs.updateNotice())
    }

    @Test fun onlyNewerOfficialVersionsPromptAndSourceChangesInvalidateResponses() = runBlocking {
        checkDaily(store, 1, true) { ReleaseInfo(installedVersion) }
        assertNull(prefs.updateNotice())
        checkDaily(store, 2, true) { ReleaseInfo(ReleaseVersion(1,0,0)) }
        assertNull(prefs.updateNotice())
        checkDaily(store, 3, true) {
            store.edit { it[Prefs.updateSource] = UpdateSource.GITHUB.host }
            latest
        }
        assertNull(prefs.updateNotice())
        checkDaily(store, 4, true) {
            store.edit { it[Prefs.autoUpdate] = false }
            latest
        }
        assertNull(prefs.updateNotice())
    }

    @Test fun invalidStoredVersionOrMismatchedHostCannotLaunchADownload() = runBlocking {
        checkDaily(store, 2, true) { latest }
        assertNotNull(prefs.updateNotice())
        store.edit { it[Prefs.pendingVersion] = "https://invalid.example" }
        assertNull(prefs.updateNotice())
        store.edit {
            it[Prefs.pendingVersion] = latest.toString()
            it[Prefs.pendingHost] = "invalid.example"
        }
        assertNull(prefs.updateNotice())
    }

    @Test fun cancellationIsPropagated() {
        assertThrows(CancellationException::class.java) {
            runBlocking { checkDaily(store, 100, true) { throw CancellationException() } }
        }
    }
}
