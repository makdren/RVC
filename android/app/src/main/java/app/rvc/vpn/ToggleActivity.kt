package app.rvc.vpn

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import app.rvc.App
import app.rvc.MainActivity
import app.rvc.core.DeepLink
import app.rvc.core.model.ProxyNode

/**
 * Невидимая Activity для виджета и ярлыков: переключает VPN без открытия интерфейса.
 * Нужна, потому что системное разрешение VPN можно запросить только из Activity.
 */
open class ToggleActivity : ComponentActivity() {
    companion object {
        const val ACTION_CONNECT = "app.rvc.action.CONNECT"
        const val ACTION_DISCONNECT = "app.rvc.action.DISCONNECT"
        private const val CONSENT_NODE = "vpn.consent.node"
        private const val CONSENT_SOURCE = "vpn.consent.source"
    }

    private var pendingNode: ProxyNode? = null
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) pendingNode?.let { RvcVpnService.start(this, it) }
        finish()
    }

    protected open fun command(): DeepLink? = when (intent.action) {
        ACTION_CONNECT -> DeepLink.Connect
        ACTION_DISCONNECT -> DeepLink.Disconnect
        else -> DeepLink.Toggle
    }

    protected open fun targetNode(): ProxyNode? = App.store.selected.value

    protected open fun onMissingNode() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            val id = savedInstanceState.getString(CONSENT_NODE)
            val source = savedInstanceState.getString(CONSENT_SOURCE)
            pendingNode = source?.let { key -> App.store.nodes.value[key]?.firstOrNull { it.id == id } }
                ?: App.store.selected.value?.takeIf { it.id == id && it.sourceId == source }
            if (pendingNode == null) finish()
            return
        }
        val state = VpnBus.state.value
        val running = state is VpnState.Connected || state is VpnState.Connecting
        val request = command()
        val wantOn = when (request) {
            DeepLink.Connect -> true
            DeepLink.Disconnect -> false
            DeepLink.Toggle -> !running && !(state is VpnState.Failed && App.store.settings.value.killSwitch)
            else -> return finish()
        }
        if (wantOn && !running) {
            val node = targetNode()
            if (node == null) {
                onMissingNode()
            } else {
                val permission = RvcVpnService.prepare(this)
                if (permission != null) {
                    pendingNode = node
                    consent.launch(permission)
                    return
                }
                RvcVpnService.start(this, node)
            }
        } else if (!wantOn && state != VpnState.Idle) {
            RvcVpnService.stop(this)
        }
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingNode?.let { node ->
            outState.putString(CONSENT_NODE, node.id)
            outState.putString(CONSENT_SOURCE, node.sourceId)
        }
    }
}
