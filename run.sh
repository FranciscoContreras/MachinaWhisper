#!/bin/bash
set -euo pipefail

# Project paths
ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
SRC_DIR="$ROOT_DIR/src/main/java"
RES_DIR="$ROOT_DIR/src/main/resources"
OUT_DIR="$ROOT_DIR/out"
PLUGIN_DIR="$ROOT_DIR/test-server/plugins"
JAR_NAME="MachinaWhisper.jar"

# Locate Spigot jar in project root
SPIGOT_JAR="$(ls "$ROOT_DIR"/spigot-*.jar "$ROOT_DIR"/spigot-api-*.jar 2>/dev/null | head -n1 || true)"
if [[ -z "${SPIGOT_JAR:-}" ]]; then
  echo "Spigot jar not found in project root."
  echo "Place spigot-*.jar or spigot-api-*.jar in $ROOT_DIR"
  exit 1
fi

# Locate Vault jar, prefer test-server/, fallback to test-server/plugins/
VAULT_JAR="$(ls "$ROOT_DIR"/test-server/Vault*.jar 2>/dev/null | head -n1 || true)"
if [[ -z "${VAULT_JAR:-}" ]]; then
  VAULT_JAR="$(ls "$ROOT_DIR"/test-server/plugins/Vault*.jar 2>/dev/null | head -n1 || true)"
fi
if [[ -z "${VAULT_JAR:-}" ]]; then
  echo "Vault jar not found. Continuing without Vault on classpath."
  CP="$SPIGOT_JAR"
else
  CP="$SPIGOT_JAR:$VAULT_JAR"
fi

# Prepare output
rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"

# Compile
echo "Compiling sources..."
find "$SRC_DIR" -name "*.java" > "$OUT_DIR/sources.list"
if [[ ! -s "$OUT_DIR/sources.list" ]]; then
  echo "No Java sources found in $SRC_DIR"
  exit 1
fi

javac --release 21 -cp "$CP" -d "$OUT_DIR" @"$OUT_DIR/sources.list"

# Copy resources
echo "Copying resources..."
if [[ -d "$RES_DIR" ]]; then
  cp -R "$RES_DIR"/. "$OUT_DIR"/
fi

# Validate plugin.yml
if [[ ! -f "$OUT_DIR/plugin.yml" ]]; then
  echo "plugin.yml missing in $RES_DIR"
  exit 1
fi

# Package
echo "Packaging jar..."
cd "$OUT_DIR"
jar --create --file "$ROOT_DIR/$JAR_NAME" .

# Deploy
echo "Deploying to test server..."
mkdir -p "$PLUGIN_DIR"
cp -f "$ROOT_DIR/$JAR_NAME" "$PLUGIN_DIR/$JAR_NAME"

echo "Build complete: $PLUGIN_DIR/$JAR_NAME"
