-- Comprobante de pago al cliente (requisito de Nuvei): correo del pagador, código de autorización del proveedor y marca de envío.
-- payer_email es un dato personal: se informa solo para enviar el comprobante y lo cubre la política de privacidad existente.
ALTER TABLE payments.payment
    ADD COLUMN payer_email        text,
    ADD COLUMN authorization_code text,
    ADD COLUMN receipt_sent_at    timestamptz;

CREATE INDEX payment_receipt_pending ON payments.payment (settled_at)
    WHERE receipt_sent_at IS NULL AND status = 'SUCCEEDED' AND payer_email IS NOT NULL;
