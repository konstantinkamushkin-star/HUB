package com.divehub.app.services

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.divehub.app.AppGraph
import com.divehub.app.R
import com.divehub.app.data.LogbookRepository
import com.divehub.app.data.OfflineFlushResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Debounced connectivity-aware flush for the offline dive-log queue.
 * Surfaces sync failures via [syncErrors] — callers should show Toast/Snackbar.
 */
class OfflineDiveLogConnectivityFlusher(
    private val app: Application,
    private val graph: AppGraph,
    private val scope: CoroutineScope,
) {
    /** Buffer ≥2 so sync failure + feed-publish warning are not collapsed by DROP_OLDEST. */
    private val _syncErrors = MutableSharedFlow<String>(
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val syncErrors = _syncErrors.asSharedFlow()

    private val mutex = Mutex()
    private var debounceJob: Job? = null
    private var lastOnline: Boolean? = null
    private var registered = false

    /** ~750ms — coalesces flapping without feeling sluggish. */
    private val debounceMs = 750L

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // Capabilities may arrive slightly later; still schedule — validated check in flush path is fine.
            onOnlineHint()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                (
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    )
            if (online) onOnlineHint() else lastOnline = false
        }

        override fun onLost(network: Network) {
            lastOnline = false
        }
    }

    fun start() {
        if (registered) return
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(request, callback)
            registered = true
            // First snapshot: if already online, schedule one flush (empty queue is a no-op).
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val online = caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (online) onOnlineHint(forceFirst = true)
        }
    }

    fun stop() {
        if (!registered) return
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.unregisterNetworkCallback(callback) }
        registered = false
        debounceJob?.cancel()
        debounceJob = null
        lastOnline = null
    }

    /** Explicit flush (session start / foreground) — still debounced to avoid spam with path events. */
    fun scheduleFlush() {
        scheduleDebouncedFlush()
    }

    private fun onOnlineHint(forceFirst: Boolean = false) {
        val previous = lastOnline
        lastOnline = true
        val becameOnline = previous == false
        val firstOnline = previous == null
        if (!forceFirst && !becameOnline && !firstOnline) return
        scheduleDebouncedFlush()
    }

    private fun scheduleDebouncedFlush() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            flushNow()
        }
    }

    private suspend fun flushNow() {
        mutex.withLock {
            val result = runCatching {
                LogbookRepository(graph).flushOfflineQueue(app)
            }.getOrElse {
                OfflineFlushResult(
                    failedCount = 1,
                    syncError = app.getString(R.string.logbook_offline_sync_failed),
                )
            }
            val syncMsg = result.syncError?.takeIf { result.failedCount > 0 && it.isNotBlank() }
                ?: app.getString(R.string.logbook_offline_sync_failed).takeIf { result.failedCount > 0 }
            // Dive sync may succeed while feed publish fails — surface both honestly
            // (combined when both fire so a single Toast cannot hide the feed warning).
            val feedMsg = result.feedPublishWarning?.takeIf { it.isNotBlank() }
            when {
                syncMsg != null && feedMsg != null ->
                    _syncErrors.emit("$syncMsg\n$feedMsg")
                syncMsg != null -> _syncErrors.emit(syncMsg)
                feedMsg != null -> _syncErrors.emit(feedMsg)
            }
        }
    }
}
