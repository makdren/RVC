package app.rvc.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TetheringInterface
import android.net.TetheringManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll

// On older Android versions the platform sends these protected broadcasts instead of exposing a public callback.
private const val WIFI_AP_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
private const val TETHER_CHANGED = "android.net.conn.TETHER_STATE_CHANGED"
private const val WIFI_AP_ENABLING = 12
private const val WIFI_AP_ENABLED = 13

internal fun hotspotActive(context: Context): Flow<Boolean> {
    val wifi = observeSharingBroadcast(context, WIFI_AP_CHANGED) { intent ->
        when (intent.getIntExtra("wifi_state", -1)) {
            WIFI_AP_ENABLING, WIFI_AP_ENABLED -> true
            else -> false
        }
    }
    val legacy = observeSharingBroadcast(context, TETHER_CHANGED) { intent ->
        !intent.getStringArrayListExtra("tetherArray").isNullOrEmpty()
    }
    val tethered = if (Build.VERSION.SDK_INT >= 36) publicTetheringState(context).catch { error ->
        if (error is IllegalStateException || error is SecurityException) emitAll(legacy)
        else throw error
    } else legacy
    return combine(wifi, tethered) { ap, tether -> ap || tether }.distinctUntilChanged()
}

private fun observeSharingBroadcast(context: Context, action: String, read: (Intent) -> Boolean) = callbackFlow {
    trySend(false)
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == action) trySend(read(intent))
        }
    }
    // AOSP protects both actions. The network stack may run in a different privileged UID.
    ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_EXPORTED)
    awaitClose { context.unregisterReceiver(receiver) }
}

@RequiresApi(36)
private fun publicTetheringState(context: Context) = callbackFlow {
    val manager = context.getSystemService(TetheringManager::class.java)
        ?: error("Tethering service unavailable")
    val callback = object : TetheringManager.TetheringEventCallback {
        override fun onTetheredInterfacesChanged(interfaces: MutableSet<TetheringInterface>) {
            trySend(interfaces.isNotEmpty())
        }
    }
    manager.registerTetheringEventCallback(ContextCompat.getMainExecutor(context), callback)
    awaitClose { manager.unregisterTetheringEventCallback(callback) }
}
