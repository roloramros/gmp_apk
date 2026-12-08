const express = require('express');
const router = express.Router();
const { authenticate, requireRole } = require('../middleware/auth');
const {
  listQuoteTemplates,
  upsertQuoteTemplate,
  deleteQuoteTemplate,
} = require('../controllers/quoteTemplatesController');

// Admin y comercial las usan; solo el admin las crea, edita o borra.
router.get('/', authenticate, requireRole('admin', 'comercial'), listQuoteTemplates);
router.put('/:uuid', authenticate, requireRole('admin'), upsertQuoteTemplate);
router.delete('/:uuid', authenticate, requireRole('admin'), deleteQuoteTemplate);

module.exports = router;
