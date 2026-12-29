# Local Network Subscription Transfer

RVC lets you transfer one or more subscriptions (or any custom link) directly from one device to another over your local network — with no cloud servers, accounts, or third-party messengers. It works on the same Wi-Fi or Ethernet network across **Android, Android TV, Windows, Linux, macOS, and iOS**.

## What Can Be Transferred & Limits

- **Open subscriptions and server links** (`https://…`, `vless://…`, `awg://…`, `veil://…`, etc.) — sent as a bundle of up to 25 items (up to 64 KiB).
- **Custom link** — in the Send dialog you can switch to manual entry and send any link even if no open subscriptions are saved on the device.
- **Hidden subscriptions (`hide-url` / `incy://crypt1`)** — excluded from the Send list and never offered for transfer so the hidden origin URL cannot leave the device.

## Three Ways to Transfer

1. **Automatic LAN discovery + 6-digit PIN** (ideal for PC, laptop, or TV without a camera):
   - On the receiving device, open **Subscriptions → Receive** (on Android TV: **From phone or PC**).
   - On the sending device, open **Subscriptions → Send** — nearby RVC devices appear automatically with their name, platform, and local IP.
   - Select the target device, enter the 6-digit code shown on the receiver, and click **Send**.
2. **QR code** (ideal from phone to TV, PC, or another phone):
   - On the sending device, choose **Scan QR** (or **QR from image** / **QR from file**) and scan the code on the receiver's screen.
   - Transfer starts immediately using the session parameters encoded in the QR code.
3. **Copyable transfer code** (`rvc://tvpair/…`):
   - On the receiving device, click **Copy**, send the string to your other device, and paste it via **Paste code from clipboard** in the Send dialog.

After receiving the payload, the receiver displays the sender name and asks for explicit confirmation before importing the subscription.

## How It Works Under the Hood

### 1. Ephemeral Local Session & Discovery

- Opening **Receive** selects a local IPv4 address on a physical interface (`192.168.0.0/16`, `10.0.0.0/8`, `172.16.0.0/12`), ignoring virtual/tunnel adapters (`utun`, `wintun`, `tun`, `docker`, `tailscale`, `wireguard`, etc.).
- RVC binds a temporary local HTTP server on a random free port, generates an **ECDH P-256** key pair, a random 32-byte session `token`, and a random 6-digit PIN.
- The session expires after **5 minutes** and closes immediately as soon as data is received, **New code** is clicked, or the dialog is closed.
- Automatic LAN discovery uses a UDP beacon on port **`47621`**: the sender broadcasts `{"rvcDiscover":1}`, and active receivers reply with their card (`id`, `name`, `platform`, `host`, `port`, `key`). Only site-local IPv4 replies matching the UDP packet's source IP are accepted.

### 2. 6-Digit PIN Verification (PIN Never Sent Over the Network)

When pairing with the 6-digit code, the PIN itself is never transmitted:

1. Both sides derive `pinKey` using **PBKDF2-HMAC-SHA256** (32,768 iterations, salt = receiver's P-256 public key).
2. The sender generates a random `nonce` and computes `HMAC-SHA256(pinKey, "RVC-PIN-S-v1|<nonce>|<receiverPubKey>")`, posting it to `POST /verify`.
3. The receiver verifies the proof; after **5 wrong attempts** the session locks out (`HTTP 429`) and requires generating a **New code**.
4. On success, the receiver returns a mutual proof `RVC-PIN-R-v1` (authenticating the receiver) and the one-time session `token` encrypted with **AES-256-GCM** using `pinKey`.

### 3. Payload Encryption & Delivery

1. The sender builds `rvc-transfer:v1:<JSON>` (version, sender name, item list) and encrypts it with an ephemeral **ECDH P-256** key:
   - computes the `ECDH` shared secret,
   - derives a 256-bit key via **HKDF-SHA256** (`salt = token`, `info = "RVC TV subscription v1"`),
   - encrypts the payload with **AES-256-GCM** using a random 12-byte IV and `AAD = token`.
2. The packet is sent to `POST /pair/<token>`. The receiver accepts connections from local IPv4 addresses only, enforces request size (64 KiB payload cap) and read timeouts, authenticates, and decrypts the bundle.

## Troubleshooting

| Issue | What to Check |
| :-- | :-- |
| Guest Wi-Fi / AP isolation enabled | Disable client/AP isolation in router settings; both devices must be on the same subnet (`192.168.x.x` or `10.x.x.x`). |
| Different subnets or mobile data | Connect both devices to the same local Wi-Fi or Ethernet network. |
| VPN active during transfer | Enable **Bypass LAN** in RVC settings or temporarily disconnect VPN while transferring. |
| Windows / macOS firewall | Allow local incoming connections for RVC, or scan the **QR code** directly (QR already carries the IP and port, bypassing UDP broadcast discovery). |
| 5-minute session expired | Click **New code** on the receiving device. |
