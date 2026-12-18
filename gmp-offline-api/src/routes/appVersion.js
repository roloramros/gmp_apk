// src/routes/appVersion.js
//
// Actualización de la APK. SIN autenticación a propósito: la app consulta
// la versión al abrirse, incluso antes de iniciar sesión.

const express = require('express');
const router = express.Router();
const appVersionController = require('../controllers/appVersionController');

router.get('/version', appVersionController.getVersion);
router.get('/download', appVersionController.downloadApk);

module.exports = router;
