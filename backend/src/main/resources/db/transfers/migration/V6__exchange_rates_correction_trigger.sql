-- Relaxes the append-only rule of V4.1 (CONSTITUTION §I.3): a rate that no transfer has used yet can be
-- corrected (UPDATE) or removed (DELETE); a rate used by a transfer is evidence of what the customer was
-- charged and stays frozen. The new trigger rejects any UPDATE or DELETE that touches such a rate,
-- including an UPDATE that changes its id (the old id is in "deleted").
-- The trigger is AFTER, so the THROW aborts the statement and rolls back its whole transaction:
-- nothing is left half changed.
-- CREATE TRIGGER must be the first statement of a T-SQL batch, so GO (understood by Flyway) splits the batches.

DROP TRIGGER transfers.tr_tbq_exchange_rates_immutable;
GO

CREATE TRIGGER transfers.tr_tbq_exchange_rates_used_immutable
ON transfers.tbq_exchange_rates
AFTER UPDATE, DELETE
AS
BEGIN
	IF EXISTS (SELECT 1 FROM transfers.tbq_transfers t JOIN deleted d ON t.exchange_rate_id = d.id)
		THROW 51003, 'an exchange rate used by a transfer cannot be changed', 1;
END;
