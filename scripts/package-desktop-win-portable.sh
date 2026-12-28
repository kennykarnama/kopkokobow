#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

APP_VERSION="${APP_VERSION:-1.0.0}"
CREATE_ZIP="${CREATE_ZIP:-false}"
JAR_NAME="kopkokobow-0.1.0-SNAPSHOT.jar"
ICON_PATH="packaging/icons/koperasi-dhs.ico"
BUNDLE_NAME="Koperasi-DHS-${APP_VERSION}-windows-x64"
CACHE_DIR=".cache"
JRE_ZIP="${CACHE_DIR}/temurin-jre-25-win-x64.zip"
JRE_URL="https://api.adoptium.net/v3/binary/latest/25/ga/windows/x64/jre/hotspot/normal/eclipse"
DIST_DIR="target/dist"
STAGE_DIR="target/win-portable-stage"
OUT_DIR="${DIST_DIR}/${BUNDLE_NAME}"
ZIP_PATH="${DIST_DIR}/${BUNDLE_NAME}.zip"

if [ ! -f "$ICON_PATH" ]; then
  echo "ERROR: Missing icon file at $ICON_PATH"
  exit 1
fi

echo "1/4 Building production Vaadin + Spring Boot fat JAR..."
mvn clean package -Pproduction -DskipTests -B

echo "2/4 Checking cached Eclipse Temurin 25 Windows x64 JRE..."
mkdir -p "$CACHE_DIR"
if [ ! -s "$JRE_ZIP" ]; then
  echo "    Downloading Temurin 25 Windows x64 JRE from Adoptium..."
  curl -fSL "$JRE_URL" -o "${JRE_ZIP}.tmp"
  mv "${JRE_ZIP}.tmp" "$JRE_ZIP"
else
  echo "    Using cached JRE: $JRE_ZIP"
fi

echo "3/4 Assembling portable Windows bundle at $OUT_DIR..."
rm -rf "$STAGE_DIR" "$OUT_DIR" "$ZIP_PATH"
mkdir -p "$STAGE_DIR" "$OUT_DIR/app" "$DIST_DIR"

unzip -q "$JRE_ZIP" -d "$STAGE_DIR"
JRE_JAVAW="$(find "$STAGE_DIR" -maxdepth 4 -type f -path "*/bin/javaw.exe" | head -n 1)"
if [ -z "$JRE_JAVAW" ]; then
  echo "ERROR: Could not find bin/javaw.exe inside downloaded JRE archive!"
  exit 1
fi
JRE_ROOT="$(dirname "$(dirname "$JRE_JAVAW")")"
mv "$JRE_ROOT" "$OUT_DIR/runtime"

cp "target/${JAR_NAME}" "$OUT_DIR/app/${JAR_NAME}"
cp "$ICON_PATH" "$OUT_DIR/app/koperasi-dhs.ico"

# Helper to write UTF-8 files with Windows CRLF line endings
write_crlf() {
  local dest="$1"
  python3 -c '
import sys
data = sys.stdin.read().replace("\r\n", "\n").replace("\n", "\r\n")
with open(sys.argv[1], "wb") as f:
    f.write(data.encode("utf-8"))
' "$dest"
}

write_crlf "$OUT_DIR/Koperasi DHS.vbs" <<EOF
Option Explicit
Dim fso, shell, baseDir, cmd
Set fso = CreateObject("Scripting.FileSystemObject")
Set shell = CreateObject("WScript.Shell")
baseDir = fso.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = baseDir
cmd = Chr(34) & baseDir & "\runtime\bin\javaw.exe" & Chr(34) & " -Xmx512m -Djava.awt.headless=false -jar " & Chr(34) & baseDir & "\app\\${JAR_NAME}" & Chr(34)
shell.Run cmd, 0, False
EOF

write_crlf "$OUT_DIR/Koperasi DHS (Debug).bat" <<EOF
@echo off
cd /d "%~dp0"
echo Menjalankan Koperasi Dana Hidup Sejahtera (DHS) (mode debug)...
"runtime\bin\java.exe" -Xmx512m -Djava.awt.headless=false -jar "app\\${JAR_NAME}"
echo.
echo Aplikasi berhenti.
pause
EOF

write_crlf "$OUT_DIR/Buat Shortcut Desktop.bat" <<'EOF'
@echo off
setlocal
set "APP_DIR=%~dp0"
if "%APP_DIR:~-1%"=="\" set "APP_DIR=%APP_DIR:~0,-1%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$q = [char]34; $d = $env:APP_DIR; $ws = New-Object -ComObject WScript.Shell; $targets = @([Environment]::GetFolderPath('Desktop'), (Join-Path ([Environment]::GetFolderPath('StartMenu')) 'Programs')); foreach ($t in $targets) { $lnk = $ws.CreateShortcut((Join-Path $t 'Koperasi DHS.lnk')); $lnk.TargetPath = 'wscript.exe'; $lnk.Arguments = $q + (Join-Path $d 'Koperasi DHS.vbs') + $q; $lnk.WorkingDirectory = $d; $lnk.IconLocation = (Join-Path $d 'app\koperasi-dhs.ico'); $lnk.Description = 'Koperasi Dana Hidup Sejahtera (DHS)'; $lnk.Save() }"
echo Shortcut Koperasi DHS berhasil dibuat di Desktop dan Start Menu!
pause
EOF

write_crlf "$OUT_DIR/Uninstall Koperasi DHS.bat" <<'EOF'
@echo off
setlocal
set "APP_DIR=%~dp0"
if "%APP_DIR:~-1%"=="\" set "APP_DIR=%APP_DIR:~0,-1%"

