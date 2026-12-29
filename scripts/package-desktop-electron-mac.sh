#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

JAR_NAME="kopkokobow-0.1.0-SNAPSHOT.jar"
SKIP_MVN_BUILD="${SKIP_MVN_BUILD:-false}"
MAC_ARCH="${MAC_ARCH:-all}"
CACHE_DIR=".cache"
DESKTOP_DIR="desktop"
BACKEND_DST="${DESKTOP_DIR}/resources/backend/kopkokobow.jar"
JRE_DST="${DESKTOP_DIR}/resources/jre"
STAGE_JRE_TMP="target/electron-jre-mac-stage"
MANIFEST_PATH="${DESKTOP_DIR}/dist/latest-mac.yml"
APP_VERSION="$(node -p "require('./${DESKTOP_DIR}/package.json').version")"

case "$MAC_ARCH" in
  all)
    ARCH_LIST=("arm64" "x64")
    ;;
  arm64|x64)
    ARCH_LIST=("$MAC_ARCH")
    ;;
  *)
    echo "ERROR: Unsupported MAC_ARCH: $MAC_ARCH (expected: all, arm64, or x64)"
    exit 1
    ;;
esac

if [ "$SKIP_MVN_BUILD" = "true" ] && [ -f "target/${JAR_NAME}" ]; then
  echo "1/4 Reusing existing production JAR: target/${JAR_NAME}"
else
  echo "1/4 Building production Vaadin + Spring Boot fat JAR..."
  mvn clean package -Pproduction -DskipTests -B
fi

echo "2/4 Staging fat JAR into ${BACKEND_DST}..."
mkdir -p "$(dirname "$BACKEND_DST")"
cp "target/${JAR_NAME}" "$BACKEND_DST"

if [ ! -d "${DESKTOP_DIR}/node_modules" ]; then
  if [ -f "${DESKTOP_DIR}/package-lock.json" ]; then
    npm --prefix "$DESKTOP_DIR" ci
  else
    npm --prefix "$DESKTOP_DIR" install
  fi
fi

TMP_MANIFEST_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_MANIFEST_DIR"' EXIT

# Preserve existing latest-mac.yml entries for same version during single-arch builds
if [ -f "$MANIFEST_PATH" ]; then
  cp "$MANIFEST_PATH" "${TMP_MANIFEST_DIR}/00-existing.yml"
fi

echo "3/4 Building macOS Electron artifacts for arch(es): ${ARCH_LIST[*]} (version ${APP_VERSION})..."
for ARCH in "${ARCH_LIST[@]}"; do
  if [ "$ARCH" = "arm64" ]; then
    ADOPTIUM_ARCH="aarch64"
  else
    ADOPTIUM_ARCH="x64"
  fi

  JRE_ARCHIVE="${CACHE_DIR}/temurin-jre-25-mac-${ADOPTIUM_ARCH}.tar.gz"
  JRE_URL="https://api.adoptium.net/v3/binary/latest/25/ga/mac/${ADOPTIUM_ARCH}/jre/hotspot/normal/eclipse"

  echo "  -> Checking cached Eclipse Temurin 25 macOS ${ADOPTIUM_ARCH} JRE..."
  mkdir -p "$CACHE_DIR"
  if [ ! -s "$JRE_ARCHIVE" ]; then
    echo "     Downloading Temurin 25 macOS ${ADOPTIUM_ARCH} JRE from Adoptium..."
    curl -fSL "$JRE_URL" -o "${JRE_ARCHIVE}.tmp"
    mv "${JRE_ARCHIVE}.tmp" "$JRE_ARCHIVE"
  else
    echo "     Using cached JRE: $JRE_ARCHIVE"
  fi

  rm -rf "$STAGE_JRE_TMP" "$JRE_DST"
  mkdir -p "$STAGE_JRE_TMP"
  tar -xzf "$JRE_ARCHIVE" -C "$STAGE_JRE_TMP"

  JRE_JAVA="$(find "$STAGE_JRE_TMP" -maxdepth 6 -type f -path "*/Contents/Home/bin/java" | head -n 1 || true)"
  if [ -z "$JRE_JAVA" ]; then
    JRE_JAVA="$(find "$STAGE_JRE_TMP" -maxdepth 4 -type f -path "*/bin/java" | head -n 1 || true)"
  fi
  if [ -z "$JRE_JAVA" ]; then
    echo "ERROR: Could not find bin/java inside downloaded JRE archive for ${ADOPTIUM_ARCH}!"
    exit 1
  fi
  JRE_HOME_DIR="$(dirname "$(dirname "$JRE_JAVA")")"
  mkdir -p "$(dirname "$JRE_DST")"
  mv "$JRE_HOME_DIR" "$JRE_DST"
  rm -rf "$STAGE_JRE_TMP"

  echo "  -> Packaging macOS ${ARCH} (.dmg + .zip)..."
  CSC_IDENTITY_AUTO_DISCOVERY="${CSC_IDENTITY_AUTO_DISCOVERY:-false}" npm --prefix "$DESKTOP_DIR" run "dist:mac:${ARCH}"

  if [ -f "$MANIFEST_PATH" ]; then
    cp "$MANIFEST_PATH" "${TMP_MANIFEST_DIR}/latest-mac-${ARCH}.yml"
  fi
done

echo "4/4 Merging latest-mac.yml manifest(s)..."
node -e '
const fs = require("node:fs");
const path = require("node:path");
const yaml = require(path.resolve("desktop/node_modules/js-yaml"));

const tmpDir = process.argv[1];
const outPath = process.argv[2];
const targetVersion = String(process.argv[3]).trim();

const entries = fs.readdirSync(tmpDir)
  .filter((f) => f.endsWith(".yml"))
  .sort();

let baseDoc = null;
const filesByUrl = new Map();

for (const name of entries) {
  const raw = fs.readFileSync(path.join(tmpDir, name), "utf8");
  const doc = yaml.load(raw);
  if (!doc || typeof doc !== "object") continue;
  if (String(doc.version || "").trim() !== targetVersion) continue;
  baseDoc = doc;
  if (Array.isArray(doc.files)) {
    for (const f of doc.files) {
      if (f && typeof f.url === "string") {
        filesByUrl.set(f.url, f);
      }
    }
  }
}

if (!baseDoc) {
  console.error("ERROR: No latest-mac.yml entries found for version", targetVersion);
  process.exit(1);
}

const merged = {
  version: baseDoc.version,
  files: Array.from(filesByUrl.values()),
  path: baseDoc.path,
  sha512: baseDoc.sha512,
  releaseDate: baseDoc.releaseDate,
};
if (baseDoc.releaseNotes !== undefined) {
  merged.releaseNotes = baseDoc.releaseNotes;
}

fs.writeFileSync(outPath, yaml.dump(merged, { lineWidth: -1 }), "utf8");
console.log("Merged latest-mac.yml with files:", merged.files.map((f) => f.url).join(", "));
' "$TMP_MANIFEST_DIR" "$MANIFEST_PATH" "$APP_VERSION"

echo "Done! Electron macOS artifacts created in: $(pwd)/${DESKTOP_DIR}/dist"
ls -lh "${DESKTOP_DIR}/dist"
