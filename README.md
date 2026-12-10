<p align="center">
  <img src="web/icons/icon-192.png" width="96" alt="LanDeck icon">
</p>

<h1 align="center">LanDeck</h1>

<p align="center">Control your Windows PC from your Android phone over the local network.<br>
A small agent in the PC's tray, a native app on the phone. No cloud, no account, no port forwarding.</p>

<p align="center">
  <img src="docs/screens/android-home.png" width="230" alt="Home">
  <img src="docs/screens/android-remote.png" width="230" alt="Remote">
  <img src="docs/screens/android-power.png" width="230" alt="Power">
</p>

---

## What it does

LanDeck 2.0 has two parts:

- **`LANDECK.exe`** on the PC. It asks for admin rights once, then starts with Windows in the tray. When no phone is
  connected it naps: under 0.1% of the CPU and around 12 MB of working memory.
- **The LanDeck app** for Android (8.0 and newer). It finds PCs on your Wi-Fi by itself, pairs once with a code the PC
  shows on its screen, and from then on reconnects on its own: after the phone sleeps, the Wi-Fi changes, the PC's IP
  changes or the PC reboots. You open the app and your PC is just there.

On the phone:

- **Home** – the PC's pulse: CPU over the last minutes, memory, graphics card, network, the window in front, the
  busiest processes and free space on every drive. Below it, your **deck** of one-tap actions.
- **Remote** – a trackpad (tap, two-finger scroll and right click, tap-and-drag), live typing or send-on-enter, special
  keys, shortcuts, F-keys and media keys. **Screen** shows the PC live; pinch to zoom, tap to click, hold for right click.
- **Media** – now playing with artwork and controls, a big volume slider, a per-app mixer and output switching.
- **Files** – every drive and the usual folders, thumbnails, search, upload from the phone, save to the phone, open on
  the PC, rename, and delete to the Recycle Bin (hold to confirm).
- **Watch movies** – videos stream from the PC. H.264/HEVC is copied, not re-encoded, so 4K and HDR stay as they are and
  seeking works; only audio the phone can't play (DTS, TrueHD) is converted. Needs ffmpeg on the PC.
- **Power** – lock, screen off/on, and hold-to-confirm sleep, restart, shut down, sign out and hibernate, plus timers.
- **Apps, processes, clipboard, actions, terminal** – start Start Menu apps or open links on the PC, end stuck
  processes, copy both ways, run your deck, and an admin PowerShell (off by default, PIN protected).
- **Clean RAM** – one tap empties working sets and the standby cache.

In the background (optional, Settings → Stay connected):

- **PC alerts** as Android notifications: a finished download, a nearly full disk, a CPU pegged for half a minute, low
  battery, or anything a script sends with `LANDECK.exe --notify "Render finished"`.
- **Media controls**: whatever plays on the PC shows up in the phone's media controls, with play/pause and skip.

From any app:

- **Share → Send to PC** – links open in the PC's browser, text lands on its clipboard, photos and files go to its
  Downloads folder (with a quiet note on the PC saying they arrived).

Laptops and other computers can still use LanDeck in a browser at `https://<pc-name>.local:8765`.

## Quick start

