#!/usr/bin/env node
// Reinicia la contraseña de un usuario desde el VPS, sin pasar por la app.
// Útil si el único admin de una empresa olvidó la suya.
//
// Uso (desde gmp-offline-api/):
//   node scripts/reset_password.js <telefono> <nueva_contraseña> [company_id]
// Si el teléfono existe en varias empresas, hay que indicar company_id.
const path = require('path');
require('dotenv').config({ path: path.join(__dirname, '..', '.env') });
const bcrypt = require('bcrypt');
const { Pool } = require('pg');

async function main() {
  const [phone, newPassword, companyId] = process.argv.slice(2);
  if (!phone || !newPassword) {
    console.error('Uso: node scripts/reset_password.js <telefono> <nueva_contraseña> [company_id]');
    process.exit(1);
  }
  const pool = new Pool({ connectionString: process.env.DATABASE_URL });
  try {
    const params = [phone];
    let sql = `SELECT u.id, u.full_name, u.role, u.company_id, c.name AS company
               FROM users u JOIN companies c ON c.id = u.company_id
               WHERE u.phone = $1 AND u.deleted_at IS NULL`;
    if (companyId) {
      params.push(companyId);
      sql += ' AND u.company_id = $2';
    }
    const { rows } = await pool.query(sql, params);
    if (rows.length === 0) {
      console.error('No se encontró ningún usuario con ese teléfono.');
      process.exit(1);
    }
    if (rows.length > 1) {
      console.error('Ese teléfono existe en varias empresas. Repite indicando company_id:');
      rows.forEach((r) => console.error(`  company_id=${r.company_id}  ${r.company}  (${r.full_name}, ${r.role})`));
      process.exit(1);
    }
    const user = rows[0];
    const hash = await bcrypt.hash(newPassword, 10);
    await pool.query('UPDATE users SET password_hash = $1, updated_at = now() WHERE id = $2', [hash, user.id]);
    console.log(`Contraseña cambiada para ${user.full_name} (${user.role}) en ${user.company}.`);
  } finally {
    await pool.end();
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
