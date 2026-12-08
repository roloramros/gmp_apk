-- Cotizaciones previas (no ligadas a un trabajo). Compartidas por toda la
-- empresa: admin y comercial las ven todas; el comercial solo edita/borra
-- las que creó, el admin cualquiera. Los materiales van en `items` (JSONB),
-- igual que los apuntes, porque siempre se guardan como documento completo.
CREATE TABLE IF NOT EXISTS quotes (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE,
  company_id BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
  created_by BIGINT NULL REFERENCES users(id) ON DELETE SET NULL,
  title TEXT NOT NULL DEFAULT '',
  client_name TEXT NOT NULL DEFAULT '',
  client_ci TEXT NULL,
  client_phone TEXT NULL,
  address TEXT NULL,
  notes TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'draft' CHECK (status IN ('draft','sent')),
  items JSONB NOT NULL DEFAULT '[]'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  deleted_at TIMESTAMPTZ NULL
);

CREATE INDEX IF NOT EXISTS idx_quotes_company_updated ON quotes(company_id, updated_at);
