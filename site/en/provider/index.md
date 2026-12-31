---
description: "Complete Remnawave setup for RVC: XRAY_JSON response rule, RVC card on the subscription page (Android, Android TV, Windows), device limits, and headers."
---

# Remnawave Setup

To give RVC a full configuration from Remnawave and let users install the app and import their subscription in one tap, configure a Response Rule and add the RVC card to your subscription page. Provider name, announcements, routing, and app behavior are controlled via subscription headers.

[Open the subscription configurator](/en/provider/configurator) · [Headers reference](/en/provider/headers)

## 1. Response Rules {#response-rules}

RVC always identifies itself as `RVC/<version>` (for example, `RVC/1.3.4`). Add a rule in **Subscription → Response Rules** above the default `Fallback Base64` rule (rules are evaluated top-to-bottom until the first match):

```json
{
  "name": "RVC",
  "description": "Xray JSON for the RVC client",
  "enabled": true,
  "operator": "AND",
  "conditions": [
    { "headerName": "user-agent", "operator": "REGEX", "value": "^RVC", "caseSensitive": false }
  ],
  "responseType": "XRAY_JSON",
  "responseModifications": {
    "additionalExtendedClientsRegex": ["^RVC/"]
  }
}
```

Use `"responseType": "XRAY_BASE64"` (with `ignoreServeJsonAtBaseSubscription: true`) for a plain server list, or **`XRAY_JSON`** as shown above if you serve a template with routing, DNS, and balancers ("Auto-select").

::: tip Server descriptions
Remnawave only returns host server descriptions (`serverDescription`) to "extended clients". RVC is not in the panel's built-in list, so add it via `additionalExtendedClientsRegex`. Without this, only the protocol (`VLESS`) appears under the location name.
:::

::: warning Without the rule
If no `^RVC` rule is configured, RVC automatically probes `User-Agent: Happ/1.0/RVC` whenever a response lacks a balancer or server descriptions, switching only if it adds "Auto-select" or descriptions without losing servers. Still, an explicit `^RVC` rule is recommended so the panel responds in a single request.
:::

### XRAY_JSON template {#xray-json-template}

