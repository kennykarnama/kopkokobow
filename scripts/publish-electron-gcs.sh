#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

DIST_DIR="${DIST_DIR:-desktop/dist}"
APP_VERSION="${APP_VERSION:-$(node -p "require('./desktop/package.json').version")}"
GCS_BUCKET_PREFIX="${GCS_BUCKET_PREFIX:-gs://kennyf/koperasi-dhs/releases}"
GCS_BUCKET_PREFIX="${GCS_BUCKET_PREFIX%/}"
DRY_RUN="${DRY_RUN:-false}"
GCP_PROJECT="${GCP_PROJECT:-}"
PUBLIC_READ="${PUBLIC_READ:-true}"

if [ ! -d "$DIST_DIR" ]; then
  echo "ERROR: Distribution directory not found: $DIST_DIR"
  echo "Run ./scripts/package-desktop-electron-win.sh and/or ./scripts/package-desktop-electron-mac.sh first."
  exit 1
fi

META_FILES=()
[ -f "${DIST_DIR}/latest.yml" ] && META_FILES+=("${DIST_DIR}/latest.yml")
[ -f "${DIST_DIR}/latest-mac.yml" ] && META_FILES+=("${DIST_DIR}/latest-mac.yml")

if [ "${#META_FILES[@]}" -eq 0 ]; then
  echo "ERROR: No update metadata found (expected latest.yml and/or latest-mac.yml in ${DIST_DIR})."
  echo "Rebuild using scripts/package-desktop-electron-win.sh or scripts/package-desktop-electron-mac.sh."
  exit 1
fi

BINARY_FILES=()
shopt -s nullglob
BINARY_FILES+=(
  "${DIST_DIR}/Koperasi DHS Setup ${APP_VERSION}.exe"
  "${DIST_DIR}/Koperasi DHS Setup ${APP_VERSION}.exe.blockmap"
  "${DIST_DIR}/Koperasi DHS ${APP_VERSION}.exe"
  "${DIST_DIR}/Koperasi DHS-${APP_VERSION}-"*.dmg
  "${DIST_DIR}/Koperasi DHS-${APP_VERSION}-"*.dmg.blockmap
  "${DIST_DIR}/Koperasi DHS-${APP_VERSION}-mac.zip"
  "${DIST_DIR}/Koperasi DHS-${APP_VERSION}-mac.zip.blockmap"
  "${DIST_DIR}/Koperasi DHS-${APP_VERSION}-"*-mac.zip
  "${DIST_DIR}/Koperasi DHS-${APP_VERSION}-"*-mac.zip.blockmap
)
shopt -u nullglob

# Filter to existing regular files and deduplicate while preserving order (macOS bash 3.2 compatible)
UNIQUE_BINARIES=()
for f in "${BINARY_FILES[@]}"; do
  [ -f "$f" ] || continue
  SKIP=false
  for existing in "${UNIQUE_BINARIES[@]:-}"; do
    if [ "$existing" = "$f" ]; then
      SKIP=true
      break
    fi
  done
  if [ "$SKIP" = "false" ]; then
    UNIQUE_BINARIES+=("$f")
  fi
done

if [ "${#UNIQUE_BINARIES[@]}" -eq 0 ]; then
  echo "ERROR: No binary artifacts found for version ${APP_VERSION} in ${DIST_DIR}."
  echo "Build them first or override APP_VERSION explicitly."
  exit 1
fi

GCLOUD_COMMON=(storage cp --quiet)
if [ -n "$GCP_PROJECT" ]; then
  GCLOUD_COMMON+=(--project="$GCP_PROJECT")
fi
if [ "$PUBLIC_READ" = "true" ]; then
  GCLOUD_COMMON+=(--predefined-acl=publicRead)
fi

upload_file() {
  local src="$1"
  local cache_ctrl="$2"
  local base
  base="$(basename "$src")"
  local dest="${GCS_BUCKET_PREFIX}/${base}"
  local cmd=(gcloud "${GCLOUD_COMMON[@]}" --cache-control="$cache_ctrl" "$src" "$dest")

  if [ "$DRY_RUN" = "true" ]; then
    printf '[DRY_RUN] '
    printf '%q ' "${cmd[@]}"
    printf '\n'
  else
    echo "Uploading ${base} -> ${dest}"
    "${cmd[@]}"
  fi
}

echo "=== Koperasi DHS — Publish Electron Release to GCS ==="
echo "Version     : ${APP_VERSION}"
echo "Source      : ${DIST_DIR}"
echo "Destination : ${GCS_BUCKET_PREFIX}/"
echo "Dry Run     : ${DRY_RUN}"
echo "Public Read : ${PUBLIC_READ}"
echo ""

echo "1/2 Binary & blockmap artifacts (immutable cache: max-age=31536000)..."
for f in "${UNIQUE_BINARIES[@]}"; do
  upload_file "$f" "public, max-age=31536000"
done

echo ""
echo "2/2 Update metadata manifests (no-cache, max-age=0 — uploaded last)..."
for f in "${META_FILES[@]}"; do
  upload_file "$f" "no-cache, max-age=0"
done

echo ""
if [ "$DRY_RUN" = "true" ]; then
  echo "Dry run complete. Re-run with DRY_RUN=false to upload to GCS."
else
  echo "Publish complete!"
fi
