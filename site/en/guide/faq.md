# FAQ

## All servers show no ping response

You likely have the **ICMP** ping type selected, and your network blocks ICMP — many Wi-Fi routers and carriers do. Switch to **TCP** or **Via proxy** in settings. If servers still do not respond, check your internet connection and subscription status.

## Ping shows 1–2 ms for all servers

Another app's VPN is active, so its local tunnel is replying on behalf of the servers. RVC detects this and measures through the core, but if you see these numbers, disconnect the other VPN.

## "Auto-select" is a regular server instead of a load balancer

Your provider is serving the subscription to RVC as base64 instead of `XRAY_JSON`. Ask your provider to add a Remnawave Response Rule for `RVC` returning `XRAY_JSON` — see [Remnawave Setup](/en/provider/#response-rules).

## "Device limit reached"

Your provider limits how many devices can use one subscription. Remove an old device in your provider's dashboard or bot. You can find this device's identifier in **Settings → HWID**.

## The badge shows "БС" (whitelist), even though websites open

None of the Google endpoints responded while Yandex did. Tap the badge to run the check again. See [Whitelist Detector](/en/guide/whitelist) for details.

## My banking app does not work with VPN enabled

In **Settings → Apps**, choose **Selected — bypass VPN** and check the banking app. It will connect directly over your regular network.

## Can I hide that a VPN is enabled?

Partially. Apps excluded from the tunnel do not see VPN on their active network. However, Android exposes the VPN network interface itself to all apps — this is a system limitation. See [Security](/en/dev/security#what-cannot-be-hidden-on-the-client) for details.

## My phone turns off the VPN in the background

Some Android skins (MIUI/HyperOS, OriginOS, EMUI) kill background apps aggressively to save battery. Allow unrestricted background usage for RVC in battery settings and lock the app in the recent apps list.

## Where are the logs?

In release builds, core logging is intentionally disabled because logs would record visited websites and server addresses.
