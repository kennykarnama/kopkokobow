# Koperasi Dana Hidup Sejahtera (DHS) — `kopkokobow`

Desktop-first cooperative management and double-entry accounting system for **Koperasi Dana Hidup Sejahtera (DHS)**, structured with Domain-Driven Design (DDD).

**Tech stack:** Java 25 · Spring Boot 4.2.1 · Vaadin 25.4.0 (Aura theme) · CockroachDB / PostgreSQL · Flyway 12.11.0 · Apache POI 5.5.1

---

## Windows Download (Portable — No Java Install Required)

Pre-built, self-contained Windows x64 bundle (includes Eclipse Temurin JRE 25, ~111 MB):

- **Currently uploaded archive on GCS:** [Koperasi-DS-1.0.0-windows-x64.zip](https://storage.googleapis.com/kennyf/Koperasi-DS-1.0.0-windows-x64.zip) *(previous brand build; rebuild outputs `target/dist/Koperasi-DHS-1.0.0-windows-x64.zip`)*

### Quick Setup on Windows 10 / 11
1. Extract the downloaded ZIP to a permanent folder (for example, `C:\Aplikasi\Koperasi-DHS`).
2. Double-click **`Buat Shortcut Desktop.bat`** once to pin **Koperasi DHS** to your Desktop and Start Menu.
3. Double-click **`Koperasi DHS`** to launch. On first run, paste your PostgreSQL / CockroachDB `JDBC_DATABASE_URL` into the setup dialog and click **Simpan & Jalankan** — it is saved automatically to `%USERPROFILE%\.kopkokobow\config.properties`.

> To close the app cleanly, right-click the Koperasi DHS icon in the Windows System Tray and choose **Keluar (Matikan Aplikasi)**.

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

- **Portable Windows x64 `.zip` (built on macOS):** `./scripts/package-desktop-win-portable.sh`
- **Native Windows `.exe` / `.msi` installer (built on Windows with JDK 25 + WiX):** `.\scripts\package-desktop-win.ps1`
- **macOS `.dmg` installer (built on macOS with JDK 25):** `./scripts/package-desktop-mac.sh`
