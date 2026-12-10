package com.relentless.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.relentless.music.AppGraph
import com.relentless.music.R
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.UnknownHostException

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val offline: Boolean, val message: String?) : Load<Nothing>
}

/** Loads one thing for a screen, survives rotation, and can be asked again. */
class LoadVm<T>(private val fetch: suspend () -> T) : ViewModel() {
    var state by mutableStateOf<Load<T>>(Load.Loading)
        private set

    /** Shown from what was saved while offline (or failed offline): fetched again once back online. */
    private var stale = false

    init { reload() }

    /** Back online: a page from the saved copy is fetched again and swapped in quietly; one that failed, reloaded. */
    fun refreshIfStale() {
        if (!stale) return
        if (state is Load.Failed || state is Load.Loading) { if (state is Load.Failed) reload(); return }
        stale = false
        viewModelScope.launch {
            runCatching { fetch() }.onSuccess { state = Load.Ready(it) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; stale = true }
        }
    }

    /** Swaps in a changed copy (after editing it), without fetching again. */
    fun replace(value: T) { state = Load.Ready(value) }

    fun reload() {
        state = Load.Loading
        viewModelScope.launch {
            stale = !AppGraph.network.online.value
            state = try {
                Load.Ready(fetch())
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Load.Failed(offline = e is UnknownHostException || e.cause is UnknownHostException || (e is IOException && e.message?.contains("connect", true) == true), e.message)
            }
        }
    }
}

/**
 * One [LoadVm] per [key]: a new key (another album, another account) loads afresh. A page loaded offline (from what
 * was saved) refreshes by itself when the connection comes back.
 */
@Composable
fun <T> rememberLoad(key: String, fetch: suspend () -> T): LoadVm<T> {
    val vm = viewModel(key = key) { LoadVm(fetch) }
    val online by AppGraph.network.online.collectAsState()
    LaunchedEffect(online) { if (online) vm.refreshIfStale() }
    return vm
}

/** The standard failure screen: offline or not, with a retry. */
@Composable
fun FailedState(f: Load.Failed, onRetry: () -> Unit) {
    EmptyState(
        R.drawable.ic_retry,
        stringResource(R.string.error_title),
        if (f.offline) stringResource(R.string.error_offline) else f.message ?: "",
        action = stringResource(R.string.retry), onAction = onRetry,
    )
}