The template is used almost unmodified: `routing`, `dns`, balancers (`leastLoad` with `burstObservatory`, see [Xray JSON Advanced](https://docs.rw/learn/xray-json-advanced)), and `observatory` work as-is. RVC only adjusts what is needed for security:

- template SOCKS/HTTP inbounds (`10808`, `10809`) are replaced with the built-in TUN — no local ports are opened;
- `api` and `metrics` sections, plus rules referencing internal service inbounds, are removed;
- geo tags missing from the bundled databases are fetched from Loyalsoldier, and unknown tags are dropped so the core still starts.

Location names come from `remarks`, descriptions from `meta.serverDescription`, and flags from the leading emoji in `remarks`.

## 2. RVC Card on the Subscription Page {#subpage}

Guide users through three steps—installing RVC, adding the subscription, and connecting. Field names have been verified against [Remnawave 3.4.11](https://github.com/remnawave/panel/releases/tag/3.4.11) (requires a working [Remnawave subscription page](https://docs.rw/install/subscription-page/bundled/#customization)).

1. In the Remnawave panel, open **Subpage Builder** and select your page configuration (or the external squad's configuration).
2. Open **Platforms** → select **Windows**, **Android**, or **Android TV** (add the platform if needed).
3. Click **Add application**, enter `RVC` as **Application name**, optionally enable **Featured**, and select the [RVC SVG icon](#svg-icon).
4. Click **Add block** to create the three blocks below with their buttons. Keep `{{SUBSCRIPTION_LINK}}` as-is—Remnawave substitutes the user's personal URL automatically.

### RVC SVG icon {#svg-icon}

<span role="img" aria-label="RVC logo" style="display:inline-block;width:40px;height:40px;background:currentColor;mask:url('/images/rvc-remnawave.svg') center/contain no-repeat"></span>

In **SVG Library**, add an icon named `RVC` using the SVG below and select it in the app card:

<<< @/public/images/rvc-remnawave.svg{xml}

<a href="/images/rvc-remnawave.svg" download>Download SVG file</a>

### Windows {#windows}

| Block | Description | Icon & color | Button (`type` · `link`) |
| :-- | :-- | :-- | :-- |
| Install RVC | Download the ZIP for Windows 10 or 11 x64, extract the RVC folder, and launch RVC.exe. | `DownloadIcon`, `cyan` | **Download ZIP** (`external`, `ExternalLink`) → `https://github.com/makdren/RVC/releases/latest/download/RVC-windows.zip` |
| Add subscription | Click "Add subscription", allow the browser to open RVC, and confirm the import. | `CloudDownload`, `cyan` | **Add subscription** (`subscriptionLink`, `Plus`) → `rvc://add/{{SUBSCRIPTION_LINK}}` |
| Connect | Select a location and press Connect. Approve the Windows VPN prompt if shown. | `Check`, `teal` | — |

*(For **Linux** and **macOS** users, permanent direct links are available: `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.deb`, `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.tar.gz`, and `https://github.com/makdren/RVC/releases/latest/download/RVC-macos.dmg`.)*

### Android {#android}

| Block | Description | Icon & color | Button (`type` · `link`) |
| :-- | :-- | :-- | :-- |
| Install RVC | Download the APK and open it. Allow installing from your browser if prompted. | `DownloadIcon`, `cyan` | **Download APK** (`external`, `ExternalLink`) → `https://github.com/makdren/RVC/releases/latest/download/RVC-android.apk` |
| Add subscription | Tap "Add subscription". When RVC opens, verify the URL and confirm import. | `CloudDownload`, `cyan` | **Add subscription** (`subscriptionLink`, `Plus`) → `rvc://add/{{SUBSCRIPTION_LINK}}` |
| Connect | Select a location, tap Connect, and approve the system VPN prompt. | `Check`, `teal` | — |

### Android TV {#android-tv}

| Block | Description | Icon & color | Button (`type` · `link`) |
| :-- | :-- | :-- | :-- |
| Install RVC | Download the APK, copy it to your TV, and open it in a file manager. | `DownloadIcon`, `cyan` | **Download APK** (`external`, `ExternalLink`) → `https://github.com/makdren/RVC/releases/latest/download/RVC-android.apk` |
| Add subscription | Connect phone and TV to the same network. Open "From phone via QR" on the TV, scan with RVC on your phone, and send. | `CloudDownload`, `cyan` | **Transfer a subscription** (`external`, `ExternalLink`) → `https://rvcapp.com/en/guide/android-tv#transfer-a-subscription-from-your-phone` |
| Connect | Select a location with the remote, press Connect, and approve the VPN prompt. | `Check`, `teal` | — |

## 3. Device Limits, Headers & Verification {#headers}

- **Device limit:** enable **Subscription → Settings → HWID Device Limit** — RVC always sends `x-hwid` (see [How HWID is calculated](/en/provider/subscription#how-hwid-is-calculated)). Without `x-hwid`, panels with limits enabled respond with `404`.
- **Additional headers:** add the headers you need in **Subscription → Settings → Response headers** (full list in the [Headers reference](/en/provider/headers)):

```text
profile-title: base64:<base64 of "My VPN\nFast servers in Europe">
support-url: https://t.me/my_support_bot
profile-web-page-url: https://my-vpn.example
profile-logo-url: https://my-vpn.example/logo.png
announce: rwEncodeBase64:Announcement text
routing: rvc://routing/onadd/<base64 profile JSON>
```

::: tip Non-ASCII characters in HTTP headers
HTTP headers cannot contain non-ASCII characters directly. Use the `rwEncodeBase64:` prefix so Remnawave encodes it automatically (`base64:…`), or pass a pre-encoded `base64:…` value.
:::

**Verify:** save Subpage Builder and Response Rules, open a test user's subscription page, check the download and **Add subscription** button. If import fails, inspect the request with `User-Agent: RVC/<version>` under **Tools → SRH Inspector** in the panel.
