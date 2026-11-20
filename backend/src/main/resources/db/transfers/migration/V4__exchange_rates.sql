-- Exchange rates and the conversion of a transfer between currencies (RFC-012).
-- tbq_exchange_rates is append-only (the trigger is in V4_1): a new rate is a new row, never an UPDATE.
-- The rate is PYG per 1 USD. The bank BUYS dollars at buy_rate (customer sells USD) and SELLS them at sell_rate.

CREATE TABLE transfers.tbq_exchange_rates (
	id             UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_exchange_rates PRIMARY KEY,
	base_currency  CHAR(3)          NOT NULL,   -- 'USD'
	quote_currency CHAR(3)          NOT NULL,   -- 'PYG': the rate is PYG per 1 USD
	buy_rate       DECIMAL(19, 6)   NOT NULL,   -- the bank buys USD from the customer
	sell_rate      DECIMAL(19, 6)   NOT NULL,   -- the bank sells USD to the customer
	valid_from     DATETIME2(3)     NOT NULL,   -- UTC; a rate holds until a newer one is valid
	created_at     DATETIME2(3)     NOT NULL,
	CONSTRAINT ck_tbq_exchange_rates_pair CHECK (base_currency = 'USD' AND quote_currency = 'PYG'),
	CONSTRAINT ck_tbq_exchange_rates_values CHECK (buy_rate > 0 AND sell_rate >= buy_rate),
	CONSTRAINT uq_tbq_exchange_rates_from UNIQUE (base_currency, quote_currency, valid_from)
);
GO

-- The conversion applied to a transfer: the rate row, a snapshot of its value, the side and what was credited.
-- All NULL in the same currency, so rows from earlier RFCs stay valid without any backfill.
ALTER TABLE transfers.tbq_transfers ADD
	exchange_rate_id  UNIQUEIDENTIFIER NULL
		CONSTRAINT fk_tbq_transfers_rate REFERENCES transfers.tbq_exchange_rates (id),
	exchange_rate     DECIMAL(19, 6)   NULL,   -- snapshot of the rate used
	rate_side         VARCHAR(4)       NULL,   -- BUY | SELL
	credited_amount   DECIMAL(19, 4)   NULL,
	credited_currency CHAR(3)          NULL;
GO

-- All five columns or none; another currency than the debited one; a positive amount; and only a transfer that
-- moved money (COMPLETADA or REVERSADA) has a conversion.
ALTER TABLE transfers.tbq_transfers ADD CONSTRAINT ck_tbq_transfers_conversion CHECK (
	(exchange_rate_id IS NULL AND exchange_rate IS NULL AND rate_side IS NULL
		AND credited_amount IS NULL AND credited_currency IS NULL)
	OR (exchange_rate_id IS NOT NULL AND exchange_rate IS NOT NULL AND rate_side IS NOT NULL
		AND credited_amount IS NOT NULL AND credited_currency IS NOT NULL
		AND exchange_rate > 0
		AND rate_side IN ('BUY', 'SELL')
		AND credited_currency IN ('PYG', 'USD')
		AND credited_currency <> currency
		AND credited_amount > 0
		AND status IN ('COMPLETADA', 'REVERSADA'))
);
