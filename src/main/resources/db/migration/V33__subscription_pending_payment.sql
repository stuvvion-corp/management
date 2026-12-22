-- Suscripción contratada sin período de prueba que espera su primer pago. No da acceso ni se factura hasta confirmar el cobro.
ALTER TABLE entitlements.subscription DROP CONSTRAINT subscription_status_enum;
ALTER TABLE entitlements.subscription ADD CONSTRAINT subscription_status_enum CHECK (status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'SUSPENDED', 'CANCELED', 'PENDING_PAYMENT'));
ALTER TABLE entitlements.subscription_event DROP CONSTRAINT subscription_event_to_status;
ALTER TABLE entitlements.subscription_event ADD CONSTRAINT subscription_event_to_status CHECK (to_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'SUSPENDED', 'CANCELED', 'PENDING_PAYMENT'));
ALTER TABLE entitlements.subscription_event DROP CONSTRAINT subscription_event_from_status;
ALTER TABLE entitlements.subscription_event ADD CONSTRAINT subscription_event_from_status CHECK (from_status IS NULL OR from_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'SUSPENDED', 'CANCELED', 'PENDING_PAYMENT'));
