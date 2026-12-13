---
description: Add RVC to the Remnawave subscription page. Ready-made blocks for Windows, Android, and Android TV, direct download links, and the response rule.
---

# Add RVC to the Subscription Page

In Remnawave, you can guide users through three steps—installing RVC, adding the subscription, and connecting. On Windows and Android, the add button opens RVC directly with the user's personal link. On Android TV, users can transfer the subscription from their phone.

Field names have been verified against [Remnawave 3.4.11](https://github.com/remnawave/panel/releases/tag/3.4.11). These steps require a working [Remnawave subscription page](https://docs.rw/install/subscription-page/bundled/#customization).

## Open page settings

1. In the Remnawave panel, open **Subpage Builder** and select the configuration shown to your users. If an external squad uses a separate page configuration, open that one.
2. Open **Platforms** and select **Windows**, **Android**, or **Android TV**. Add the platform if it does not exist yet.
3. Click **Add application**. Enter `RVC` in the **Application name** field. If the RVC card already exists, open it for editing.
4. Optionally enable **Featured**. Add the [RVC icon](#svg-icon) and select it in the **SVG icon** field. For blocks and buttons, choose the icons listed below or the closest equivalents in your library.
5. Inside the app card, click **Add block** to create three blocks in the order below. In each block with an action, click **Add button** and fill in its fields. Fill in titles, descriptions, and button labels for all enabled languages. Short English copy is also provided below.

## RVC SVG icon {#svg-icon}

<span role="img" aria-label="RVC logo" style="display:inline-block;width:40px;height:40px;background:currentColor;mask:url('/images/rvc-remnawave.svg') center/contain no-repeat"></span>

In Subpage Builder, open **SVG Library**, add an icon named `RVC` or open an existing one. Paste the code below into the **SVG code** field, select `RVC` in the application card, and save the configuration.

<<< @/public/images/rvc-remnawave.svg{xml}

<a href="/images/rvc-remnawave.svg" download>Download SVG file</a>

## Windows {#windows}

| Block | Description to paste | SVG icon and color |
| :-- | :-- | :-- |
| Install the app | Download the ZIP for Windows 10 or 11 x64, extract the entire RVC folder, and launch RVC.exe once. | `DownloadIcon`, `cyan` |
| Add the subscription | Click "Add subscription", allow your browser to open RVC, and confirm the import. | `CloudDownload`, `cyan` |
| Connect and use | Select a location and click the connect button. If Windows asks for VPN permission, approve it. | `Check`, `teal` |

In the first block, add a **Download ZIP** button of type `external` with the `ExternalLink` icon. Set the **Link** field to the permanent URL of the portable archive:

```text
https://github.com/makdren/RVC/releases/latest/download/RVC-windows.zip
```

In the second block, add an **Add subscription** button of type `subscriptionLink` with the `Plus` icon. Paste this template as-is:

```text
rvc://add/{{SUBSCRIPTION_LINK}}
```

Leave the third block without buttons. The first launch of `RVC.exe` registers `rvc://` links for the current Windows user. If the browser does not open RVC, launch the app, copy the link from the subscription page, and add it manually under **Subscriptions**.

## Android {#android}

| Block | Description to paste | SVG icon and color |
| :-- | :-- | :-- |
| Install the app | Download the APK and open it. If Android asks for permission to install from this source, allow it. | `DownloadIcon`, `cyan` |
| Add the subscription | Tap "Add subscription". When RVC opens, verify the URL and confirm the import. | `CloudDownload`, `cyan` |
| Connect and use | Select a location, tap the connect button, and approve the system VPN prompt on first connection. | `Check`, `teal` |

In the first block, add a **Download APK** button of type `external` with the `ExternalLink` icon:

```text
https://github.com/makdren/RVC/releases/latest/download/RVC-android.apk
```

In the second block, add the same `subscriptionLink` button with `rvc://add/{{SUBSCRIPTION_LINK}}` as in the Windows card. Leave the third block without buttons.

## Android TV {#android-tv}

| Block | Description to paste | SVG icon and color |
| :-- | :-- | :-- |
| Install the app | Download the APK, transfer it to your TV, and open it in a file manager. | `DownloadIcon`, `cyan` |
| Add the subscription | Connect your phone and TV to the same network. On the TV, open "From phone via QR". On your phone, scan the code in RVC, send the subscription, and confirm the import on the TV. | `CloudDownload`, `cyan` |
| Connect and use | Select a location with the remote and press the connect button. Approve the system VPN prompt on first connection. | `Check`, `teal` |

In the first block, use the same **Download APK** button pointing to the universal APK as in the Android card. In the second block, add a **Transfer a subscription** button of type `external` with the `ExternalLink` icon. Leave the third block without buttons.

```text
https://rvc.rowny.shop/guide/android-tv#добавить-подписку-с-телефона
```

::: tip Compact English copy
**Install RVC** — Download the app for this device and open RVC. On Windows, extract the ZIP first.

**Add the subscription** — Open the link in RVC and confirm the import. On Android TV, use the QR code in RVC to transfer the subscription from your phone.

**Connect** — Select a location, press Connect and approve the VPN prompt on first connection.
:::

## Configure the response for RVC

Adding the card only updates the user-facing page. The subscription format served to RVC is configured separately. In **Subscription → Response Rules**, add the object below to the `rules` array of your active config. Place it above your fallback or block rules, leaving the `BROWSER` rule intact.

```json
{
  "name": "RVC",
  "description": "Server links for RVC on Android, Android TV, and Windows",
  "enabled": true,
  "operator": "AND",
  "conditions": [
    { "headerName": "user-agent", "operator": "REGEX", "value": "^RVC/", "caseSensitive": false }
  ],
  "responseType": "XRAY_BASE64",
  "responseModifications": {
    "ignoreServeJsonAtBaseSubscription": true
  }
}
```

Use `XRAY_BASE64` for a plain server list. If you serve a full Xray template with custom routing and balancers, use the [XRAY_JSON option](/en/provider/#response-rules) instead. Pick one format for RVC, since Remnawave applies the first matching rule. See the [Response Rules reference](https://docs.rw/learn-en/routing-rules/).

## Save changes and verify

1. Save the blocks, the application card, and the Subpage Builder configuration itself. Then save Response Rules if you edited them.
2. Open a test user's subscription link in a browser and select the target platform. Verify that the APK or ZIP downloads properly.
3. On Windows, extract and launch RVC first. On Windows and Android, click **Add subscription** from that page, confirm the import, and refresh the subscription in RVC. On TV, follow the phone transfer steps.
4. Confirm that locations appear and connecting works. If the page opens RVC but import fails, check **Tools → SRH Inspector** in the panel. Find the request with `User-Agent: RVC/<version>` and check which rule matched. To test device limits, trigger the request from RVC so HWID headers are sent.

Leave `{{SUBSCRIPTION_LINK}}` as-is in the editor. Remnawave substitutes the user's personal subscription URL when the page loads. Use a test user for screenshots and examples.
