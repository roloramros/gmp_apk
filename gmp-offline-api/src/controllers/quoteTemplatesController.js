const pool = require('../db/pool');
const { sanitizeItems, UUID_RE } = require('./quotesController');

const SELECT_TEMPLATE = `
  SELECT uuid, name, items, created_at, updated_at
  FROM quote_templates`;

async function listQuoteTemplates(req, res) {
  try {
    const result = await pool.query(
      `${SELECT_TEMPLATE}
       WHERE company_id = $1 AND deleted_at IS NULL
       ORDER BY name ASC, id ASC`,
      [req.user.company_id]
    );
    return res.status(200).json(result.rows);
  } catch (err) {
    console.error('[quote-templates] list error', err);
    return res.status(500).json({ error_code: 'internal_error', message: 'No se pudieron cargar las plantillas.' });
  }
}

// Solo admin (lo garantiza requireRole en la ruta).
async function upsertQuoteTemplate(req, res) {
  const { uuid } = req.params;
  if (!UUID_RE.test(uuid)) {
    return res.status(400).json({ error_code: 'invalid_uuid', message: 'Identificador de plantilla inválido.' });
  }
  const body = req.body || {};
  const name = String(body.name || '').trim().slice(0, 200);
  if (!name) {
    return res.status(400).json({ error_code: 'missing_name', message: 'La plantilla necesita un nombre.' });
  }
  const items = sanitizeItems(body.items || []);
  if (items === null) {
    return res.status(400).json({ error_code: 'invalid_items', message: 'Los materiales de la plantilla no son válidos.' });
  }
  try {
    const result = await pool.query(
      `INSERT INTO quote_templates (uuid, company_id, created_by, name, items)
       VALUES ($1, $2, $3, $4, $5::jsonb)
       ON CONFLICT (uuid) DO UPDATE SET
         name = EXCLUDED.name,
         items = EXCLUDED.items,
         updated_at = NOW(),
         deleted_at = NULL
       WHERE quote_templates.company_id = EXCLUDED.company_id
       RETURNING uuid, name, items, created_at, updated_at`,
      [uuid, req.user.company_id, req.user.user_id, name, JSON.stringify(items)]
    );
    if (!result.rows.length) {
      return res.status(403).json({ error_code: 'forbidden', message: 'No puedes modificar esta plantilla.' });
    }
    return res.status(200).json(result.rows[0]);
  } catch (err) {
    console.error('[quote-templates] upsert error', err);
    return res.status(500).json({ error_code: 'internal_error', message: 'No se pudo guardar la plantilla.' });
  }
}

async function deleteQuoteTemplate(req, res) {
  const { uuid } = req.params;
  if (!UUID_RE.test(uuid)) {
    return res.status(400).json({ error_code: 'invalid_uuid', message: 'Identificador de plantilla inválido.' });
  }
  try {
    await pool.query(
      `UPDATE quote_templates SET deleted_at = NOW(), updated_at = NOW()
       WHERE uuid = $1 AND company_id = $2 AND deleted_at IS NULL`,
      [uuid, req.user.company_id]
    );
    return res.status(200).json({ ok: true });
  } catch (err) {
    console.error('[quote-templates] delete error', err);
    return res.status(500).json({ error_code: 'internal_error', message: 'No se pudo eliminar la plantilla.' });
  }
}

module.exports = { listQuoteTemplates, upsertQuoteTemplate, deleteQuoteTemplate };
