-- Una factura anulada (p. ej. por un reembolso total) libera su (organización, app, período): se puede volver a cobrar.
ALTER TABLE billing.invoice DROP CONSTRAINT invoice_org_app_period_uq;
CREATE UNIQUE INDEX invoice_org_app_period_live_uq ON billing.invoice (organization_id, app_key, period) WHERE status <> 'VOID';
