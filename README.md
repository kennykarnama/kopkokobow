# Koperasi Dana Hidup Sejahtera (DHS) — `kopkokobow`

Desktop-first cooperative management and double-entry accounting system for **Koperasi Dana Hidup Sejahtera (DHS)**, structured with Domain-Driven Design (DDD).

**Tech stack:** Java 25 · Spring Boot 4.2.1 · Vaadin 25.4.0 (Aura theme) · CockroachDB / PostgreSQL · Flyway 12.11.0 · Apache POI 5.5.1

---

## Desktop Download (v1.13.0 — No Java Install Required)

Pre-built, self-contained Electron desktop builds with bundled **Eclipse Temurin JRE 25** (hosted on Google Cloud Storage):

| Platform | Variant | Download | Notes |
|---|---|---|---|
| **Windows x64** | **Installer (Recommended)** | [Koperasi DHS Setup 1.13.0.exe](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS%20Setup%201.13.0.exe) | 213 MiB · Desktop/Start Menu shortcuts · supports auto-updates |
| **Windows x64** | Portable | [Koperasi DHS 1.13.0.exe](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS%201.13.0.exe) | 190 MiB · Standalone, no install required (manual updates) |
| **macOS Apple Silicon** | `arm64` DMG | [Koperasi DHS-1.13.0-arm64.dmg](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS-1.13.0-arm64.dmg) | 244 MiB · M1/M2/M3/M4 Macs |
| **macOS Intel** | `x64` DMG | [Koperasi DHS-1.13.0-x64.dmg](https://storage.googleapis.com/kennyf/koperasi-dhs/releases/Koperasi%20DHS-1.13.0-x64.dmg) | 234 MiB · Intel Macs |

### Quick Setup
1. Download the build for your OS above (ignore `.blockmap` and `latest*.yml` — those are for the built-in auto-updater).
2. **Windows:** Run `Koperasi DHS Setup 1.13.0.exe`. If Windows SmartScreen warns on first launch (unsigned build), click **More info → Run anyway**.
3. **macOS:** Open the `.dmg` and drag **Koperasi DHS** to **Applications**.
4. On first run, paste your PostgreSQL / CockroachDB `JDBC_DATABASE_URL` into the setup dialog and click **Simpan & Jalankan** — it is saved automatically to `%USERPROFILE%\.kopkokobow\config.properties` (Windows) or `~/.kopkokobow/config.properties` (macOS/Linux).

> To close the app cleanly, right-click the Koperasi DHS icon in the System Tray and choose **Keluar (Matikan Aplikasi)** (or `Cmd+Q` on macOS).

---

## Core Modules

- **Anggota:** Member registration, lookup (by name, exact `No. Urut`, or exact `No. Anggota`), pagination, and savings/loan summaries.
- **Loket Harian & Rapel:** Single-member daily payment window supporting multi-month (`rapel`) payments with live receipt preview.
- **Pinjaman & Asuransi:** Loan origination with configurable deductions — Simpanan Wajib Khusus (`SWK`), editable loan protection insurance (`Asuransi Perlindungan Pinjaman`), and tenor-based administration fee (`tenor ÷ 10`).
- **Modal Komparador:** Third-party capital lender & tranche tracking, monthly batch payment checklist, per-tranche schedule detail modal, and reversal journal support.
- **Mutasi Bank BRI & Pengeluaran:** Bank transfer tracking, operational/general expenses (`BO & BU`), tax (`PPh`), approval workflow (`KETUA` / `BENDAHARA`), and 7 SHU reserve fund balances.
- **Laporan & SHU RAT:** `PHU & Neraca` (with account ledger drill-down), `Tabelaris Kas Masuk/Keluar`, `Nominatif Simpanan (1771-V)`, `Nominatif Utang`, `Kontrol Iuran 12 Bln`, Excel (`.xlsx`) exports, non-cash `SHU RAT` capitalization, and fiscal-year roll-forward.

---

## Local Development

### Run Automated Tests
Tests run against an isolated in-memory H2 database in PostgreSQL compatibility mode:
```bash
mvn clean test -B
```

### Run Locally Against CockroachDB / PostgreSQL
No database credentials are stored in this repository. Provide your connection URL via `JDBC_DATABASE_URL` or `~/.kopkokobow/config.properties`:
```bash
export JDBC_DATABASE_URL="jdbc:postgresql://<host>:26257/kopdsdev?sslmode=verify-full&user=<user>&password=<password>"
mvn spring-boot:run
```

For headless / server-style local runs without opening a desktop window or tray icon:
```bash
mvn spring-boot:run -Dspring-boot.run.arguments="--kopkokobow.desktop.auto-open=false"
```

---

## Local Desktop Packaging

All installers are built locally using the scripts under `scripts/` (see [README-DESKTOP.md](README-DESKTOP.md) for details):

### Electron Desktop Builds (Primary)
- **Windows x64 (NSIS installer + portable):** `./scripts/package-desktop-electron-win.sh`
- **macOS (`arm64` + `x64` `.dmg` & `.zip`):** `./scripts/package-desktop-electron-mac.sh`
- **Publish release artifacts to GCS:** `DRY_RUN=true GCP_PROJECT=kennyx-500614 ./scripts/publish-electron-gcs.sh`

### Legacy `jpackage` Builds
- **Portable Windows x64 `.zip` (built on macOS):** `./scripts/package-desktop-win-portable.sh`
- **Native Windows `.exe` / `.msi` installer (built on Windows with JDK 25 + WiX):** `.\scripts\package-desktop-win.ps1`
- **macOS `.dmg` installer (built on macOS with JDK 25):** `./scripts/package-desktop-mac.sh`
