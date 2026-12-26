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

## 3. Windows — Option A: Portable `.zip` (Pre-built Download or Build on macOS)
**Currently uploaded GCS archive (previous brand build):**
- https://storage.googleapis.com/kennyf/Koperasi-DS-1.0.0-windows-x64.zip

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

## 6. Optional GCP Secret Manager
GCP Secret Manager offers an **Always Free** tier covering 6 active secret versions/month and 10,000 access operations/month (\$0/month for Koperasi DHS scale). You can fetch `JDBC_DATABASE_URL` via `gcloud secrets versions access latest --secret=kopds-jdbc-url` in a launcher script before starting the app.
