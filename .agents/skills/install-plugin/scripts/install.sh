#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
APP_PATH=""
CLEAN_FLAG="clean"

for arg in "$@"; do
  case "$arg" in
    --no-clean)
      CLEAN_FLAG=""
      ;;
    -h|--help)
      echo "Usage: $0 [APP_PATH] [--no-clean]"
      exit 0
      ;;
    *)
      APP_PATH="$arg"
      ;;
  esac
done

if [[ -z "$APP_PATH" ]]; then
  if [[ -d "/Applications/IntelliJ IDEA EAP.app" ]]; then
    APP_PATH="/Applications/IntelliJ IDEA EAP.app"
  elif [[ -d "$HOME/Applications/IntelliJ IDEA.app" ]]; then
    APP_PATH="$HOME/Applications/IntelliJ IDEA.app"
  else
    echo "Error: Could not find IntelliJ IDEA app. Pass APP_PATH explicitly." >&2
    exit 1
  fi
fi

PRODUCT_INFO="$APP_PATH/Contents/Resources/product-info.json"
if [[ ! -f "$PRODUCT_INFO" ]]; then
  echo "Error: product-info.json not found at $PRODUCT_INFO" >&2
  exit 1
fi

read -r IDE_VERSION IDE_BUILD DATA_DIR < <(
  python3 -c '
import json, sys
d = json.load(open(sys.argv[1]))
print(d["version"], d["buildNumber"], d["dataDirectoryName"])
' "$PRODUCT_INFO"
)

if [[ -d "$APP_PATH/Contents/jbr/Contents/Home" ]]; then
  export JAVA_HOME="$APP_PATH/Contents/jbr/Contents/Home"
elif [[ -d "$HOME/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home" ]]; then
  export JAVA_HOME="$HOME/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
fi

echo "Building plugin with JAVA_HOME=$JAVA_HOME"
cd "$REPO_ROOT"
if [[ -n "$CLEAN_FLAG" ]]; then
  ./gradlew clean buildPlugin
else
  ./gradlew buildPlugin
fi

ZIP_PATH="$(ls -t "$REPO_ROOT"/build/distributions/reasonml-idea-plugin-*.zip | head -n 1)"
if [[ -z "$ZIP_PATH" || ! -f "$ZIP_PATH" ]]; then
  echo "Error: No built plugin zip found under $REPO_ROOT/build/distributions/" >&2
  exit 1
fi

CONFIG_DIR="$HOME/Library/Application Support/JetBrains/$DATA_DIR"
PLUGINS_DIR="$CONFIG_DIR/plugins"
mkdir -p "$PLUGINS_DIR"

rm -rf "$PLUGINS_DIR/reasonml-idea-plugin"
unzip -q "$ZIP_PATH" -d "$PLUGINS_DIR"

JAR_ENTRY="$(unzip -Z1 "$ZIP_PATH" | grep -E 'reasonml-idea-plugin/lib/reasonml-idea-plugin-.*\.jar$' | grep -v searchableOptions | head -n 1)"
INSTALLED_JAR="$PLUGINS_DIR/$JAR_ENTRY"

ZIP_SHA="$(unzip -p "$ZIP_PATH" "$JAR_ENTRY" | shasum -a 256 | awk '{print $1}')"
INSTALLED_SHA="$(shasum -a 256 "$INSTALLED_JAR" | awk '{print $1}')"

if [[ "$ZIP_SHA" != "$INSTALLED_SHA" ]]; then
  echo "Error: SHA-256 mismatch (zip=$ZIP_SHA installed=$INSTALLED_SHA)" >&2
  exit 1
fi

echo "Installed: $ZIP_PATH"
echo "Target IDE: $APP_PATH ($IDE_VERSION, build $IDE_BUILD)"
echo "Plugin dir: $PLUGINS_DIR/reasonml-idea-plugin"
echo "SHA-256:    $INSTALLED_SHA (verified)"

if [[ -f "$CONFIG_DIR/disabled_plugins.txt" ]] && grep -qi '^reasonml$' "$CONFIG_DIR/disabled_plugins.txt"; then
  echo "Warning: plugin 'reasonml' is listed in $CONFIG_DIR/disabled_plugins.txt"
fi

if pgrep -f "$APP_PATH/Contents/MacOS/idea" >/dev/null 2>&1; then
  echo "Note: $APP_PATH is running. Restart it to load the updated plugin."
fi
