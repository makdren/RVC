# Limitations

- Encrypted `happ://crypt4/…` and `crypt5/…` links are not supported because the encryption key is not published. `incy://crypt1` is supported.
- Clash/Mihomo YAML format is not supported. Compatible servers from sing-box JSON are imported, while full routing, DNS, and balancers require `XRAY_JSON`.
- The `hide-settings`, `subscription-pin`, and `subscriptions-collapse` headers, custom themes, and `providerid` analytics are not implemented.
- AmneziaWG is available on Android and Android TV only; domain-based routing does not apply to it.
- RVC has no paid APIs or backend servers: every provider feature is immediately available to any subscription via standard headers.
