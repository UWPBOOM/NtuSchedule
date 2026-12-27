package com.example.ntuschedule

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

private const val DAILY_JOB = 23001
internal val installedVersion = ReleaseVersion.parse(BuildConfig.VERSION_NAME.removeSuffix("-preview"))
internal data class UpdateNotice(val day: Long, val version: ReleaseVersion, val source: UpdateSource, val notes: String = "")

internal fun MutablePreferences.clearUpdateNotice() {
    remove(Prefs.pendingVersion)
    remove(Prefs.pendingHost)
    remove(Prefs.pendingNotes)
}

internal fun Preferences.updateNotice(): UpdateNotice? {
    if (this[Prefs.autoUpdate] == false) return null
    val day = this[Prefs.updateDay] ?: return null
    val host = this[Prefs.pendingHost] ?: return null
    val source = UpdateSource.fromHost(this[Prefs.updateSource])
    if (source.host != host) return null
    val value = this[Prefs.pendingVersion] ?: return null
    val version = runCatching { ReleaseVersion.parse(value) }.getOrNull() ?: return null
    return if (version > installedVersion) UpdateNotice(day, version, source, this[Prefs.pendingNotes].orEmpty()) else null
}

// JobScheduler and the foreground can race after a reboot. Claim the local day
// in a single persisted edit before making any network request.
internal suspend fun checkDaily(
    store: DataStore<Preferences>, day: Long, connected: Boolean,
    lookup: suspend (UpdateSource) -> ReleaseInfo = UpdateChecker::latest
) {
    if (!connected) return
    try {
        var selected: UpdateSource? = null
        store.edit { prefs ->
            if (prefs[Prefs.autoUpdate] == false || prefs[Prefs.updateDay] == day) return@edit
            prefs[Prefs.updateDay] = day
            prefs.clearUpdateNotice()
            selected = UpdateSource.fromHost(prefs[Prefs.updateSource])
        }
        val source = selected ?: return
        val (version, notes) = lookup(source)
        if (version <= installedVersion) return
        store.edit { prefs ->
            if (prefs[Prefs.autoUpdate] != false && prefs[Prefs.updateDay] == day &&
                UpdateSource.fromHost(prefs[Prefs.updateSource]) == source) {
                prefs[Prefs.pendingHost] = source.host
                prefs[Prefs.pendingVersion] = version.toString()
                if (notes.isNotBlank()) prefs[Prefs.pendingNotes] = notes
            }
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        // Offline, malformed metadata or unavailable storage must not interrupt the timetable.
        // The explicit check in About remains available without the daily limit.
    }
}

internal fun Context.scheduleUpdates(enabled: Boolean) {
    val scheduler = getSystemService(JobScheduler::class.java) ?: return
    try {
        if (!enabled) scheduler.cancel(DAILY_JOB)
        else if (scheduler.getPendingJob(DAILY_JOB) == null) {
            scheduler.schedule(JobInfo.Builder(DAILY_JOB, ComponentName(this, DailyUpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(TimeUnit.DAYS.toMillis(1))
                .setPersisted(true)
                .build())
        }
    } catch (_: RuntimeException) {
        // On devices that disallow background jobs we still check on foreground entry.
    }
}

internal fun Context.connected(): Boolean = runCatching {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return false
    manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}.getOrDefault(false)

class DailyUpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        task = scope.launch {
            checkDaily(applicationContext.dataStore, LocalDate.now().toEpochDay(), true)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        task?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

@Composable
internal fun DailyUpdateHost(onHome: Boolean) {
    val context = LocalContext.current
    val repo = LocalRepo.current
    val data = LocalSchedule.current
    val day = rememberScheduleClock().toLocalDate().toEpochDay()
    var resumed by remember { mutableStateOf(false) }
    LaunchedEffect(data.autoUpdate) {
        withContext(Dispatchers.IO) { context.applicationContext.scheduleUpdates(data.autoUpdate) }
    }
    LifecycleResumeEffect(day, data.autoUpdate) {
        resumed = true
        if (data.autoUpdate) repo.checkForDailyUpdate(day)
        onPauseOrDispose { resumed = false }
    }
    val notice = data.pendingUpdate ?: return
    if (onHome && resumed && notice.day == day) {
        UpdatePrompt(notice, dismiss = {
            repo.edit { if (it.updateNotice() == notice) it.clearUpdateNotice() }
        }, open = { context.openInBrowser(it) })
    }
}

@Composable
internal fun UpdatePrompt(notice: UpdateNotice, dismiss: () -> Unit, open: (String) -> Unit) {
    var handled by remember(notice) { mutableStateOf(false) }
    if (handled) return
    fun finish(download: Boolean) {
        if (handled) return
        handled = true
        dismiss()
        if (download) open(notice.source.apkUrl(notice.version))
    }
    AlertDialog(
        onDismissRequest = { finish(false) },
        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
        title = { Text("发现新版本 ${notice.version}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("当前版本 ${BuildConfig.VERSION_NAME} · ${notice.source.label}")
                ReleaseNotesCard(notice.version, notice.notes, open)
                if (BuildConfig.VERSION_NAME.endsWith("-preview")) Hint("正式版与预览版可同时安装，数据相互独立。")
            }
        },
        confirmButton = { Button({ finish(true) }) { Text("浏览器下载") } },
        dismissButton = { TextButton({ finish(false) }) { Text("取消") } }
    )
}
