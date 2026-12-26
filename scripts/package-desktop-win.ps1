param(
    [string]$AppVersion = "1.0.0",
    [ValidateSet("exe", "msi")]
    [string]$Type = "exe"
)

$ErrorActionPreference = "Stop"

# Move to repo root
Set-Location (Split-Path -Parent $PSScriptRoot)

function Require-Command([string]$Name, [string]$Hint) {
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) {
        Write-Error "Command '$Name' not found. $Hint"
        exit 1
    }
}

Require-Command "mvn" "Install Apache Maven and add it to PATH."
Require-Command "jpackage" "Install Eclipse Temurin JDK 25 (with jpackage) and add it to PATH."

$hasWix = (Get-Command "wix" -ErrorAction SilentlyContinue) -or (Get-Command "candle.exe" -ErrorAction SilentlyContinue)
if (-not $hasWix) {
    Write-Error "WiX Toolset not found on PATH. Install WiX 3.11+ (e.g. 'winget install WiXToolset.WiXToolset' or WiX 4/5 via 'dotnet tool install --global wix') and restart PowerShell."
    exit 1
}

$JarName = "kopkokobow-0.1.0-SNAPSHOT.jar"
$IconPath = "packaging\icons\koperasi-dhs.ico"
$StageDir = "target\jpackage-input"
$DistDir = "target\dist"

if (-not (Test-Path $IconPath)) {
    Write-Error "Icon file not found: $IconPath"
    exit 1
}

Write-Host "1/3 Building production Vaadin + Spring Boot fat JAR..." -ForegroundColor Cyan
& mvn clean package -Pproduction -DskipTests -B
if ($LASTEXITCODE -ne 0) {
    throw "Maven production build failed with exit code $LASTEXITCODE"
}

Write-Host "2/3 Staging JAR for jpackage..." -ForegroundColor Cyan
if (Test-Path $StageDir) { Remove-Item -Recurse -Force $StageDir }
if (Test-Path $DistDir)  { Remove-Item -Recurse -Force $DistDir }
New-Item -ItemType Directory -Force -Path $StageDir, $DistDir | Out-Null
Copy-Item "target\$JarName" "$StageDir\$JarName"

Write-Host "3/3 Building native Windows .$Type installer with jpackage..." -ForegroundColor Cyan
& jpackage `
    --type $Type `
    --name "Koperasi DHS" `
    --app-version $AppVersion `
    --vendor "Koperasi Dana Hidup Sejahtera" `
    --icon $IconPath `
    --input $StageDir `
    --main-jar $JarName `
    --main-class "org.springframework.boot.loader.launch.JarLauncher" `
    --java-options "-Xmx512m" `
    --java-options "-Djava.awt.headless=false" `
    --win-shortcut `
    --win-menu `
    --win-menu-group "Koperasi DHS" `
    --win-dir-chooser `
    --win-per-user-install `
    --dest $DistDir

if ($LASTEXITCODE -ne 0) {
    throw "jpackage failed with exit code $LASTEXITCODE"
}

Write-Host "Done! Installer created in: $(Resolve-Path $DistDir)" -ForegroundColor Green
Get-ChildItem $DistDir | Format-Table Name, @{Name="SizeMB";Expression={[math]::Round($_.Length/1MB, 1)}}, LastWriteTime
