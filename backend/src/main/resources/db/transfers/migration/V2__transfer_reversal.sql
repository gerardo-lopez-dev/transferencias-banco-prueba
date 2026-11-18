-- Reversal of a transfer (RFC-006): the transfer stays, its state goes from COMPLETADA to REVERSADA and it records who
-- reversed it and when. The money is returned with two NEW ledger entries (counter-entries), never by changing the old ones.
-- Rows from RFC-005 stay valid: the new columns are NULL and none of them is REVERSADA with data missing.

ALTER TABLE transfers.tbq_transfers ADD
	reversed_at     DATETIME2(3)  NULL,
	reversed_by     NVARCHAR(50)  NULL,      -- username of the operator (from the token)
	reversal_reason NVARCHAR(140) NULL;
GO

-- A REVERSADA transfer always says when and by whom; any other state has no reversal data at all.
ALTER TABLE transfers.tbq_transfers ADD CONSTRAINT ck_tbq_transfers_reversal CHECK (
	(status = 'REVERSADA' AND reversed_at IS NOT NULL AND reversed_by IS NOT NULL)
	OR (status <> 'REVERSADA' AND reversed_at IS NULL AND reversed_by IS NULL AND reversal_reason IS NULL)
);
GO

-- The two listings: the operator's window (by completion date) and the customer's own transfers (newest first).
CREATE INDEX ix_tbq_transfers_completed_at ON transfers.tbq_transfers (completed_at DESC, id DESC);
CREATE INDEX ix_tbq_transfers_customer_created ON transfers.tbq_transfers (customer_id, created_at DESC, id DESC);
