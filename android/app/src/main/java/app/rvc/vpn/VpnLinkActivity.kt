package app.rvc.vpn

import android.content.Intent
import android.widget.Toast
import app.rvc.App
import app.rvc.MainActivity
import app.rvc.core.DeepLink
import app.rvc.core.DeepLinks

/** Routes rvc:// commands before the main task is brought to the foreground. */
class VpnLinkActivity : ToggleActivity() {
    override fun command(): DeepLink? {
        val data = intent.data ?: return null
        if (intent.action != Intent.ACTION_VIEW || data.scheme != "rvc") return null
        val link = DeepLinks.parse(data.toString())
        if (App.store.settings.value.vpnLinksWithoutConfirmation &&
            (link == DeepLink.Connect || link == DeepLink.Disconnect || link == DeepLink.Toggle)
        ) return link

        startActivity(Intent(Intent.ACTION_VIEW, data, this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        return null
    }

    override fun targetNode() = super.targetNode() ?: App.store.bestNode()

    override fun onMissingNode() {
        Toast.makeText(this, "Сначала добавьте подписку или сервер в RVC", Toast.LENGTH_SHORT).show()
    }
}
