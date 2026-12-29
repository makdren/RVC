# Getting Started

RVC runs on Android 8.0 and newer. The app does not use Google services, so it also works on phones without them.

## Installation

Download the build for your phone — **arm64** fits most devices:

<DownloadList />

On first installation, Android may ask you to allow installing apps from your browser or file manager. For [updating from inside RVC](/en/guide/updates), that permission is granted separately to RVC itself.

## Adding a Subscription

Your provider gives you a subscription link in your account dashboard, on the subscription page, or in a Telegram bot.

- **From clipboard.** Copy the link and tap **From clipboard** on the home screen.
- **Button on the subscription page.** The add button on the subscription page opens RVC directly; the app asks whether to add the subscription.
- **Manually.** Tap **+** in the header → **Enter link**. You can paste one or more server links (`vless://…`, `hy2://…`, `veil://…`), a WireGuard / AmneziaWG configuration, or JSON with [compatible sing-box servers](/en/provider/subscription#body-formats).
- **Share.** You can share text containing a link to RVC from any app.
- **QR code.** Tap **+** → **Scan QR** to open the camera, or **QR from image** to read a code from a file. Check the recognized link and tap **Add**.
- **From another RVC device.** In **Subscriptions**, use **Receive** and **Send** to transfer one or multiple subscriptions directly over your local network between Android, Android TV, Windows, Linux, macOS, and iOS — via QR code, automatic device discovery with a 6-digit PIN, or a copyable transfer code (see [Local Network Transfer](/en/guide/transfer)).

For TVs, there is a dedicated [Android TV interface](/en/guide/android-tv) that lets you transfer subscriptions from your phone or PC.

Once added, a provider card appears on the home screen with remaining traffic, expiration date, last update timestamp, and quick links. The round button next to the announcement refreshes that subscription; if there is no announcement, the button is in the card header.

## Connecting

Tap the large button at the top of the screen. On first connection, Android will prompt you to create a VPN connection — tap **OK**. Below the button, you will see the **Connected** status, session duration, speed, and the **Check** button, which measures internet latency through the tunnel. A successful connection is confirmed with a light vibration.

Below the status, you always see which server the button will connect to: flag, name, and ping. Tap that row to scroll the list to the selected location.

All locations are listed directly on the home screen, with the active one marked by a checkmark. Tap another location — if VPN is connected, it switches immediately. The magnifying glass button opens search, and **Ping** next to the heading tests all servers (swipe right on a row to ping a single server — see [Locations & Ping](/en/guide/locations)).

::: tip Another VPN
Android only allows one active VPN at a time. If another app's VPN is running, RVC warns you on the home screen: connecting RVC will disconnect that VPN.
:::

## Home Screen

You can reorder sections in **Settings → Home screen blocks**:
hold the `≡` handle and drag a block, or use the up and down buttons.
The order is saved automatically.

<div class="shots">
  <figure><img src="/images/android-home-dark-1.2.4.webp" alt="RVC home screen in dark theme showing connection stats" width="720" height="1680" loading="lazy"><figcaption>Dark theme</figcaption></figure>
  <figure><img src="/images/android-home-light-1.2.4.webp" alt="RVC home screen in light theme with a selected location" width="640" height="1440" loading="lazy"><figcaption>Light theme</figcaption></figure>
</div>

RVC interface with demo locations.

- **Pinned header:** the logo, whitelist badge, and action buttons stay within reach while the list scrolls underneath.
- **Whitelist badge ("без БС" / "БС")** next to the logo — [whitelist detector indicator](/en/guide/locations#whitelist).
- **Bell** — provider messages (push notifications).
- **Pull down** to refresh subscriptions.
- **Tap the provider card** to open the subscriptions list: refresh, rename, copy link, or delete. Deleting the subscription currently used by the VPN disconnects the tunnel.

## Settings

Under **Appearance & device**, the theme switches between light and dark mode. **Background color** changes the screen backdrop, while **Accent color** changes buttons and highlights. The background transitions smoothly when connecting and disconnecting; a solid background only shifts its tint.

In the same section, you can disable **Interactive Liquid Glass** (moving highlights when tilting the phone) or enable **New Year theme** with a garland and snow on the home screen. System battery saver and Android's **Remove animations** setting pause decorative effects.

| Section | What's inside |
| :-- | :-- |
| Connection | Routing, split tunneling, VPN core selection (`Xray-core` or experimental `xray-rust`), kill switch, system "Always-on VPN", auto-connect on launch and after reboot |
| Network | Bypass local network, IPv6, traffic analysis (sniffing), TLS fragmentation, MTU, hide VPN icon |
| Subscriptions & ping | Auto-update, update and ping on launch, [ping type](/en/guide/locations#ping-types), sorting |
| Notifications | Provider push messages, subscription expiration reminders |
| Appearance & device | Theme, accent color, background color, Interactive Liquid Glass, New Year theme, home screen block order, HWID (tap to copy), "About" |

Providers can preconfigure some of these settings using [subscription headers](/en/provider/headers#app-behavior).

## VPN with Screen Off

Ten seconds after the screen turns off, RVC checks whether data is flowing. When idle, the check interval increases to 15 minutes. The tunnel stays open for notifications and background downloads. When a mobile hotspot is active, RVC keeps checking the connection at its normal interval.

If RVC is minimized and the VPN notification is disabled in Android settings, the app reads traffic counters alongside the connection check. When you return to the home screen, live speed updates resume.

## VPN Commands from Other Apps

To execute `rvc://connect`, `rvc://disconnect`, and `rvc://toggle` links without opening the RVC window, enable **Settings → Connection → VPN commands without confirmation**. On the very first connection, Android may still prompt for system VPN permission. This toggle allows other apps to change VPN state, so only enable it if you use these links for automation.

## Quick Access: Tile, Widget & Shortcuts {#quick-access}

You can connect without opening the app:

- **Quick Settings tile.** Pull down the notification shade, tap **Edit** (pencil icon), and drag **RVC** into the active area. Tapping toggles VPN, the subtitle shows the current server, and **long-pressing opens the app**.
- **Widget.** Long-press the home screen → **Widgets** → **RVC** for one-tap connection and status.
- **App shortcuts.** Long-press the RVC icon for **Connect** and **Disconnect** shortcuts you can pin to your home screen.
- **Always-on VPN.** **Settings → Connection → Always-on VPN** opens Android's system VPN settings so you can enable **Always-on VPN** and **Block connections without VPN** to keep traffic inside the tunnel across reboots.
