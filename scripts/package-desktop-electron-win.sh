#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

JAR_NAME="kopkokobow-0.1.0-SNAPSHOT.jar"
SKIP_MVN_BUILD="${SKIP_MVN_BUILD:-false}"
CACHE_DIR=".cache"
JRE_ZIP="${CACHE_DIR}/temurin-jre-25-win-x64.zip"
JRE_URL="https://api.adoptium.net/v3/binary/latest/25/ga/windows/x64/jre/hotspot/normal/eclipse"
STAGE_JRE_TMP="target/electron-jre-win-stage"
DESKTOP_DIR="desktop"
BACKEND_DST="${DESKTOP_DIR}/resources/backend/kopkokobow.jar"
JRE_DST="${DESKTOP_DIR}/resources/jre"

if [ "$SKIP_MVN_BUILD" = "true" ] && [ -f "target/${JAR_NAME}" ]; then
  echo "1/4 Reusing existing production JAR: target/${JAR_NAME}"
else
  echo "1/4 Building production Vaadin + Spring Boot fat JAR..."
  mvn clean package -Pproduction -DskipTests -B
fi

echo "2/4 Staging fat JAR into ${BACKEND_DST}..."
mkdir -p "$(dirname "$BACKEND_DST")"
cp "target/${JAR_NAME}" "$BACKEND_DST"

echo "3/4 Checking cached Eclipse Temurin 25 Windows x64 JRE..."
mkdir -p "$CACHE_DIR"
if [ ! -s "$JRE_ZIP" ]; then
  echo "    Downloading Temurin 25 Windows x64 JRE from Adoptium..."
  curl -fSL "$JRE_URL" -o "${JRE_ZIP}.tmp"
  mv "${JRE_ZIP}.tmp" "$JRE_ZIP"
else
  echo "    Using cached JRE: $JRE_ZIP"
fi

rm -rf "$STAGE_JRE_TMP" "$JRE_DST"
mkdir -p "$STAGE_JRE_TMP"
unzip -q "$JRE_ZIP" -d "$STAGE_JRE_TMP"
JRE_JAVAW="$(find "$STAGE_JRE_TMP" -maxdepth 4 -type f -path "*/bin/javaw.exe" | head -n 1)"
if [ -z "$JRE_JAVAW" ]; then
  echo "ERROR: Could not find bin/javaw.exe inside downloaded JRE archive!"
  exit 1
fi
JRE_ROOT="$(dirname "$(dirname "$JRE_JAVAW")")"
mkdir -p "$(dirname "$JRE_DST")"
mv "$JRE_ROOT" "$JRE_DST"
rm -rf "$STAGE_JRE_TMP"

echo "4/4 Installing Electron dependencies (if needed) & building Windows installers..."
if [ ! -d "${DESKTOP_DIR}/node_modules" ]; then
  if [ -f "${DESKTOP_DIR}/package-lock.json" ]; then
    npm --prefix "$DESKTOP_DIR" ci
  else
    npm --prefix "$DESKTOP_DIR" install
  fi
fi
CSC_IDENTITY_AUTO_DISCOVERY="${CSC_IDENTITY_AUTO_DISCOVERY:-false}" npm --prefix "$DESKTOP_DIR" run dist:win

echo "Done! Electron Windows installers created in: $(pwd)/${DESKTOP_DIR}/dist"
ls -lh "${DESKTOP_DIR}/dist"