1. Download `LANDECK.exe` from [Releases](https://github.com/FlinnZee/landeck/releases/latest) and run it. Windows asks
   for admin rights once. A tray icon appears and LanDeck registers itself to start at sign-in.
2. Install `LanDeck.apk` from the same release on the phone (allow installs from your browser or file manager when
   Android asks).
3. Open the app. Your PC shows up in the list; tap it.
4. A box with a 6-digit code pops up on the PC. Type it in the app. Done.

Phone and PC need to be on the same network, and Windows needs that network set to **Private**
(Settings → Network & internet → your network → Network profile type). The admin page warns you if it isn't.

If the PC doesn't appear (some routers block discovery), tap **Add by IP address** and type the address shown in the
admin page.

## Security

LanDeck is remote control of an admin session, so it is careful about who gets in:

- Each PC makes its own certificate authority, limited to `.local` names and private IP ranges. The app pins that CA
  when it pairs and trusts nothing else for that PC afterwards. Both sides show a short **security code**
  (e.g. `4F2A-91C0`) you can compare.
- Pairing needs the code that appears on the PC's own screen, so only someone sitting at the PC can approve a phone.
  Five wrong guesses throw the code away; codes expire after 2 minutes.
- Requests from anything that isn't a private LAN or loopback address are refused.
- Each phone gets its own 256-bit token; only a hash is stored. Removing a phone in the admin page cuts it off at once.
- Five wrong tokens from an address in a minute block it for five minutes.
- The admin page and every security setting only work from the PC itself.
- Power, deleting files, ending processes and the terminal need a press-and-hold in the app and an explicit
  confirmation in the API. All of it lands in the audit log.
- Files are limited to the drives and folders you share, with checks against `..`, links and junctions escaping them.
- Quick actions are defined on the PC. The phone can only press them by id; programs run without a shell.

Do not port-forward LanDeck to the internet. It is built for your home network.

## Admin page

Tray → **Open admin** (or `https://localhost:8765/admin` on the PC): paired devices with last seen and revoke, a QR to
download the app, feature switches, shared folders, the action editor, terminal PIN, audit log, startup toggle,
certificate fingerprints, restart and a diagnostics export (no tokens inside).

## Command line

```
LANDECK.exe                     run the agent (tray icon)
LANDECK.exe --install           start at sign-in via Task Scheduler (elevated, no UAC prompt) + firewall rules
LANDECK.exe --uninstall         remove the startup task and firewall rules   (--purge also deletes settings)
LANDECK.exe --status            elevation, task state, port, version
LANDECK.exe --notify "text"     pop a notification up on every connected phone (--title sets the title)
```

Settings, certificates, paired devices and the audit log live in `%LOCALAPPDATA%\LanDeck`.

## Building from source

**PC agent** – needs Windows 10/11 and Python 3.12:

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

That produces `dist\LANDECK.exe` (one file, asks for admin) and `dist\LANDECK-onedir.zip` (unpacked; starts faster and
trips antivirus less often).

**Android app** – needs JDK 17+ and the Android SDK (compile SDK 37):

```powershell
cd android
.\gradlew assembleDebug        # app\build\outputs\apk\debug
.\gradlew assembleRelease      # signed when android\keystore.properties points at your keystore
```

Running the agent from source while working on it:

```powershell
python -m venv .venv
.venv\Scripts\pip install -r requirements-dev.txt
.venv\Scripts\python -m agent.main --dev       # no tray, no elevation, web files served uncached
.venv\Scripts\python -m pytest                 # tests run in dry-run mode, nothing gets shut down
```

### Project layout

```
agent/            the Windows agent (FastAPI + uvicorn)
  main.py         CLI, single instance, startup of server/tray/listeners
  server.py       HTTP + WebSocket, LAN-only guard, pairing, static files
  discovery.py    mDNS and the UDP beacon the app finds PCs with
  security.py     devices, tokens, pairing, rate limiting, audit log, signed links
  tls.py          local CA and server certificate
  admin.py        localhost-only admin API
  modules/        system, power, clipboard, files, media, inputctl, screen, processes, actions, notify, stream, terminal
android/          the Android app (Kotlin, Jetpack Compose)
  core/           pinned TLS, discovery, the self-healing link, pairing, file transfers
  ui/             theme, components and every screen
  bridge/         background connection, notifications, media controls
  share/          "Send to PC" from the share sheet
web/              the browser version for laptops: vanilla ES modules, no build step
tests/            pytest suite (dry run) and MANUAL.md checklist
tools/            icon and glyph generators, screenshot and smoke-test helpers
```

## Troubleshooting

- **The app doesn't find the PC.** Check both are on the same Wi-Fi (not a guest network that isolates devices) and
  that the network is Private in Windows. Then use **Add by IP address**. Once paired, the app remembers the PC by its
  identity, not its IP, and follows it to new addresses.
- **It found the PC but can't connect.** Windows Firewall: run `LANDECK.exe --install` once; it adds the rules for
  TCP 8765 and the discovery port.
- **Windows Defender or SmartScreen flags the exe.** A PyInstaller exe that controls the PC and asks for admin looks
  suspicious to heuristics; it's a known false-positive class and the exe isn't code-signed. Use the onedir zip or
  build it yourself.
- **Sleep doesn't work.** Some laptops only support Modern Standby; LanDeck turns the display off, which is how those
  machines go to sleep.
- **Nothing happens when I type into an admin window.** Make sure the agent runs elevated (the admin page says so).
- **Logs.** `%LOCALAPPDATA%\LanDeck\landeck.log`, or export diagnostics from the admin page.

## Known limitations

- No control at the lock screen or before you sign in to Windows, and the agent stops while the PC sleeps. After a
  reboot the app reconnects as soon as Windows has signed you in.
- Windows' own notifications (from other apps) can't be forwarded: Windows only shares them with Store apps. LanDeck
  forwards its own alerts and whatever you send with `--notify`.
- Per-app volume, now playing, GPU stats and output switching depend on what the hardware and Windows expose. GPU
  stats need an NVIDIA card (`nvidia-smi`).
- The terminal is a pipe, not a full console: interactive programs that wait for keyboard input won't work.
- UAC prompts and Ctrl+Alt+Del live on the secure desktop, which no app can control.
- Neither the exe nor the APK comes from a store, so Windows and Android both ask before running them the first time.

## Credits

Made and maintained by **TK NiRMAL**. Released under the MIT License.

The RAM cleaner frees memory through the same documented Windows kernel calls
(`NtSetSystemInformation`) that [Mem Reduct](https://github.com/henrypp/memreduct) uses; its approach was the
reference for which memory lists to purge. LanDeck calls those APIs directly and bundles no Mem Reduct code.

The Android app uses [OkHttp](https://square.github.io/okhttp/) and [AndroidX Media3](https://developer.android.com/media/media3)
(Apache 2.0) and the [Manrope](https://github.com/sharanda/manrope) typeface (SIL Open Font License 1.1).
