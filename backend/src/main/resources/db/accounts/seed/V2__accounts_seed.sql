-- Fictitious seed data: account numbers are made up. Customers come from the authentication seed.
-- The inactive account lets EP-05 test that a transfer to an inactive account is refused.

INSERT INTO accounts.tbq_accounts (id, customer_id, account_number, currency, balance, status) VALUES
	('cccccccc-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111', '1000001234', 'PYG', 15000000, 'ACTIVE'),
	('cccccccc-0000-0000-0000-000000000002', '11111111-1111-1111-1111-111111111111', '1000005678', 'USD', 2500.00, 'ACTIVE'),
	('cccccccc-0000-0000-0000-000000000003', '22222222-2222-2222-2222-222222222222', '2000004321', 'PYG', 8000000, 'ACTIVE'),
	('cccccccc-0000-0000-0000-000000000004', '22222222-2222-2222-2222-222222222222', '2000008765', 'USD', 1000.00, 'ACTIVE'),
	('cccccccc-0000-0000-0000-000000000005', '22222222-2222-2222-2222-222222222222', '2000009999', 'PYG', 0, 'INACTIVE');
