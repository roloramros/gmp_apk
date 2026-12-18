// src/config/storage.js
//
// Configuración de almacenamiento local de fotos de trabajo (Fase 3, sección 6.2).
// UPLOAD_ROOT es la carpeta raíz fuera de git donde se guardan los archivos.
// Se puede sobreescribir con la variable de entorno UPLOAD_DIR (agregar a .env
// si se quiere una ruta distinta a la default, p. ej. un disco separado en el VPS).

const path = require('path');

const UPLOAD_ROOT = process.env.UPLOAD_DIR
  ? path.resolve(process.env.UPLOAD_DIR)
  : path.resolve(__dirname, '../../uploads');

const JOB_PHOTOS_DIR = path.join(UPLOAD_ROOT, 'job_photos');
const CATALOG_KIT_PHOTOS_DIR = path.join(UPLOAD_ROOT, 'catalog_kit_photos');
const CATALOG_PRODUCT_PHOTOS_DIR = path.join(UPLOAD_ROOT, 'catalog_product_photos');
const GALLERY_PHOTOS_DIR = path.join(UPLOAD_ROOT, 'gallery_photos');

// APKs publicadas para la actualización automática de la app (ver
// controllers/appVersionController.js). Se puede cambiar con APP_RELEASES_DIR.
const APP_RELEASES_DIR = process.env.APP_RELEASES_DIR
  ? path.resolve(process.env.APP_RELEASES_DIR)
  : path.join(UPLOAD_ROOT, 'app_releases');

module.exports = { UPLOAD_ROOT, JOB_PHOTOS_DIR, CATALOG_KIT_PHOTOS_DIR, CATALOG_PRODUCT_PHOTOS_DIR, GALLERY_PHOTOS_DIR, APP_RELEASES_DIR };
