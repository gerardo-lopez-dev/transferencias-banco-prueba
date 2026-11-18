-- Ledger entries: every debit and credit of an account, with the balance after it (HU-04.1).
-- Each entry has a positive amount and a type (DEBIT or CREDIT), never a signed amount.
-- The table is append-only: V3_1 adds the trigger that rejects UPDATE and DELETE (CONSTITUTION §I.3).

CREATE TABLE accounts.tbq_ledger_entries (
	id                      UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_ledger_entries PRIMARY KEY,
	account_id              UNIQUEIDENTIFIER NOT NULL
		CONSTRAINT fk_tbq_ledger_entries_account REFERENCES accounts.tbq_accounts (id),
	type                    VARCHAR(6)       NOT NULL
		CONSTRAINT ck_tbq_ledger_entries_type CHECK (type IN ('DEBIT', 'CREDIT')),
	amount                  DECIMAL(19, 4)   NOT NULL CONSTRAINT ck_tbq_ledger_entries_amount CHECK (amount > 0),
	balance_after           DECIMAL(19, 4)   NOT NULL CONSTRAINT ck_tbq_ledger_entries_balance CHECK (balance_after >= 0),
	description             NVARCHAR(140)    NOT NULL,
	counterparty_account_id UNIQUEIDENTIFIER NULL
		CONSTRAINT fk_tbq_ledger_entries_counterparty REFERENCES accounts.tbq_accounts (id),
	-- No FK: tbq_transfers lives in a later module (CONSTITUTION §III.5). EP-05 decides how to link it.
	transfer_id             UNIQUEIDENTIFIER NULL,
	occurred_at             DATETIME2(3)     NOT NULL,
	created_at              DATETIME2(3)     NOT NULL
		CONSTRAINT df_tbq_ledger_entries_created_at DEFAULT SYSUTCDATETIME()
);

-- Serves the filter by account and date and the descending order without sorting in memory.
CREATE INDEX ix_tbq_ledger_entries_account_date
	ON accounts.tbq_ledger_entries (account_id, occurred_at DESC, id DESC);
