package com.twitchnitro.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pure transition helper: triggers auto-reconnect ONLY on `offline -> online` recovery. */
fun shouldTriggerAutoReconnect(wasOnline: Boolean, isNowOnline: Boolean): Boolean =
    !wasOnline && isNowOnline

/**
 * Lightweight ConnectivityManager observer exposing real-time online/offline state
 * via [isOnline] using the already-declared `ACCESS_NETWORK_STATE` permission.
 */
class NetworkMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val registered = AtomicBoolean(false)

    private val _isOnline = MutableStateFlow(hasInternetCapability(appContext))
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshState()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            _isOnline.value = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

        override fun onLost(network: Network) {
            refreshState()
        }

        override fun onUnavailable() {
            _isOnline.value = false
        }
    }

    fun start() {
        refreshState()
        val cm = connectivityManager ?: return
        if (!registered.compareAndSet(false, true)) return
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Throwable) {
            registered.set(false)
        }
    }

    fun stop() {
        val cm = connectivityManager ?: return
        if (!registered.compareAndSet(true, false)) return
        try {
            cm.unregisterNetworkCallback(callback)
        } catch (_: Throwable) {
            // Already unregistered by framework.
        }
    }

    private fun refreshState() {
        _isOnline.value = hasInternetCapability(appContext)
    }
}
