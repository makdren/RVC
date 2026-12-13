# Limitations

- Encrypted `happ://crypt4/…` and `crypt5/…` links are not supported because the encryption key is not published. `incy://crypt1` is supported.
- sing-box and Clash/Mihomo formats are not supported — use `XRAY_BASE64` or `XRAY_JSON`.
- The `hide-settings`, `subscription-pin`, and `subscriptions-collapse` headers, custom themes, and `providerid` analytics are not implemented.
- Routing rules do not apply to AmneziaWG.
- RVC has no paid APIs or backend servers: every provider feature is immediately available to any subscription via standard headers.
