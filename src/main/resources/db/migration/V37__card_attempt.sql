-- Intento de cobro con tarjeta enviado al proveedor y sin resultado definitivo. Nuvei no tiene clave de idempotencia: mientras el intento esté
-- pendiente no se envía otro, para no cobrar dos veces. La referencia permite consultar el resultado si el webhook no llega.
ALTER TABLE payments.payment
    ADD COLUMN card_attempt_at        timestamptz,
    ADD COLUMN card_attempt_reference text;
