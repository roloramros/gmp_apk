// src/controllers/appVersionController.js
//
// La app pregunta GET /app/version al abrirse. Si version_code es mayor que
// el suyo, muestra "Nueva versión disponible" y baja la APK de
// GET /app/download.
//
// Todo sale de APP_RELEASES_DIR/version.json (por defecto
// uploads/app_releases/version.json), que se lee en cada petición: publicar
// una versión NO requiere reiniciar el backend. Formato:
//
//   {
//     "versionCode": 2,              // el de app/build.gradle.kts
//     "versionName": "0.2.0",
//     "apk": "gmp-2.apk",            // archivo dentro de APP_RELEASES_DIR
//     "notes": "Qué cambió...",
//     "mandatory": false,            // true = nadie puede seguir con una vieja
//     "minVersionCode": 0            // opcional: obligatoria solo para < este
//   }
//
// El script scripts/publish_apk.sh lo genera solo.

const fs = require('fs');
const path = require('path');
const { APP_RELEASES_DIR } = require('../config/storage');

const VERSION_FILE = path.join(APP_RELEASES_DIR, 'version.json');

async function readRelease() {
  let raw;
  try {
    raw = await fs.promises.readFile(VERSION_FILE, 'utf8');
  } catch (err) {
    if (err.code === 'ENOENT') return null;
    throw err;
  }
  const json = JSON.parse(raw);
  const versionCode = Number(json.versionCode);
  const apk = typeof json.apk === 'string' ? path.basename(json.apk) : '';
  if (!Number.isInteger(versionCode) || versionCode <= 0 || !apk) {
    throw new Error('version.json inválido: faltan versionCode o apk');
  }
  const apkPath = path.join(APP_RELEASES_DIR, apk);
  const stat = await fs.promises.stat(apkPath); // falla si la APK no existe
  return {
    versionCode,
    versionName: json.versionName ? String(json.versionName) : String(versionCode),
    notes: json.notes ? String(json.notes) : '',
    mandatory: json.mandatory === true,
    minVersionCode: Number.isInteger(Number(json.minVersionCode)) ? Number(json.minVersionCode) : 0,
    apk,
    apkPath,
    size: stat.size,
  };
}

// GET /app/version
async function getVersion(req, res) {
  try {
    const release = await readRelease();
    if (!release) {
      return res.status(404).json({ error_code: 'no_release', message: 'No hay ninguna versión publicada.' });
    }
    res.set('Cache-Control', 'no-store');
    return res.status(200).json({
      version_code: release.versionCode,
      version_name: release.versionName,
      notes: release.notes,
      mandatory: release.mandatory,
      min_version_code: release.minVersionCode,
      apk_url: '/app/download',
      size_bytes: release.size,
    });
  } catch (err) {
    console.error('[appVersion] Error leyendo la versión publicada:', err.message);
    return res.status(500).json({ error_code: 'release_misconfigured', message: 'La versión publicada está mal configurada.' });
  }
}

// GET /app/download
async function downloadApk(req, res) {
  try {
    const release = await readRelease();
    if (!release) {
      return res.status(404).json({ error_code: 'no_release', message: 'No hay ninguna versión publicada.' });
    }
    res.set('Content-Type', 'application/vnd.android.package-archive');
    res.set('Content-Disposition', `attachment; filename="${release.apk}"`);
    res.set('Cache-Control', 'no-store');
    return res.sendFile(release.apkPath, (err) => {
      if (err && !res.headersSent) {
        res.status(500).json({ error_code: 'internal_error', message: 'No se pudo enviar la APK.' });
      }
    });
  } catch (err) {
    console.error('[appVersion] Error sirviendo la APK:', err.message);
    return res.status(500).json({ error_code: 'release_misconfigured', message: 'La versión publicada está mal configurada.' });
  }
}

module.exports = { getVersion, downloadApk };
