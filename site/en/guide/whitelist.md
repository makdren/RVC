# Whitelist Detector ("БС")

**БС** stands for *белые списки* ("whitelists"). In this mode, a mobile carrier or ISP restricts internet access so that only specific approved sites remain reachable. On Android phones, RVC displays the network probe result next to the logo.

| Badge | What the probe found |
| :-- | :-- |
| **без БС** (no WL) | Both international probes downloaded data quickly. |
| **БС** (WL) | The Russian control probe loaded quickly, while both international probes were noticeably slower or stalled. |
| **нет сети** (no network) | No network connection available. |
| **БС ?** | Probes returned inconclusive results, or Android did not grant access to the physical network while VPN was active. |
| **БС…** | Check is in progress. |

Tap the badge to re-run the check. If **БС** appears, try a location that your provider designates for whitelist networks — it is often labeled "LTE" or "БС".

## How the Check Works

Over the same physical network outside the VPN, RVC compares downloads from Yandex and Gosuslugi against files on Google and CYBERSHOKE. Requests run in parallel, reading up to 64 KiB from each endpoint and measuring throughput after the first bytes arrive. The check can finish early; the overall timeout is 4 seconds.

If all endpoints are slow, or one international file downloads quickly while the other stalls, the result remains inconclusive. The badge reflects the probe result for the current connection.
