#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

JAR_NAME="kopkokobow-0.1.0-SNAPSHOT.jar"
SKIP_MVN_BUILD="${SKIP_MVN_BUILD:-false}"
CACHE_DIR=".cache"
DESKTOP_DIR="desktop"
BACKEND_DST="${DESKTOP_DIR}/resources/backend/kopkokobow.jar"
JRE_DST="${DESKTOP_DIR}/resources/jre"
STAGE_JRE_TMP="target/electron-jre-mac-stage"

HOST_ARCH="$(uname -m)"
case "$HOST_ARCH" in
  arm64)
    ADOPTIUM_ARCH="aarch64"
    ;;
  x86_64)
    ADOPTIUM_ARCH="x64"
    ;;
  *)
    echo "ERROR: Unsupported macOS architecture: $HOST_ARCH"
    exit 1
    ;;
esac

JRE_ARCHIVE="${CACHE_DIR}/temurin-jre-25-mac-${ADOPTIUM_ARCH}.tar.gz"
JRE_URL="https://api.adoptium.net/v3/binary/latest/25/ga/mac/${ADOPTIUM_ARCH}/jre/hotspot/normal/eclipse"

if [ "$SKIP_MVN_BUILD" = "true" ] && [ -f "target/${JAR_NAME}" ]; then
  echo "1/4 Reusing existing production JAR: target/${JAR_NAME}"
else
  echo "1/4 Building production Vaadin + Spring Boot fat JAR..."
  mvn clean package -Pproduction -DskipTests -B
fi

echo "2/4 Staging fat JAR into ${BACKEND_DST}..."
mkdir -p "$(dirname "$BACKEND_DST")"
cp "target/${JAR_NAME}" "$BACKEND_DST"

echo "3/4 Checking cached Eclipse Temurin 25 macOS ${ADOPTIUM_ARCH} JRE..."
mkdir -p "$CACHE_DIR"
if [ ! -s "$JRE_ARCHIVE" ]; then
  echo "    Downloading Temurin 25 macOS ${ADOPTIUM_ARCH} JRE from Adoptium..."
  curl -fSL "$JRE_URL" -o "${JRE_ARCHIVE}.tmp"
  mv "${JRE_ARCHIVE}.tmp" "$JRE_ARCHIVE"
else
  echo "    Using cached JRE: $JRE_ARCHIVE"
fi

rm -rf "$STAGE_JRE_TMP" "$JRE_DST"
mkdir -p "$STAGE_JRE_TMP"
tar -xzf "$JRE_ARCHIVE" -C "$STAGE_JRE_TMP"

JRE_JAVA="$(find "$STAGE_JRE_TMP" -maxdepth 6 -type f -path "*/Contents/Home/bin/java" | head -n 1 || true)"
if [ -z "$JRE_JAVA" ]; then
  JRE_JAVA="$(find "$STAGE_JRE_TMP" -maxdepth 4 -type f -path "*/bin/java" | head -n 1 || true)"
fi
if [ -z "$JRE_JAVA" ]; then
  echo "ERROR: Could not find bin/java inside downloaded JRE archive!"
  exit 1
fi
JRE_HOME_DIR="$(dirname "$(dirname "$JRE_JAVA")")"
mkdir -p "$(dirname "$JRE_DST")"
mv "$JRE_HOME_DIR" "$JRE_DST"
rm -rf "$STAGE_JRE_TMP"

echo "4/4 Installing Electron dependencies (if needed) & building macOS .dmg..."
if [ ! -d "${DESKTOP_DIR}/node_modules" ]; then
  if [ -f "${DESKTOP_DIR}/package-lock.json" ]; then
    npm --prefix "$DESKTOP_DIR" ci
  else
    npm --prefix "$DESKTOP_DIR" install
  fi
fi

CSC_IDENTITY_AUTO_DISCOVERY="${CSC_IDENTITY_AUTO_DISCOVERY:-false}" npm --prefix "$DESKTOP_DIR" run dist:mac

echo "Done! Electron macOS artifacts created in: $(pwd)/${DESKTOP_DIR}/dist"
ls -lh "${DESKTOP_DIR}/dist"
