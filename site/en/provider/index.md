# Remnawave Setup

To give RVC a full configuration from Remnawave, you only need a single rule in Response Rules. Everything else—provider name, announcements, routing, and app settings—is configured via subscription headers.

[Add the RVC card to the subscription page](/en/provider/remnawave-app) · [Open the subscription configurator](/en/provider/configurator)

## Response Rules

RVC always identifies itself as `RVC/<version>` (for example, `RVC/1.0.3`). Add a rule in **Subscription → Response Rules** above the default `Fallback Base64` rule (rules are evaluated top-to-bottom until the first match):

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

Alternatively, add `^RVC` to an existing rule's regex along with `responseModifications`. With `caseSensitive: false`, the panel compares values in lowercase, so `^RVC` matches `RVC/1.0.5`.

::: tip Server descriptions
Remnawave only returns host server descriptions (`serverDescription`) to "extended clients". RVC is not in the panel's built-in list, so you need to add it via `additionalExtendedClientsRegex`, as shown above. Without this, only the protocol (`VLESS`) appears below the location name.
:::

With `XRAY_JSON`, the client receives your entire template: routing, DNS, and balancers. If a virtual host template includes a balancer (for example, `leastLoad` with `burstObservatory`, see [Xray JSON Advanced](https://docs.rw/learn/xray-json-advanced)), RVC displays it as "Auto-select".

::: warning Without the rule
If no rule for `^RVC` is configured, RVC automatically probes `User-Agent: Happ/1.0/RVC` whenever a response lacks a balancer or server descriptions, and switches to it only if doing so strictly adds "Auto-select" or descriptions without losing servers. Still, adding an explicit `^RVC` rule is recommended so the panel responds in a single request.
:::

## Device limit

Enable **Subscription → Settings → HWID Device Limit**: RVC always sends `x-hwid`, and this cannot be disabled. Without `x-hwid`, a panel with device limits enabled responds with 404. See [Subscription Request](/en/provider/subscription#how-hwid-is-calculated) for how HWID is computed.

## Additional headers

In **Subscription → Settings → Response headers**, add the headers you need from the [reference](/en/provider/headers):

```
profile-title: base64:<base64 of "My VPN\nFast servers in Europe">
support-url: https://t.me/my_support_bot
profile-web-page-url: https://my-vpn.example
profile-logo-url: https://my-vpn.example/logo.png
announce: rwEncodeBase64:Announcement text
routing: rvc://routing/onadd/<base64 profile JSON>
```

::: tip Non-ASCII characters in headers
HTTP headers cannot contain non-ASCII characters (such as Cyrillic or emoji) directly. The `rwEncodeBase64:` prefix tells Remnawave to encode the value automatically—the client receives `base64:…`. You can also pass a pre-encoded `base64:…` value, for example when you want a second line with a description in `profile-title`.
:::

## XRAY_JSON template

The template is used almost unmodified: `routing`, `dns`, balancers, and `observatory` work as-is. RVC only changes what is required for security and stability:

- template SOCKS/HTTP inbounds (`10808`, `10809`) are replaced with the built-in TUN—no local ports are opened;
- `api` and `metrics` sections, as well as rules referencing internal service inbounds, are removed;
- geo tags missing from the bundled databases are downloaded from Loyalsoldier, and unknown tags are dropped so the core still starts.

The location name is taken from `remarks`, the description from `meta.serverDescription`, and the flag from the leading emoji in `remarks`.
