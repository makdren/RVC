# RVC for Windows

Desktop version with the same subscription, routing, and security model as Android, built for mouse and keyboard: sidebar navigation, system tray icon with quick connect menu, keyboard shortcuts, and launch at Windows startup.

<p><img src="/images/windows-home.jpg" alt="RVC for Windows main window" style="border-radius:12px"></p>

## Installation {#install}

RVC for Windows is portable: no installer is required.

1. Download `RVC-windows.zip` from the [home page](/en/#windows) or from [windows-v… releases](https://github.com/makdren/RVC/releases?q=windows&expanded=true). Requires 64-bit Windows 10 or 11.
2. Extract the archive into its own folder, such as `C:\RVC`. Inside you will find the `RVC` folder.
3. Run `RVC\RVC.exe`. The first launch of the portable copy runs with standard privileges. Windows prompts for administrator rights when connecting in TUN VPN mode. The archive checksum is published on the release page.

Settings and subscriptions are normally stored in the `data` folder next to `RVC.exe`. If the adjacent `data` folder is locked by another program or write-protected, RVC creates a separate profile under `%LOCALAPPDATA%\RVC\Portable`. Your profile data is preserved across updates.

Create a Desktop or Start Menu shortcut manually: right-click `RVC.exe` → **Show more options** → **Create shortcut**.

::: tip Folder for RVC
In VPN mode, the core runs with administrator privileges. It is best to keep RVC in a folder that regular programs cannot write to — such as `C:\RVC` — rather than in Downloads or on the Desktop.
:::

## Subscription and Connection {#connect}

Copy a subscription link and press **Ctrl+V** inside the RVC window — or paste it on the **Subscriptions** page. `happ://`, `incy://`, and `rvc://` links opened from a browser also launch RVC.

You can import server links (including `veil://`), compatible sing-box servers, and Base64-encoded JSON subscriptions. See [supported formats](/en/provider/subscription#body-formats). The provider card and **Subscriptions** page show the last update date and time.

If a subscription was sent as an image, click **QR code from image** on the **Subscriptions** page, choose the file, and confirm import.

Click the large button or press **Ctrl+Enter** to connect. Select a location with a single click on the **Locations** page or in the scrollable **Quick select** panel (in subscription order); double-click or press **Enter** to connect immediately. If the tunnel is already active, switching locations reconnects it.

The speedometer icon in **Quick select** pings all locations. To ping a single server, click its ping value or the ping icon on the right side of its row (or pick **Ping** from the context menu).

<p><img src="/images/windows-locations.jpg" alt="Locations and ping" style="border-radius:12px"></p>

## Modes: VPN and Proxy {#modes}

| | VPN (TUN) | Proxy |
|---|---|---|
| What goes through the server | PC traffic according to routing rules and exclusions | Apps configured to use the proxy |
| Administrator rights | Required | Not required |
| Local ports | None | `127.0.0.1:10808` (SOCKS5), `127.0.0.1:10809` (HTTP) |
| Windows system proxy | — | Optional, uses the HTTP port; previous settings are restored on disconnect |

In VPN mode, RVC creates the "RVC" network adapter (`wintun`), manages routes into it, and enables Windows Filtering Platform (WFP) rules: DNS goes only through the tunnel, and unrouted IPv6 traffic is blocked. After Windows wakes from sleep, the tunnel automatically reconnects. See [Routing & Proxy Mode](/en/guide/routing#proxy) for details on proxy settings.

If RVC is running without administrator rights, connecting in VPN mode offers to restart elevated (UAC prompt) or switch to proxy mode.

Under **Settings → Connection → VPN core**, you can switch from standard `Xray-core` to lightweight `xray-rust`. If a server uses unsupported options or per-app process rules are enabled, RVC automatically uses `Xray-core`.

## VPN Commands from Other Apps {#vpn-links}

`rvc://connect`, `rvc://disconnect`, and `rvc://toggle` links control the connection. By default, RVC asks you to confirm incoming commands. If you use these links for automation, enable **Settings → Startup & tray → VPN commands without confirmation**. Commands will run in the background; when connecting in TUN mode, Windows will prompt for administrator rights if needed.

## Apps in Tunnel {#process-exclusions}

In VPN mode, open **Settings → Connection → Apps in tunnel → Configure** and choose a mode:

- **All apps.** Standard VPN routing rules apply.
- **Exclude selected.** Selected apps connect directly.
- **Only selected.** VPN rules apply only to apps in the list; all other connections go direct.

In the **Running** tab, find a process by name or file path and click **+**. Multiple processes of the same EXE are grouped together. You can add a closed program by process name or via **Choose EXE…**. Review and remove entries in the **Selected** tab.

Save your settings and reconnect the VPN. Exclusion and inclusion lists are stored separately. DNS is handled by the VPN resolver. If an app spawns separate network helper processes, add them to the list as well.

## System Tray {#tray}

Closing the window hides RVC to the notification area instead of exiting; the VPN keeps running. A dot on the tray icon shows status: green — connected, purple — connecting, red — error.

<p><img src="/images/windows-tray.jpg" alt="System tray menu" width="300" style="border-radius:12px"></p>

- **Left-click** the icon — compact menu with connection status and duration, Connect/Disconnect button, locations with ping, Open, Refresh, and Quit.
- **Double-click** — opens the main window directly without showing the menu.
- **Right-click** — scrollable list of all available hosts grouped by subscription, with ping.
- **Win+B**, arrow keys to the icon, and **Enter** — opens the same menu from the keyboard.

Windows 11 hides new tray icons behind the `^` overflow arrow by default. To keep RVC visible, drag its icon onto the taskbar or enable it in **Settings → Personalization → Taskbar → Other system tray icons**.

## Keyboard Shortcuts {#hotkeys}

| Shortcut | Action |
|---|---|
| **Ctrl+Alt+V** | Connect or disconnect VPN from any app, even when the window is hidden |
| Ctrl+Enter | Connect / disconnect |
| Ctrl+1…4, Ctrl+, | Home, Locations, Subscriptions, Routing, Settings |
| Ctrl+F | Search locations; `↑` `↓` and Enter to select and connect |
| Ctrl+P | Ping all locations |
| F5 | Refresh subscriptions |
| Ctrl+V | Add a subscription or server from clipboard |
| Esc | Hide window to tray |
| Ctrl+Q | Quit RVC |

The global **Ctrl+Alt+V** shortcut can be disabled in Settings if another app uses it.

## Start with Windows {#autostart}

**Settings → Startup & tray**:

- **Start with Windows** — launches RVC straight into the system tray on sign-in.
- **Start without UAC prompt** — creates a Task Scheduler entry named "RVC Elevated" with highest privileges. Creating the task requires a one-time UAC confirmation. The task is bound to the specific `RVC.exe` path and only runs at sign-in when **Start with Windows** is enabled. If you move the portable folder, open RVC from its new path and re-enable the option.
- **Connect on startup** — brings up the tunnel immediately with the last used location.

<p><img src="/images/windows-settings.jpg" alt="Settings" style="border-radius:12px"></p>

## Appearance

In **Appearance**, choose a theme and accent color. The accent menu displays color swatches with a checkmark beside the active color. You can also enable **New Year theme** with a garland and snow on the home screen.

## Updates {#updates}

RVC checks for updates on launch, when restored from the tray, and every 12 hours (see [Updates & App Stores](/en/guide/updates#windows) for checksum details). Click the top banner to download and install the update while keeping your profile. Manual checks and the auto-check toggle are in **Settings → Updates**.

If installation fails, the reason is saved to `updates/install-error.txt` inside your profile folder and RVC restores the previous copy. For manual updates, quit RVC (`Ctrl+Q`), extract the new ZIP, and copy your `data` folder if needed.

## Where Data Is Stored {#data}

The portable build stores its profile in `data` next to `RVC.exe`, or in a dedicated folder under `%LOCALAPPDATA%\RVC\Portable`. Installer builds use `%LOCALAPPDATA%\RVC`. The profile contains:

- `state.bin` — subscriptions, server keys, and settings. Encrypted with Windows DPAPI using your Windows account key: it cannot be read on another computer or under another user account, even if the entire folder is copied.
- `geo` — geo databases for routing profiles.
- `updates` — downloaded update archive; deleted after installation.

The device identifier used for provider device limits (HWID) is a hash of your Windows installation ID and PC model. You can view it in **Settings → About** and on the **Subscriptions** page.

## Uninstalling {#uninstall}

Disable **Start without UAC prompt** and **Start with Windows** in RVC settings if you enabled them — this removes the Task Scheduler entry and startup registration. Then quit RVC (`Ctrl+Q` or **Quit** in the tray) and delete its folder (and profile folder if you want to remove subscriptions).

*(If you still have the legacy 1.0.0 installer build, move any unrelated files out of its folder before uninstalling via **Settings → Apps**.)*

## Supported Protocols & AmneziaWG {#awg}

RVC for Windows supports all Xray protocols (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, SOCKS, WireGuard), Veil (`veil://`), and **AmneziaWG** (`awg://`, `amneziawg://`, `.conf`, Amnezia containers) via the embedded `amneziawg-go 3.1` netstack. On desktop, AmneziaWG works in both VPN (TUN) and Proxy modes with domain routing and per-app rules.

To move subscriptions from your phone or another computer on the same Wi-Fi/LAN, use [Local Network Transfer](/en/guide/transfer).
