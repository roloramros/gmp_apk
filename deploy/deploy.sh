#!/usr/bin/env bash
# Despliegue en el VPS. Lo lanza GitHub Actions por SSH en cada push a main
# (.github/workflows/deploy-vps.yml), y también se puede ejecutar a mano:
#
#   bash /opt/gmp-offline-android/gmp_apk/deploy/deploy.sh [--forzar-apk]
#
# 1. git pull de main.
# 2. Si cambió gmp-offline-api/: npm install (si cambió package.json) y
#    pm2 restart gmp-offline-api.
# 3. Si el versionCode de app/build.gradle.kts es mayor que el publicado:
#    gradle assembleDebug y publish_apk.sh (la app avisa a los usuarios).
#    Si el mensaje del último commit contiene "[obligatoria]", la versión
#    se publica como obligatoria.
set -euo pipefail

# En una sesión SSH no interactiva no se carga el PATH del usuario
# (nvm, sdkman, gradle...). Se cargan los perfiles a mano.
for f in /etc/profile "$HOME/.profile" "$HOME/.bash_profile" "$HOME/.bashrc"; do
  # shellcheck disable=SC1090
  [ -f "$f" ] && { set +eu; source "$f" >/dev/null 2>&1; set -eu; } || true
done
export NVM_DIR="${NVM_DIR:-$HOME/.nvm}"
[ -s "$NVM_DIR/nvm.sh" ] && { set +eu; source "$NVM_DIR/nvm.sh"; set -eu; } || true
[ -s "$HOME/.sdkman/bin/sdkman-init.sh" ] && { set +eu; source "$HOME/.sdkman/bin/sdkman-init.sh"; set -eu; } || true

FORCE_APK=false
[ "${1:-}" = "--forzar-apk" ] && FORCE_APK=true

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API_DIR="$REPO_DIR/gmp-offline-api"
cd "$REPO_DIR"

echo "== Actualizando código en $REPO_DIR"
# El workflow ya hace el pull antes (para ejecutar siempre la versión nueva
# de este script) y pasa en DEPLOY_FROM el commit que había antes.
OLD_HEAD="${DEPLOY_FROM:-$(git rev-parse HEAD)}"
git fetch --quiet origin main
git merge --ff-only FETCH_HEAD
NEW_HEAD="$(git rev-parse HEAD)"
echo "   $OLD_HEAD -> $NEW_HEAD"
CHANGED="$(git diff --name-only "$OLD_HEAD" "$NEW_HEAD")"

# --- Backend ---
if echo "$CHANGED" | grep -q '^gmp-offline-api/'; then
  if echo "$CHANGED" | grep -qE '^gmp-offline-api/package(-lock)?\.json$'; then
    echo "== npm install"
    (cd "$API_DIR" && npm install --omit=dev)
  fi
  if echo "$CHANGED" | grep -q '^gmp-offline-api/src/migrations/'; then
    echo "!! OJO: hay migraciones SQL nuevas. Aplícalas a mano:"
    echo "$CHANGED" | grep '^gmp-offline-api/src/migrations/' | sed 's/^/   /'
  fi
  echo "== pm2 restart gmp-offline-api"
  pm2 restart gmp-offline-api
else
  echo "== Backend sin cambios, no se reinicia"
fi

# --- APK ---
GRADLE_FILE="$REPO_DIR/app/build.gradle.kts"
VERSION_CODE="$(grep -oE 'versionCode *= *[0-9]+' "$GRADLE_FILE" | head -1 | grep -oE '[0-9]+')"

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
PUBLISHED=0
if [ -f "$RELEASES_DIR/version.json" ]; then
  PUBLISHED="$(node -e 'console.log(JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")).versionCode||0)' "$RELEASES_DIR/version.json")"
fi

if [ "$VERSION_CODE" -le "$PUBLISHED" ] && [ "$FORCE_APK" = false ]; then
  if echo "$CHANGED" | grep -q '^app/'; then
    echo "!! Cambió app/ pero versionCode ($VERSION_CODE) no es mayor que el publicado ($PUBLISHED): no se publica APK."
  else
    echo "== APK sin cambios (versionCode $VERSION_CODE ya publicado)"
  fi
  echo "== Listo"
  exit 0
fi

echo "== Compilando APK (versionCode $VERSION_CODE)"
gradle assembleDebug
APK="$REPO_DIR/app/build/outputs/apk/debug/app-debug.apk"

if [ "$VERSION_CODE" -le "$PUBLISHED" ]; then
  echo "== Compilada, pero versionCode $VERSION_CODE ya está publicado: no se publica."
  exit 0
fi

NOTES="$(git log -1 --pretty=%s "$NEW_HEAD" | sed -e 's/\[obligatoria\]//g' -e 's/ *$//')"
ARGS=("$APK" "$NOTES")
git log -1 --pretty=%B "$NEW_HEAD" | grep -q '\[obligatoria\]' && ARGS+=("--obligatoria")
"$API_DIR/scripts/publish_apk.sh" "${ARGS[@]}"
echo "== Listo"
