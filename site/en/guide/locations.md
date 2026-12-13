# Locations & Ping

<div class="shots">
  <figure><img src="/images/locations.jpg" alt="Locations"><figcaption>Locations with ping</figcaption></figure>
</div>

## Location List

Subscription servers are shown with circular country flags. The flag is read from the leading emoji (`🇩🇪 Germany`), or from the country name (`Germany`, `Netherlands`) when no emoji is present. Servers without a recognized country display a globe icon.

**Auto-select** (lightning bolt) is a load-balanced server from the provider's `XRAY_JSON` template: the core automatically picks the fastest server in the pool and switches if one stops responding. For Auto-select to arrive intact, Remnawave providers need [one Response Rule](/en/provider/#response-rules).

Below the name, you see the provider's description or the protocol and transport (`VLESS · xhttp`). Servers tagged `only Wi-Fi` appear only on Wi-Fi; `only Mobile` servers appear only on mobile data.

## Ping

The **Ping** button tests all servers. A green number shows latency in milliseconds; "no response" (`нет`) means the server did not reply.

On Android, swipe right on a server row until the **Ping** hint highlights, then release. The result appears directly on that row.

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

## Failover Switching

With **Switch on failure** enabled, RVC checks the tunnel once a minute while the app is open (and less often in the background). If the server stops responding, VPN switches to the lowest-ping server in the same subscription.
