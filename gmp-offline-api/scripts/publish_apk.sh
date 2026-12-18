#!/usr/bin/env bash
# Publica una APK nueva para que la app avise a los usuarios.
#
# Uso (desde cualquier carpeta):
#   gmp-offline-api/scripts/publish_apk.sh <ruta-a-la-apk> "Notas de la versión" [--obligatoria]
#
# Toma versionCode y versionName de app/build.gradle.kts, copia la APK a la
# carpeta de releases (APP_RELEASES_DIR del .env, o uploads/app_releases) y
# escribe version.json. No hace falta reiniciar el backend.
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "Uso: $0 <ruta-a-la-apk> \"Notas\" [--obligatoria]" >&2
  exit 1
fi

APK_SRC="$1"
NOTES="${2:-}"
MANDATORY=false
for arg in "$@"; do
  [ "$arg" = "--obligatoria" ] && MANDATORY=true
done

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
API_DIR="$(dirname "$SCRIPT_DIR")"
REPO_DIR="$(dirname "$API_DIR")"
GRADLE_FILE="$REPO_DIR/app/build.gradle.kts"

[ -f "$APK_SRC" ] || { echo "No existe la APK: $APK_SRC" >&2; exit 1; }

VERSION_CODE="$(grep -oE 'versionCode *= *[0-9]+' "$GRADLE_FILE" | head -1 | grep -oE '[0-9]+')"
VERSION_NAME="$(grep -oE 'versionName *= *"[^"]*"' "$GRADLE_FILE" | head -1 | sed -E 's/.*"([^"]*)"/\1/')"
[ -n "$VERSION_CODE" ] || { echo "No encontré versionCode en $GRADLE_FILE" >&2; exit 1; }

RELEASES_DIR="${APP_RELEASES_DIR:-}"
if [ -z "$RELEASES_DIR" ] && [ -f "$API_DIR/.env" ]; then
  RELEASES_DIR="$(grep -E '^APP_RELEASES_DIR=' "$API_DIR/.env" | tail -1 | cut -d= -f2- | tr -d '"'"'" || true)"
fi
if [ -z "$RELEASES_DIR" ]; then
  UPLOAD_DIR_ENV="${UPLOAD_DIR:-}"
  if [ -z "$UPLOAD_DIR_ENV" ] && [ -f "$API_DIR/.env" ]; then
    UPLOAD_DIR_ENV="$(grep -E '^UPLOAD_DIR=' "$API_DIR/.env" | tail -1 | cut -d= -f2- | tr -d '"'"'" || true)"
  fi
  RELEASES_DIR="${UPLOAD_DIR_ENV:-$API_DIR/uploads}/app_releases"
fi
mkdir -p "$RELEASES_DIR"

VERSION_FILE="$RELEASES_DIR/version.json"
if [ -f "$VERSION_FILE" ]; then
  CURRENT="$(node -e 'console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).versionCode||0)' "$VERSION_FILE")"
  if [ "$VERSION_CODE" -le "$CURRENT" ]; then
    echo "versionCode $VERSION_CODE no es mayor que el publicado ($CURRENT)." >&2
    echo "Sube versionCode en app/build.gradle.kts, recompila y vuelve a ejecutar." >&2
    exit 1
  fi
fi

APK_NAME="gmp-$VERSION_CODE.apk"
cp "$APK_SRC" "$RELEASES_DIR/$APK_NAME.tmp"
mv "$RELEASES_DIR/$APK_NAME.tmp" "$RELEASES_DIR/$APK_NAME"

node -e '
const [file, code, name, apk, notes, mandatory] = process.argv.slice(1);
const data = { versionCode: Number(code), versionName: name, apk, notes, mandatory: mandatory === "true", minVersionCode: 0 };
require("fs").writeFileSync(file + ".tmp", JSON.stringify(data, null, 2) + "\n");
require("fs").renameSync(file + ".tmp", file);
' "$VERSION_FILE" "$VERSION_CODE" "$VERSION_NAME" "$APK_NAME" "$NOTES" "$MANDATORY"

echo "Publicada la versión $VERSION_NAME (versionCode $VERSION_CODE) en $RELEASES_DIR"
[ "$MANDATORY" = true ] && echo "Marcada como OBLIGATORIA."
cat "$VERSION_FILE"
