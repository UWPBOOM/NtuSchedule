package com.example.ntuschedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Composable
fun rememberScheduleClock(): LocalDateTime {
    val context = LocalContext.current.applicationContext
    // Re-subscribing when STARTED also refreshes immediately after a suspended night.
    val ticks = remember(context) {
        callbackFlow {
            fun refresh() { trySend(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)) }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = refresh()
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            refresh()
            awaitClose { context.unregisterReceiver(receiver) }
        }
    }
    val now by ticks.collectAsStateWithLifecycle(initialValue = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES))
    return now
}
