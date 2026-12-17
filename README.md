# دیدار (Didar): voice and video calls for Android

An Android app for voice and video calls over the internet, with a fully Persian (RTL) interface. Install it, type your name, and you're in. The calls are built to keep working on very weak connections at either end. The signaling backend runs on **Vercel**.

> **به فارسی:** برنامه را نصب کنید، نام خود را وارد کنید و وارد شوید. فهرست افراد آنلاین را می‌بینید و با یک لمس تماس صوتی یا تصویری می‌گیرید. تماس‌ها حتی با اینترنت بسیار ضعیف کار می‌کنند: اگر سرعت خیلی پایین بیاید، اول کیفیت تصویر کم می‌شود و در صورت لزوم تصویر موقتاً قطع می‌شود تا صدا قطع نشود.

## Features (modelled on WhatsApp calling)

| | |
|---|---|
| Sign-in | Name only. No phone number, password or account. |
| Calls | 1:1 voice and video calls, plus group calls of up to 4 people. You can add people during a call. |
| Incoming call | Full-screen ring, also on the lock screen. Answer or decline from the notification. Ringtone and vibration. |
| Outgoing call | "در حال تماس…" changes to "در حال زنگ خوردن…" once the other phone rings. Ring-back tone. Shows "busy", "no answer" and "unavailable", with a **call again** button. |
| In call | Mute, camera on/off, switch front/back camera, speaker / earpiece / Bluetooth / headset, call timer, and "reconnecting…". |
| Video | Full-screen remote video. Your own preview is a small window you can drag and tap to swap. Picture-in-picture when you leave the app. Controls auto-hide. |
| Voice → video | Tap the camera in a voice call. The other person is asked "switch to video call?" and can accept or decline. |
| Status | Shows when the other side is muted or has the camera off, and a "poor connection" indicator. |
| Call history | Outgoing, incoming, missed and declined calls, with Persian (Jalali) dates. Tap to call back. |
| Privacy | WebRTC media is end-to-end encrypted (DTLS-SRTP). The server only relays call setup messages. |
| Proximity | The screen turns off when you hold the phone to your ear. |

## How it handles very bad internet

- **Opus audio** with in-band FEC (rebuilds lost packets), DTX (sends nothing during silence), mono, 40 ms packets (60 ms in data-saver mode) to cut header overhead, and send-side bandwidth estimation so the bitrate can drop to about 6 kbps. Audio has priority over video on a congested link.
- **Adaptive video.** Every 2 seconds each call checks the estimated bandwidth, packet loss and round-trip time. Video then steps down from 640×480 at 24 fps to 160×120 at 10 fps. Below that, video pauses ("تصویر موقتاً متوقف شد") so the voice keeps going, and it is probed again every 15 s. VP8 is preferred because its software encoder works on every phone at tiny bitrates.
- **Data-saver mode** (in Settings). Caps video at 320×240 at 15 fps, audio at 12–16 kbps, and uses longer packets.
- **Fast recovery.** ICE restarts automatically after network changes (Wi-Fi ↔ mobile data); whichever side notices the drop triggers it (the answering side asks the caller to restart). A dropped peer gets 60 s to reconnect (a restart offer still in flight is never replaced by a new one, so restarts complete even when signaling is slow), and a call is never dropped while that peer's media is still arriving. The connect timeout restarts on every bit of signaling progress, so slow links are not cut off while the call is still being set up.
- **Signaling that survives a flaky network.** Short HTTPS long-polls (no WebSocket to drop). Messages are batched and retried. The server keeps each message until the phone acknowledges it, so a lost response is simply delivered again.
- **Small download.** Per-CPU APKs: about 13 MB for arm64 and 8 MB for 32-bit ARM.

## Repository layout

```
api/  lib/  public/  vercel.json   → signaling server (Vercel serverless functions, no dependencies)
test/                              → backend tests (node --test), including a run against a real Redis
tools/dev-server.js                → runs the api/ functions locally (no Vercel needed)
tools/e2e/                         → a scripted call peer (headless Chromium) for end-to-end tests against the real app
android/                           → the Android app (Kotlin, Jetpack Compose, WebRTC)
```

## 1. Deploy the backend to Vercel

