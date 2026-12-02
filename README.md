# Meiyo Companion

Android dashboard for the existing Meiyo bot in Termux. Keep the installation at **`~/meiyo`**.

```
~/meiyo/
  src/  data/  package.json  .env
  termux/
    meiyo-control-server.js
    meiyo-control-start.sh
    dashboard.html
```

Copy all three files from this repository's `termux/` directory into `~/meiyo/termux/`. Do not replace your bot's `.env` or `src/`.

Start in Termux:
```sh
cd ~/meiyo
bash termux/meiyo-control-start.sh
```
The starter checks Node.js and installs `zip` and `unzip` if missing. Open the Companion app after the bridge starts.

Features: bot controls, command registration, live-output bash console, fullscreen console, timestamped ZIP backups, and ZIP import. The console executes commands in `~/meiyo`; full TTY editors such as nano are not supported. Backups include source, config, .env and data but exclude node_modules, Git metadata and old backups. Imports require a top-level `meiyo/` folder, validate paths, create a safety backup, merge into the existing installation, and preserve the current root `.env` and `data/backups/`.

The bridge binds to localhost only. Shell access is powerful; keep the device secured.

Build: GitHub Actions → **Build Meiyo Control APK** → download `Meiyo-Control-APK`.

## Keep-alive + Shizuku (v1.1)
A second launcher icon, **Meiyo Keep-Alive**, adds 24/7 supervision for HyperOS/Android 12+:
- **Foreground service** (CPU + Wi-Fi lock; restarts after boot, update, swipe-away). Every N seconds it checks the Termux bridge (`/api/status`); if the bridge is down it starts it through Termux (`meiyo-control-start.sh`), and if the bot is stopped it calls `/api/start`. Untick "Restart Meiyo if found stopped" if you want the dashboard's Stop button to stick.
- **Shizuku tweaks** for this app, Termux, Termux:API/Boot and Shizuku (re-applied every 30 min): battery whitelist, background/wake-lock appops, standby bucket `active`, HyperOS autostart appop (best effort), phantom-process-killer limits, Android 14 app freezer off.
- Optional **extra bots** (one per line `folder|process match|start command`) supervised directly through Termux.

Setup once: install Termux + Shizuku and start Shizuku; in Termux add `allow-external-apps = true` to `~/.termux/termux.properties` (the app has a "Copy Termux setup line" button) and restart Termux; then in Meiyo Keep-Alive: Grant Shizuku → Grant Termux RUN_COMMAND → Apply tweaks → Start service.
Manual on HyperOS: lock the apps in Recents, Battery saver → No restrictions, Autostart on (the app has shortcuts).
Limits: Shizuku must be restarted after each reboot (unless rooted); a force-stop from Security "Clean up" can't be survived by any app.
