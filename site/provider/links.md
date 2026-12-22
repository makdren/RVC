# Ссылки серверов

| Схема | Формат |
| :-- | :-- |
| VLESS | `vless://uuid@host:port?type=tcp\|ws\|grpc\|xhttp\|httpupgrade\|kcp&security=none\|tls\|reality&sni=&fp=&pbk=&sid=&spx=&flow=&path=&host=&mode=&extra=&alpn=&pcs=&ech=&vcn=&pqv=&fm=#Имя` |
| VMess | `vmess://base64(JSON v2rayN)` |
| Trojan | `trojan://password@host:port?security=tls&sni=…#Имя` |
| Shadowsocks | `ss://base64(method:password)@host:port#Имя` или SIP002 целиком в base64 |
| Hysteria2 | `hysteria2://` или `hy2://password@host:443,5000-6000?sni=&obfs=salamander&obfs-password=&mport=&mportHopInt=#Имя` |
| SOCKS5 | `socks://user:pass@host:port`, `socks://base64(user:pass)@host:port`, `socks://base64(всё)` |
| HTTP-прокси | `http://user:pass@host:port` (`https://` — с TLS). Без `@` строка считается адресом подписки |
| WireGuard | `wireguard://privateKey@host:port?publickey=&address=&mtu=&reserved=1,2,3&presharedkey=#Имя` |
| AmneziaWG | `amneziawg://` или `awg://<base64url .conf>#Имя` |
| AmneziaVPN | `vpn://…` — ссылка AmneziaVPN и совместимых панелей (3x-ui): AmneziaWG, WireGuard или Xray из контейнера по умолчанию |
| Veil | `veil://host:port?…#Имя` — протокол Veil (`VWP/1`) |

**Описание сервера** под именем: `#Имя?serverDescription=<base64>` (для VMess — поле `serverDescription`, для JSON — `meta.serverDescription`).

**Метки сети в имени:** `only Wi-Fi` — сервер виден только на Wi-Fi и Ethernet, `only Mobile` — только в мобильной сети.

**Флаг в начале имени** (`🇩🇪 Германия`) показывается круглым флагом страны слева от имени. Без эмодзи страна угадывается по названию (`Germany`, `Нидерланды`).

WireGuard и Veil работают через ядро Xray (Veil — через встроенный модуль `rvcnet` на Rust на Android, Windows и Linux), поэтому для них действует маршрутизация. AmneziaWG работает на отдельном движке (`amneziawg-go` на Android и Android TV) и маршрутизацию по сайтам не поддерживает: через него идёт весь трафик, кроме исключённых приложений.
