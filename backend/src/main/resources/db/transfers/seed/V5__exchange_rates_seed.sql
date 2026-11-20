-- Fictitious exchange rate (RFC-012): PYG per 1 USD, bank buys at 7300 and sells at 7400.
-- valid_from is UTC: 2026-01-01T03:00:00Z is 00:00 of 01/01/2026 in Paraguay (America/Asuncion, UTC-3).
-- There is no rate in prod (the seed does not run there, ADR-017): treasury loads the first one.

INSERT INTO transfers.tbq_exchange_rates (id, base_currency, quote_currency, buy_rate, sell_rate, valid_from, created_at) VALUES
	('dddddddd-0000-0000-0000-000000000001', 'USD', 'PYG', 7300, 7400, '2026-01-01T03:00:00', '2026-01-01T03:00:00');
