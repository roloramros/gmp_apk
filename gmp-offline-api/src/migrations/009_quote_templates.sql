-- Plantillas de cotización (p.ej. "Kit split phase", "Kit monofásico"):
-- una lista fija de materiales que se carga en una cotización y después se
-- completa a mano. Las crea y edita solo el admin; admin y comercial las
-- usan. Los materiales van en `items` (JSONB, mismo formato que quotes).
CREATE TABLE IF NOT EXISTS quote_templates (
  id BIGSERIAL PRIMARY KEY,
  uuid UUID NOT NULL UNIQUE,
  company_id BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
  created_by BIGINT NULL REFERENCES users(id) ON DELETE SET NULL,
  name TEXT NOT NULL DEFAULT '',
  items JSONB NOT NULL DEFAULT '[]'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  deleted_at TIMESTAMPTZ NULL
);

CREATE INDEX IF NOT EXISTS idx_quote_templates_company_updated ON quote_templates(company_id, updated_at);
