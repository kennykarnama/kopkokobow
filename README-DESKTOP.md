# Koperasi Dana Hidup Sejahtera (DHS) — Desktop Distribution Guide

## 1. Database Configuration (First-Run Dialog — No Hardcoded Secrets)
`kopkokobow` reads the CockroachDB / PostgreSQL connection URL in this order:
1. Environment variable `JDBC_DATABASE_URL`
2. Local user config file: `~/.kopkokobow/config.properties` (`%USERPROFILE%\.kopkokobow\config.properties` on Windows)

On a **new desktop PC** without either configured yet, launching the desktop app opens a one-time **Pengaturan Awal Database** dialog where you paste the JDBC URL and click **Simpan & Jalankan**. It saves automatically to `config.properties` and won't ask again.

Example `config.properties`:
```properties
jdbc.url=jdbc:postgresql://<host>:26257/kopdsdev?sslmode=verify-full&user=<user>&password=<password>
```
> **Security tip:** On macOS/Linux, permissions are automatically restricted to `600`. Do **not** commit credentials to Git.

## 2. Desktop Runtime Features
- **Single-Instance Guard:** Double-clicking the icon while Koperasi DHS is already running on port `18080` reopens the app window instead of crashing with a port conflict.
- **System Tray Icon:** The Koperasi DHS emblem appears in the Windows taskbar tray (or OS tray) with **Buka Koperasi DHS** and **Keluar (Matikan Aplikasi)** so users can shut down cleanly without Task Manager.
- **Dedicated App Window:** Launches Microsoft Edge / Google Chrome directly in `--app=` mode without a black console window.

