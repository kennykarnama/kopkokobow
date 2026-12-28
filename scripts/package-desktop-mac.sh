#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

echo "1/3 Building production Vaadin + Spring Boot fat JAR..."
mvn clean package -Pproduction -DskipTests -B

JAR_NAME="kopkokobow-0.1.0-SNAPSHOT.jar"
STAGE_DIR="target/jpackage-input"
DIST_DIR="target/dist"

rm -rf "$STAGE_DIR" "$DIST_DIR"
mkdir -p "$STAGE_DIR" "$DIST_DIR"
cp "target/$JAR_NAME" "$STAGE_DIR/"

echo "2/3 Packaging macOS desktop app with jpackage..."
jpackage \
  --type dmg \
  --name "Koperasi DHS" \
  --app-version "1.0.0" \
  --vendor "Koperasi Dana Hidup Sejahtera" \
  --icon "packaging/icons/koperasi-dhs.icns" \
  --input "$STAGE_DIR" \
  --main-jar "$JAR_NAME" \
  --main-class "org.springframework.boot.loader.launch.JarLauncher" \
  --java-options "-Xmx512m" \
  --java-options "-Djava.awt.headless=false" \
  --dest "$DIST_DIR"

echo "3/3 Done! Installer created in: $(pwd)/$DIST_DIR"
ls -lh "$DIST_DIR"
