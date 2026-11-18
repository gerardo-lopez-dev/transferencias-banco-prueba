-- Makes the ledger append-only: any UPDATE or DELETE is rejected, whoever runs it (CONSTITUTION §I.3).
-- A correction is a new entry (a counter-entry), never a change.
-- Kept in its own script because CREATE TRIGGER must be the first statement of a T-SQL batch
-- and Flyway sends each script as one batch.

CREATE TRIGGER accounts.tr_tbq_ledger_entries_immutable
ON accounts.tbq_ledger_entries
INSTEAD OF UPDATE, DELETE
AS
BEGIN
	THROW 51001, 'ledger entries are append-only', 1;
END;