1. Import this repository in Vercel (**Add New → Project**). No build settings are needed.
2. Add storage: in the project open **Storage → Marketplace → Upstash for Redis** and connect it. This sets `KV_REST_API_URL` and `KV_REST_API_TOKEN`. Without it the server falls back to in-memory storage, which does **not** work reliably on Vercel.
3. Recommended: add a **TURN server**. Without one, some calls can't connect, especially on mobile networks with carrier-grade NAT or firewalls that only allow port 443. Set one of these in **Settings → Environment Variables**:
   - Cloudflare Realtime TURN: `CF_TURN_KEY_ID`, `CF_TURN_API_TOKEN`
   - Metered.ca: `METERED_DOMAIN`, `METERED_API_KEY`
   - Any TURN server (for example coturn): `TURN_URLS` (comma-separated, such as `turn:turn.example.com:3478,turns:turn.example.com:443?transport=tcp`), `TURN_USERNAME`, `TURN_CREDENTIAL`
   - Optional: `STUN_URLS` replaces the default public STUN servers.
4. Redeploy, then open `https://<your-app>.vercel.app/api/health`. It should report `"storage":"redis"`.

### API

All endpoints except `health` take `POST` with JSON and require `{id, secret}`. The phone generates both on first launch.

| Endpoint | Body | Purpose |
|---|---|---|
| `/api/register` | `name` | Create or rename the user. Returns ICE servers. |
| `/api/poll` | `wait`, `fast`, `ack` | Long-poll the inbox. `ack` = highest `seq` processed. Also marks you online. |
| `/api/send` | `to`, `messages[]` | Relay call messages (invite, offer, answer, ice, …). |
| `/api/users` | — | People online in the last 75 s. |
| `/api/ice` | — | Fresh STUN/TURN credentials. |
| `/api/offline` | — | Go offline. |
| `/api/health` | `GET` | Status. |

## 2. Build or download the app

**Easiest.** Every push to `main` runs GitHub Actions, which builds the APKs and publishes them under **Releases**. Before that, set the repository variable `DIDAR_SERVER_URL` to your Vercel URL (**Settings → Secrets and variables → Actions → Variables**) so the app connects to your server out of the box. Then install `app-arm64-v8a-release.apk`, or `app-universal-release.apk` if that one doesn't install.

To make updates install over the previous version, add a fixed signing key as secrets: `DIDAR_KEYSTORE_BASE64`, `DIDAR_KEYSTORE_PASSWORD`, `DIDAR_KEY_ALIAS`, `DIDAR_KEY_PASSWORD`.

**Locally** (needs the Android SDK and JDK 17+):

```bash
cd android && ./gradlew assembleRelease -PserverUrl=https://<your-app>.vercel.app
```

APKs are written to `android/app/build/outputs/apk/release/`. You can also change the server address in the app under **تنظیمات → نشانی سرور**.

### Receiving calls in the background

The app doesn't depend on Google push services, which are unavailable to many users. Instead, a small "آمادهٔ دریافت تماس" notification keeps the connection open. For reliable ringing while the app is closed, use the button on the home screen to exempt it from battery optimization. On Android 14+ it also asks for permission to show full-screen call alerts.

## Tests

```bash
npm test                                   # backend: logic, HTTP wrapper, real Redis via an Upstash-compatible shim
cd android && ./gradlew testDebugUnitTest  # SDP tuning (including a real Chromium offer), quality controller, Jalali dates, screenshots
```

The screenshot test writes PNGs of the main screens to `android/app/build/screenshots/`.

### End-to-end test with an emulator

```bash
LOG=1 node tools/dev-server.js 3000                                   # local signaling server
cd android && ./gradlew assembleDebug -PserverUrl=http://10.0.2.2:3000 # app pointed at it
node tools/e2e/peer.mjs http://localhost:3000 TestPeer answer          # scripted peer
```

The peer reads commands on stdin: `users`, `call <name> [video]`, `stats`, `hangup`, `quit`. In `answer` mode it picks up calls from the app by itself. Network conditions can be varied with `adb emu network speed edge` / `gsm` and `adb emu network delay edge`.

## License notes

The Vazirmatn font is bundled under the SIL Open Font License (`android/app/VAZIRMATN-OFL.txt`).
