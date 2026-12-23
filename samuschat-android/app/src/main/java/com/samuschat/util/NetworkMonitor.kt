package com.samuschat.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

/** No SSID, addresses or other network identifiers leave this observer. */
fun networkChanges(context: Context) = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    var previous: Network? = null
    var initialized = false
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
            if (!initialized || previous != network) {
                previous = network; initialized = true; trySend(Unit)
            }
        }
        override fun onLost(network: Network) {
            if (network == previous) { previous = null; trySend(Unit) }
        }
    }
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}
