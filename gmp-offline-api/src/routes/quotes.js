const express = require('express');
const router = express.Router();
const { authenticate, requireRole } = require('../middleware/auth');
const { listQuotes, upsertQuote, deleteQuote } = require('../controllers/quotesController');

router.get('/', authenticate, requireRole('admin', 'comercial'), listQuotes);
router.put('/:uuid', authenticate, requireRole('admin', 'comercial'), upsertQuote);
router.delete('/:uuid', authenticate, requireRole('admin', 'comercial'), deleteQuote);

module.exports = router;
