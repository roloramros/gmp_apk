const pool = require('../db/pool');

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const STATUSES = ['draft', 'sent'];

const SELECT_QUOTE = `
  SELECT q.uuid, q.title, q.client_name, q.client_ci, q.client_phone, q.address,
         q.notes, q.status, q.items, q.created_at, q.updated_at,
         u.uuid AS created_by_uuid, u.full_name AS created_by_name
  FROM quotes q
  LEFT JOIN users u ON u.id = q.created_by`;

function text(value, max = 500) {
  if (value === null || value === undefined) return null;
  return String(value).slice(0, max);
}

function decimalString(value) {
  if (value === null || value === undefined || value === '') return null;
  const normalized = String(value).trim().replace(',', '.');
  return /^-?\d+(\.\d+)?$/.test(normalized) ? normalized : null;
}

function sanitizeItems(items) {
  if (!Array.isArray(items)) return null;
  const clean = [];
  for (let i = 0; i < items.length; i += 1) {
    const item = items[i] || {};
    const quantity = decimalString(item.quantity);
    const unitPrice = decimalString(item.unit_price);
    if (!item.uuid || !UUID_RE.test(String(item.uuid)) || quantity === null || unitPrice === null) return null;
    clean.push({
      uuid: String(item.uuid),
      material_uuid: item.material_uuid && UUID_RE.test(String(item.material_uuid)) ? String(item.material_uuid) : null,
      description: text(item.description, 300) || '',
      unit: text(item.unit, 60),
      quantity,
      unit_price: unitPrice,
      position: Number.isInteger(item.position) ? item.position : i,
    });
  }
  return clean;
}

// Admin puede modificar cualquier cotización de su empresa; comercial solo
// las que creó él.
function canModify(user, row) {
  if (row.company_id !== undefined && String(row.company_id) !== String(user.company_id)) return false;
  if (user.role === 'admin') return true;
  return row.created_by !== null && String(row.created_by) === String(user.user_id);
}

async function listQuotes(req, res) {
  try {
    const result = await pool.query(
      `${SELECT_QUOTE}
       WHERE q.company_id = $1 AND q.deleted_at IS NULL
       ORDER BY q.updated_at DESC, q.id DESC`,
      [req.user.company_id]
    );
    return res.status(200).json(result.rows);
  } catch (err) {
    console.error('[quotes] list error', err);
    return res.status(500).json({ error_code: 'internal_error', message: 'No se pudieron cargar las cotizaciones.' });
  }
}

async function upsertQuote(req, res) {
  const { uuid } = req.params;
  if (!UUID_RE.test(uuid)) {
    return res.status(400).json({ error_code: 'invalid_uuid', message: 'Identificador de cotización inválido.' });
  }
  const body = req.body || {};
  const status = body.status || 'draft';
  if (!STATUSES.includes(status)) {
    return res.status(400).json({ error_code: 'invalid_status', message: 'Estado de cotización inválido.' });
  }
  const items = sanitizeItems(body.items || []);
  if (items === null) {
    return res.status(400).json({ error_code: 'invalid_items', message: 'Los materiales de la cotización no son válidos.' });
  }
  const values = [
    text(body.title) || '',
    text(body.client_name) || '',
    text(body.client_ci, 60),
    text(body.client_phone, 60),
    text(body.address),
    text(body.notes, 4000) || '',
    status,
    JSON.stringify(items),
  ];

  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    const existing = await client.query(
      'SELECT id, company_id, created_by FROM quotes WHERE uuid = $1 FOR UPDATE',
      [uuid]
    );
    if (existing.rows.length) {
      if (!canModify(req.user, existing.rows[0])) {
        await client.query('ROLLBACK');
        return res.status(403).json({ error_code: 'forbidden', message: 'No puedes modificar esta cotización.' });
      }
      await client.query(
        `UPDATE quotes SET title = $1, client_name = $2, client_ci = $3, client_phone = $4,
           address = $5, notes = $6, status = $7, items = $8::jsonb,
           updated_at = NOW(), deleted_at = NULL
         WHERE id = $9`,
        [...values, existing.rows[0].id]
      );
    } else {
      await client.query(
        `INSERT INTO quotes (uuid, company_id, created_by, title, client_name, client_ci,
           client_phone, address, notes, status, items)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11::jsonb)`,
        [uuid, req.user.company_id, req.user.user_id, ...values]
      );
    }
    const saved = await client.query(`${SELECT_QUOTE} WHERE q.uuid = $1`, [uuid]);
    await client.query('COMMIT');
    return res.status(200).json(saved.rows[0]);
  } catch (err) {
    await client.query('ROLLBACK').catch(() => {});
    console.error('[quotes] upsert error', err);
    return res.status(500).json({ error_code: 'internal_error', message: 'No se pudo guardar la cotización.' });
  } finally {
    client.release();
  }
}

async function deleteQuote(req, res) {
  const { uuid } = req.params;
  if (!UUID_RE.test(uuid)) {
    return res.status(400).json({ error_code: 'invalid_uuid', message: 'Identificador de cotización inválido.' });
  }
  try {
    const existing = await pool.query(
      'SELECT id, company_id, created_by FROM quotes WHERE uuid = $1 AND deleted_at IS NULL',
      [uuid]
    );
    // Si no existe (o ya se borró) se responde OK: el outbox puede reenviar.
    if (!existing.rows.length) return res.status(200).json({ ok: true });
    if (!canModify(req.user, existing.rows[0])) {
      return res.status(403).json({ error_code: 'forbidden', message: 'No puedes eliminar esta cotización.' });
    }
    await pool.query(
      'UPDATE quotes SET deleted_at = NOW(), updated_at = NOW() WHERE id = $1',
      [existing.rows[0].id]
    );
    return res.status(200).json({ ok: true });
  } catch (err) {
    console.error('[quotes] delete error', err);
    return res.status(500).json({ error_code: 'internal_error', message: 'No se pudo eliminar la cotización.' });
  }
}

module.exports = { listQuotes, upsertQuote, deleteQuote, sanitizeItems, UUID_RE };
