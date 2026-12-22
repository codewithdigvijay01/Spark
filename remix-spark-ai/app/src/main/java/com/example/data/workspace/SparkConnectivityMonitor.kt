package com.example.data.workspace

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/**
 * Lightweight lifecycle-aware connectivity observer for Offline Workspace UX.
 * Cleans up its ConnectivityManager.NetworkCallback automatically on disposal.
 */
data class SparkConnectivityUiState(
    val isOffline: Boolean = false,
    val justReconnected: Boolean = false
)

fun isNetworkCurrentlyAvailable(context: Context): Boolean {
    return runCatching {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                )
    }.getOrDefault(true)
}

@Composable
fun rememberSparkConnectivityState(): SparkConnectivityUiState {
    val context = LocalContext.current
    var isOffline by remember { mutableStateOf(!isNetworkCurrentlyAvailable(context)) }
    var wasOffline by remember { mutableStateOf(isOffline) }
    var justReconnected by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val cm = runCatching {
            context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()

        if (cm == null) {
            onDispose { }
        } else {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val hadOffline = wasOffline
                    isOffline = false
                    wasOffline = false
                    if (hadOffline) {
                        justReconnected = true
                    }
                }

                override fun onLost(network: Network) {
                    val stillOnline = isNetworkCurrentlyAvailable(context)
                    if (!stillOnline) {
                        isOffline = true
                        wasOffline = true
                        justReconnected = false
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val hasNet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    if (!hasNet) {
                        isOffline = true
                        wasOffline = true
                    } else {
                        if (wasOffline) {
                            justReconnected = true
                        }
                        isOffline = false
                        wasOffline = false
                    }
                }
            }
            val registered = runCatching {
                cm.registerDefaultNetworkCallback(callback)
                true
            }.getOrDefault(false)

            onDispose {
                if (registered) {
                    runCatching { cm.unregisterNetworkCallback(callback) }
                }
            }
        }
    }

    LaunchedEffect(justReconnected) {
        if (justReconnected) {
            delay(2800L)
            justReconnected = false
        }
    }

    return SparkConnectivityUiState(
        isOffline = isOffline,
        justReconnected = justReconnected
    )
}