## 3. Windows — Option A: Portable `.zip` (Legacy `jpackage` Build on macOS)
> **Looking for the latest pre-built download?** Use the **v1.10.0 Electron** installers on GCS in [Section 6](#6-electron-desktop-app-current-distribution) below.

Because Java's `jpackage` only builds native installers for the host OS, use this script on your Mac to produce a self-contained Windows x64 bundle (includes Eclipse Temurin JRE 25 — end users do **not** need Java installed):
```bash
chmod +x scripts/package-desktop-win-portable.sh
./scripts/package-desktop-win-portable.sh
```
Output: `target/dist/Koperasi-DHS-1.0.0-windows-x64.zip`

On the Windows PC:
1. Extract the ZIP to a permanent folder (e.g. `C:\Aplikasi\Koperasi-DHS`).
2. Double-click **`Buat Shortcut Desktop.bat`** once to pin **Koperasi DHS** (with the Koperasi DHS emblem) to Desktop & Start Menu.
3. Double-click **Koperasi DHS** to run (use `Koperasi DHS (Debug).bat` if troubleshooting).

## 4. Windows — Option B: Native `.exe` Setup Wizard (Build on Windows)
Run on a Windows 10/11 PC with **JDK 25** (including `jpackage`), **Maven**, and **WiX Toolset 3.11+** (or WiX 4/5):
```powershell
.\scripts\package-desktop-win.ps1
# Optional flags:
.\scripts\package-desktop-win.ps1 -AppVersion "1.0.0" -Type exe
.\scripts\package-desktop-win.ps1 -AppVersion "1.0.0" -Type msi
```
Output: `target\dist\Koperasi DHS-1.0.0.exe` (with Desktop shortcut, Start Menu group, per-user install, and directory chooser).

> **Windows SmartScreen Note:** Without a paid EV code-signing certificate, Windows Defender SmartScreen displays *"Windows protected your PC"* on unsigned `.exe`/`.msi` installers (click **More info → Run anyway**). The portable `.zip` launcher avoids installer UAC prompts.

## 5. macOS Desktop App (`.dmg`)
Requires **JDK 25** (with `jpackage`) and Maven on macOS:
```bash
chmod +x scripts/package-desktop-mac.sh
./scripts/package-desktop-mac.sh
```
Output: `target/dist/Koperasi DHS-1.0.0.dmg` (with `packaging/icons/koperasi-dhs.icns`).

## 6. Electron Desktop App (Current Distribution)

### Latest Pre-Built Downloads (`v1.10.0` on GCS)
- **Windows x64 Installer (Recommended — auto-updates):** [Koperasi DHS Setup 1.10.0.exe](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS%20Setup%201.10.0.exe)
- **Windows x64 Portable (No install):** [Koperasi DHS 1.10.0.exe](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS%201.10.0.exe)
- **macOS Apple Silicon (`arm64` DMG):** [Koperasi DHS-1.10.0-arm64.dmg](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS-1.10.0-arm64.dmg)
- **macOS Intel (`x64` DMG):** [Koperasi DHS-1.10.0-x64.dmg](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS-1.10.0-x64.dmg)

An isolated Electron shell lives under `desktop/` and spawns the Spring Boot + Vaadin backend headless on `127.0.0.1`:
- **Minimize to System Tray:** Clicking the window close button (`X`) hides the window to the System Tray while keeping the backend running. Use the tray menu **Keluar (Matikan Aplikasi)** (or `Cmd+Q` on macOS) to shut down cleanly.
- **First-Run DB Setup:** Reuses `~/.kopkokobow/config.properties` (and `JDBC_DATABASE_URL`) with a native Chromium setup dialog compatible with `DatabaseConfig.java`.

Development run (requires an already-built JAR or running dev server):
```bash
npm --prefix desktop install
npm --prefix desktop run dev
# Or connect directly to an already-running dev server:
KOPDS_DEV_URL=http://127.0.0.1:18080 npm --prefix desktop run dev
```

Windows Electron installer build (NSIS + portable):
```bash
chmod +x scripts/package-desktop-electron-win.sh
./scripts/package-desktop-electron-win.sh
```

macOS Electron installer build (`.dmg` + `.app`, auto-detects Apple Silicon / Intel):
```bash
chmod +x scripts/package-desktop-electron-mac.sh
./scripts/package-desktop-electron-mac.sh
# Optional when target/kopkokobow-0.1.0-SNAPSHOT.jar is already built:
SKIP_MVN_BUILD=true ./scripts/package-desktop-electron-mac.sh
```
Output: `desktop/dist/`

### Serverless Auto-Updates via Google Cloud Storage (GCS)
Packaged builds check `https://storage.googleapis.com/kennyf/koperasi-dhs/releases` using `electron-builder`'s generic static-storage provider:
- **Windows NSIS (`Setup.exe`):** Uses `electron-updater` with `latest.yml` + `.blockmap` for differential downloads and SHA-512 verification; stops the Java backend cleanly before installing.
- **Windows Portable & unsigned macOS:** Reads `latest.yml` / `latest-mac.yml` (`js-yaml` + `semver`) and opens the direct GCS download URL from the **Tentang Koperasi DHS** window.

Local release workflow (using `release-it` + `@release-it/conventional-changelog` + `gcloud storage cp`):
```bash
# 1. Preview version bump & generated release notes (no changes made)
npm --prefix desktop run release:dry

# 2. Cut version bump, update CHANGELOG.md, commit & tag locally
npm --prefix desktop run release

# 3. Build installers + latest.yml / latest-mac.yml / .blockmap
./scripts/package-desktop-electron-win.sh
./scripts/package-desktop-electron-mac.sh

# 4. Preview & upload to gs://kennyf/koperasi-dhs/releases/
DRY_RUN=true GCP_PROJECT=kennyx-500614 ./scripts/publish-electron-gcs.sh
GCP_PROJECT=kennyx-500614 ./scripts/publish-electron-gcs.sh
```
By default, `publish-electron-gcs.sh` sets `PUBLIC_READ=true` (`--predefined-acl=publicRead`) so uploaded release objects in fine-grained ACL buckets like `gs://kennyf` are publicly readable without exposing other bucket contents (set `PUBLIC_READ=false` for uniform bucket-level access buckets).
For local update testing against a mock HTTP server, pass `KOPDS_UPDATE_URL=http://127.0.0.1:<port>`.

### DevTools Lockdown & About Window
- **DevTools** are completely disabled in packaged builds (`webPreferences.devTools = false`, shortcuts `F12` / `Cmd+Option+I/J/C` / `Ctrl+Shift+I/J/C` blocked, menu item removed, right-click Inspect Element suppressed). They are enabled only in local dev runs with `KOPDS_DEV_MODE=1` (`npm --prefix desktop run dev`).
- **Tentang Koperasi DHS** (App menu / **Bantuan** / System Tray) displays app & backend versions, Electron/Chromium/Node/OS versions, masked DB URL, **Salin Info Sistem**, and **Periksa Pembaruan**.

## 7. Optional GCP Secret Manager
GCP Secret Manager offers an **Always Free** tier covering 6 active secret versions/month and 10,000 access operations/month (\$0/month for Koperasi DHS scale). You can fetch `JDBC_DATABASE_URL` via `gcloud secrets versions access latest --secret=kopds-jdbc-url` in a launcher script before starting the app.
