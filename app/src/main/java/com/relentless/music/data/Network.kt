package com.relentless.music.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the phone has a working internet connection right now (validated by the system), as it changes. */
class NetworkState(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _online = MutableStateFlow(check())
    @Suppress("UNUSED_PARAMETER") private fun set(v: Boolean, why: String) { _online.value = v }
    val online: StateFlow<Boolean> = _online

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = set(check(), "available")
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                set(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED), "caps")
            }
            // For the default network this means none is left. Asking the system here can still describe the lost one.
            override fun onLost(network: Network) = set(false, "lost")
        })
    }

    private fun check(): Boolean = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
}
