# Locations, Ping & Whitelist Detector

<div class="shots">
  <figure><img src="/images/locations.jpg" alt="Locations"><figcaption>Locations with ping</figcaption></figure>
</div>

## Location List

Subscription servers are shown with circular country flags. The flag is read from the leading emoji (`🇩🇪 Germany`), or from the country name (`Germany`, `Netherlands`) when no emoji is present. Servers without a recognized country display a globe icon.

**Auto-select** (lightning bolt) is a load-balanced server from the provider's `XRAY_JSON` template: the core automatically picks the fastest server in the pool and switches if one stops responding. For Auto-select to arrive intact, Remnawave providers are recommended to add [one Response Rule](/en/provider/#response-rules) (if absent, RVC also automatically probes `Happ/1.0/RVC`).

Below the name, you see the provider's description or the protocol and transport (`VLESS · xhttp`). Servers tagged `only Wi-Fi` appear only on Wi-Fi; `only Mobile` servers appear only on mobile data.

## Ping

The **Ping** button tests all servers. A green number shows latency in milliseconds; "no response" (`нет`) means the server did not reply.

On Android, swipe right on a server row until the **Ping** hint highlights, then release. On Windows and Linux, click the ping value or ping icon on the right side of a row (or pick **Ping** from the context menu) without changing the active server.

### Ping Types

Configure this in **Settings → Ping type** (a provider can also set a default via the `ping-type` header).

| Type | What it measures | When to choose |
| :-- | :-- | :-- |
| Via proxy (GET) | Full `generate_204` request through the server | Default: confirms the server actually passes traffic |
| Via proxy (HEAD) | Same check using a HEAD request | Slightly less traffic |
| TCP | Time to establish a TCP connection to the server | Quick reachability check |
| ICMP | Classic ping | Only if your network allows ICMP |

::: warning ICMP is often blocked
Many Wi-Fi routers and carriers drop ICMP completely, causing every server to show no response. RVC detects this and suggests switching to TCP or "Via proxy".
:::

If another app's VPN is active, TCP and ICMP go through its tunnel and report its local latency (often 1 ms). In that case, RVC automatically measures through the core.

## Whitelist Detector ("БС") {#whitelist}

**БС** stands for *белые списки* ("whitelists"), a mode where an ISP or mobile carrier restricts internet access to a set of allowed sites. On Android phones, RVC displays the network probe result next to the logo.

| Badge | What the probe found |
| :-- | :-- |
| **без БС** (no WL) | Both international probes downloaded data quickly. |
| **БС** (WL) | The Russian control probe loaded quickly, while both international probes were noticeably slower or stalled. |
| **нет сети** (no network) | No network connection available. |
| **БС ?** | Probes returned inconclusive results, or Android did not grant access to the physical network while VPN was active. |
| **БС…** | Check is in progress. |

Tap the badge to re-run the check. If **БС** appears, try a location designated by your provider for whitelist networks (often labeled "LTE" or "БС").

**How it works:** over the physical network outside the VPN, RVC compares parallel downloads from Yandex and Gosuslugi against files on Google and CYBERSHOKE (up to 64 KiB each, 4-second timeout). If all endpoints are slow or only one international probe stalls, the result remains inconclusive.