echo ==============================================================================
echo   Uninstall Koperasi Dana Hidup Sejahtera (DHS)
echo ==============================================================================
echo.
echo Folder aplikasi yang akan dihapus:
echo   "%APP_DIR%"
echo.
set "CONFIRM="
set /p "CONFIRM=Lanjutkan uninstall aplikasi ini? (Y/N) [N]: "
if /i not "%CONFIRM%"=="Y" (
    echo Uninstall dibatalkan. Tidak ada file yang dihapus.
    pause
    exit /b 0
)

echo.
echo [1/4] Menghentikan proses Koperasi DHS yang sedang berjalan...
powershell -NoProfile -ExecutionPolicy Bypass -Command "Get-CimInstance Win32_Process | Where-Object { ($_.Name -eq 'java.exe' -or $_.Name -eq 'javaw.exe') -and $_.CommandLine -like '*kopkokobow*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }"
timeout /t 1 /nobreak >nul

echo [2/4] Menghapus shortcut Desktop dan Start Menu...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$targets = @([Environment]::GetFolderPath('Desktop'), (Join-Path ([Environment]::GetFolderPath('StartMenu')) 'Programs')); foreach ($t in $targets) { $lnk = Join-Path $t 'Koperasi DHS.lnk'; if (Test-Path $lnk) { Remove-Item -LiteralPath $lnk -Force -ErrorAction SilentlyContinue } }"

echo.
echo [3/4] Data pengaturan lokal tersimpan di:
echo   "%USERPROFILE%\.kopkokobow"
echo   (Berisi URL koneksi database, pengaturan printer, ID perangkat, dan log.)
echo   Pilih N jika Anda hanya ingin upgrade/install ulang tanpa input ulang URL DB.
set "WIPE="
set /p "WIPE=Hapus juga folder pengaturan dan log lokal? (Y/N) [N]: "
if /i "%WIPE%"=="Y" (
    if exist "%USERPROFILE%\.kopkokobow" (
        rmdir /s /q "%USERPROFILE%\.kopkokobow"
        echo Folder pengaturan lokal telah dihapus.
    ) else (
        echo Folder pengaturan lokal tidak ditemukan.
    )
) else (
    echo Folder pengaturan lokal dipertahankan.
)

echo.
echo [4/4] Menghapus folder aplikasi...
echo Uninstall selesai. Jendela ini akan tertutup dan folder akan dihapus dalam 2 detik.
timeout /t 2 /nobreak >nul
cd /d "%TEMP%"
start "" /min cmd /c timeout /t 2 /nobreak ^>nul ^& rmdir /s /q "%APP_DIR%"
exit /b 0
EOF

write_crlf "$OUT_DIR/CARA-PAKAI.txt" <<'EOF'
==============================================================================
  Koperasi Dana Hidup Sejahtera (DHS) — Panduan Pemakaian di Windows 10 / 11
==============================================================================

Aplikasi ini sudah membawa Java 25 sendiri (tidak perlu install Java).

LANGKAH PEMAKAIAN:
1. Extract seluruh folder ZIP ini ke lokasi permanen, misalnya:
   C:\Aplikasi\Koperasi-DHS
   (Jangan jalankan langsung dari dalam file ZIP.)

2. Klik dua kali "Buat Shortcut Desktop.bat" (sekali saja).
   Ikon "Koperasi DHS" akan muncul di Desktop dan Start Menu.

3. Klik dua kali ikon "Koperasi DHS" untuk membuka aplikasi.
   - Pada pemakaian PERTAMA kali, jendela pengaturan akan muncul
     meminta URL koneksi database (CockroachDB / PostgreSQL).
   - Tempel URL database lalu klik "Simpan & Jalankan".
   - Pengaturan tersimpan otomatis di:
     %USERPROFILE%\.kopkokobow\config.properties
     (Cukup diisi sekali saja.)

4. CARA MEMATIKAN APLIKASI:
   - Aplikasi berjalan di latar belakang dengan ikon Koperasi DHS di
     System Tray (pojok kanan bawah dekat jam Windows).
   - Klik kanan ikon tersebut -> pilih "Keluar (Matikan Aplikasi)".

5. BANTUAN / TROUBLESHOOTING:
   - Jika aplikasi tidak terbuka, jalankan "Koperasi DHS (Debug).bat"
     untuk melihat pesan log error.
   - Jika muncul peringatan Windows SmartScreen, klik "More info" ->
     "Run anyway".

6. CARA MENGHAPUS (UNINSTALL):
   - Jalankan "Uninstall Koperasi DHS.bat" di dalam folder aplikasi.
   - Skrip akan menghentikan aplikasi, menghapus shortcut Desktop &
     Start Menu, menanyakan apakah pengaturan lokal di
     %USERPROFILE%\.kopkokobow ingin dihapus atau disimpan (default: simpan),
     lalu menghapus folder aplikasi secara otomatis.
EOF

rm -rf "$STAGE_DIR"
if [ "$CREATE_ZIP" = "true" ]; then
  echo "4/4 Creating archive $ZIP_PATH..."
  (cd "$DIST_DIR" && zip -qr "${BUNDLE_NAME}.zip" "$BUNDLE_NAME")
  echo "Done! Portable Windows package created:"
  ls -lh "$ZIP_PATH"
else
  echo "4/4 Skipping archive creation (CREATE_ZIP=$CREATE_ZIP)."
  echo "Done! Portable Windows folder ready at:"
  echo "  $OUT_DIR"
  du -sh "$OUT_DIR"
fi
