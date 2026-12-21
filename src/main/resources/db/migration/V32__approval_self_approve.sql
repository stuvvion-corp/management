-- La autoaprobación de un super admin (audited as approval.self_approve) inserta la solicitud ya APROBADA por quien la pide.
-- Se mantiene cuatro ojos para toda decisión normal; la excepción queda marcada explícitamente en decision_note.
ALTER TABLE approvals.approval_request DROP CONSTRAINT approval_four_eyes;
ALTER TABLE approvals.approval_request ADD CONSTRAINT approval_four_eyes CHECK (
    decided_by IS NULL OR status IN ('CANCELED','EXPIRED','CONSUMED') OR decided_by <> requested_by
    OR COALESCE(decision_note, '') = 'self-approved by super admin');
