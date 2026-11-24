-- Makes the exchange rates append-only: any UPDATE or DELETE is rejected, whoever runs it (CONSTITUTION §I.3).
-- A rate change is a new row with a later valid_from.
-- Kept in its own script because CREATE TRIGGER must be the first statement of a T-SQL batch
-- and Flyway sends each script as one batch.

CREATE TRIGGER transfers.tr_tbq_exchange_rates_immutable
ON transfers.tbq_exchange_rates
INSTEAD OF UPDATE, DELETE
AS
BEGIN
	THROW 51002, 'exchange rates are append-only', 1;
END;
