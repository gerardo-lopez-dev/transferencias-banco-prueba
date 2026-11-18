-- Accounts schema: bank accounts with an exact decimal balance (HU-03.1).
-- The database also protects the money rules, in case the code has a bug: no negative balance (CONSTITUTION §I.5)
-- and no decimals beyond the currency scale (RF4).

CREATE TABLE accounts.tbq_accounts (
	id             UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_accounts PRIMARY KEY,
	customer_id    UNIQUEIDENTIFIER NOT NULL
		CONSTRAINT fk_tbq_accounts_customer REFERENCES authentication.tbq_customers (id),
	account_number VARCHAR(20)      NOT NULL CONSTRAINT uq_tbq_accounts_number UNIQUE,
	currency       CHAR(3)          NOT NULL CONSTRAINT ck_tbq_accounts_currency CHECK (currency IN ('PYG', 'USD')),
	balance        DECIMAL(19, 4)   NOT NULL CONSTRAINT ck_tbq_accounts_balance CHECK (balance >= 0),
	status         VARCHAR(10)      NOT NULL CONSTRAINT ck_tbq_accounts_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
	version        ROWVERSION       NOT NULL,
	created_at     DATETIME2(3)     NOT NULL CONSTRAINT df_tbq_accounts_created_at DEFAULT SYSUTCDATETIME(),
	-- PYG has no decimals, USD has at most 2 (RF4): the database also refuses a wrong scale.
	CONSTRAINT ck_tbq_accounts_scale CHECK (
		(currency = 'PYG' AND balance = ROUND(balance, 0))
		OR (currency = 'USD' AND balance = ROUND(balance, 2))
	)
);

CREATE INDEX ix_tbq_accounts_customer ON accounts.tbq_accounts (customer_id);
