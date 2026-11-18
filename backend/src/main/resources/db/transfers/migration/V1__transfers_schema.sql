-- Transfers schema (RFC-005): the transfer with its state machine, the idempotency keys and the daily usage.
-- tbq_transfers is NOT append-only: a transfer is born PENDIENTE and ends COMPLETADA or RECHAZADA.
-- The money lives in the append-only ledger of the accounts module; this module only records the request.

CREATE TABLE transfers.tbq_transfers (
	id                     UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_transfers PRIMARY KEY,
	customer_id            UNIQUEIDENTIFIER NOT NULL,
	source_account_id      UNIQUEIDENTIFIER NOT NULL
		CONSTRAINT fk_tbq_transfers_source REFERENCES accounts.tbq_accounts (id),
	destination_account_id UNIQUEIDENTIFIER NULL
		CONSTRAINT fk_tbq_transfers_destination REFERENCES accounts.tbq_accounts (id),
	-- Lets the API show ****1234 even when the destination does not exist.
	destination_last4      CHAR(4)          NOT NULL,
	amount                 DECIMAL(19, 4)   NOT NULL CONSTRAINT ck_tbq_transfers_amount CHECK (amount > 0),
	currency               CHAR(3)          NOT NULL CONSTRAINT ck_tbq_transfers_currency CHECK (currency IN ('PYG', 'USD')),
	description            NVARCHAR(140)    NULL,
	status                 VARCHAR(12)      NOT NULL CONSTRAINT ck_tbq_transfers_status
		CHECK (status IN ('PENDIENTE', 'COMPLETADA', 'RECHAZADA', 'REVERSADA')),
	rejection_reason       VARCHAR(40)      NULL,
	created_at             DATETIME2(3)     NOT NULL,
	completed_at           DATETIME2(3)     NULL,
	-- A RECHAZADA always has a reason, and only a RECHAZADA has one.
	CONSTRAINT ck_tbq_transfers_reason CHECK (
		(status = 'RECHAZADA' AND rejection_reason IS NOT NULL)
		OR (status <> 'RECHAZADA' AND rejection_reason IS NULL)
	)
);

CREATE INDEX ix_tbq_transfers_customer_day ON transfers.tbq_transfers (customer_id, currency, status, completed_at);

-- The key is unique per customer, not global: two customers can generate the same UUID without clashing.
CREATE TABLE transfers.tbq_idempotency_keys (
	customer_id     UNIQUEIDENTIFIER NOT NULL,
	idempotency_key UNIQUEIDENTIFIER NOT NULL,
	-- SHA-256 (hex) of the canonical body, to tell a repetition from a reuse of the key with another body.
	fingerprint     CHAR(64)         NOT NULL,
	transfer_id     UNIQUEIDENTIFIER NOT NULL
		CONSTRAINT fk_tbq_idem_transfer REFERENCES transfers.tbq_transfers (id),
	created_at      DATETIME2(3)     NOT NULL,
	CONSTRAINT pk_tbq_idempotency_keys PRIMARY KEY (customer_id, idempotency_key)
);

-- The row that is locked to serialize the daily limit per customer, currency and day (Paraguay time).
CREATE TABLE transfers.tbq_daily_usage (
	customer_id  UNIQUEIDENTIFIER NOT NULL,
	currency     CHAR(3)          NOT NULL,
	business_day DATE             NOT NULL,
	total        DECIMAL(19, 4)   NOT NULL CONSTRAINT ck_tbq_daily_usage_total CHECK (total >= 0),
	CONSTRAINT pk_tbq_daily_usage PRIMARY KEY (customer_id, currency, business_day)
);
