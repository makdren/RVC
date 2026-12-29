# RVC for Android TV

A single universal RVC APK works on phones, Android TV, and Google TV.
On a TV, the app automatically displays a remote-friendly interface:
large buttons, clear focus highlights, and a location list. Android 8.0 or newer is required.

<div class="tv-shots">
  <figure><img src="/images/android-tv-home-1.2.4.webp" alt="RVC for Android TV home screen with focus frame on the settings button" width="1440" height="810" loading="lazy"><figcaption>Android TV interface with demo locations</figcaption></figure>
</div>

## Installation

<DownloadList abi="universal" />

1. Copy the APK to your TV, for example via a USB flash drive.
2. Open the file in your TV's file manager. If Android asks for permission to install apps from that file manager, allow it.
3. Launch RVC from the TV apps list.

## Transfer a Subscription from Phone or PC

Your phone or computer must also have **RVC** installed.
Both devices must be connected to the same local network over Wi-Fi or Ethernet. See [Local Network Transfer](/en/guide/transfer) for full protocol and encryption details.

1. On the TV, select **From phone or PC** to display the QR code and 6-digit verification code.
2. On your phone, open RVC → **Subscriptions → Send** (or **+ → Scan QR**) and scan the TV screen or select the TV from nearby devices and enter the 6-digit code. On Windows/Linux, open **Subscriptions → Send**, pick the TV from the nearby devices list, and enter the 6-digit code.
3. Select one or more subscriptions (or paste a link).
4. Tap **Send**.
5. On the TV, verify the list and confirm **Add**.

<div class="tv-shots">
  <figure><img src="/images/android-tv-pair-1.2.0.webp" alt="QR code with countdown timer and subscription transfer steps" loading="lazy"><figcaption>Example transfer screen. Open the QR code on your TV to add a subscription.</figcaption></figure>
</div>

::: tip Direct transfer
Your subscription is never uploaded to the RVC website: your phone sends it directly to the TV in encrypted form.
The QR code contains temporary session parameters and a public key, not the subscription URL.
The timer below the code shows how much time remains. Select **New QR code** to start a fresh session. Transfer stops automatically once the data is received or the window is closed.
:::

If the devices cannot find each other, verify they are on the same network and that client isolation or guest network mode is disabled on your router. Open a new code on the TV and try again.
Transfer requires a local IPv4 address; no camera is needed on the TV itself.

## Other Ways to Add

In **Add subscription**, you can enter the link with your remote's on-screen keyboard or the Google TV app keyboard on your phone. **QR from image** reads a QR code from a chosen file — for example, from a USB drive if a file manager is installed on the TV.

## Remote Control

- Arrow keys move focus; the active button is highlighted with a border.
- **OK** selects an action or location.
- **Back** closes the open dialog or settings screen.
- On first connection, confirm Android's system VPN prompt.

Subscriptions can be refreshed and deleted with the remote. Settings include theme, accent color, background color, VPN core (`Xray-core` or experimental `xray-rust`), auto-connect, and app update checks.

Main sections live in the sidebar. Connection and subscription cards sit on the right, and locations appear in a list with country flags.
A white focus border shows which element is currently selected by the remote and stays visible in both light and dark themes. A checkmark marks the server selected for connection.

On smaller screens, the connect button and subscription actions wrap below the text to leave more room for titles.

<div class="tv-shots">
  <figure><img src="/images/android-tv-focus-light.webp" alt="White focus border on the settings button in Android TV light theme" width="1440" height="810" loading="lazy"><figcaption>White focus border in light theme</figcaption></figure>
</div>

To turn on the garland and snow on the home screen, open **Settings → Appearance → New Year theme**.

<div class="tv-shots">
  <figure><img src="/images/android-tv-settings-1.2.0.webp" alt="Accent color and background settings on Android TV" loading="lazy"><figcaption>Background color and accent are configured separately</figcaption></figure>
</div>

## Block Order

Select **Block order** and move "Connection", "Subscription", and "Locations" using the up and down buttons. The new order is saved automatically, and **Reset to default** restores the original order.
