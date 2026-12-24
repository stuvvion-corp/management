-- Una factura pagada se puede anular (reembolso total, reverso en la pasarela o anulación manual). La guarda de V8 lo
-- impedía en la base aunque el dominio ya lo permitía. Los importes siguen congelados y VOID sigue siendo final.
CREATE OR REPLACE FUNCTION billing.guard_invoice() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'DRAFT' AND (NEW.total_minor <> OLD.total_minor OR NEW.currency <> OLD.currency) THEN
        RAISE EXCEPTION 'invoice amounts are frozen once issued';
    END IF;
    IF OLD.status = NEW.status THEN
        RETURN NEW;
    END IF;
    IF NOT ((OLD.status = 'DRAFT'  AND NEW.status IN ('ISSUED', 'VOID')) OR
            (OLD.status = 'ISSUED' AND NEW.status IN ('PAID', 'VOID')) OR
            (OLD.status = 'PAID'   AND NEW.status = 'VOID')) THEN
        RAISE EXCEPTION 'illegal invoice transition % -> %', OLD.status, NEW.status;
    END IF;
    RETURN NEW;
END
$$;
