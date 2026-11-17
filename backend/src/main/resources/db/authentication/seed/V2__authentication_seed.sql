-- Fictitious seed data. Test passwords are documented in the README; hashes are Argon2id (ADR-006).

INSERT INTO authentication.tbq_customers (id, name, document_number) VALUES
	('11111111-1111-1111-1111-111111111111', N'Ana Benítez', N'4567890'),
	('22222222-2222-2222-2222-222222222222', N'Carlos Duarte', N'5678901');

INSERT INTO authentication.tbq_users (id, username, password_hash, role, customer_id) VALUES
	('aaaaaaaa-0000-0000-0000-000000000001', N'cliente1', N'{argon2}$argon2id$v=19$m=19456,t=2,p=1$ydK36A7Js+UdT6RMP7nYDg$bZU84Vz9LqFpZru7uCfLGk3FQzPTgqKXY2i3iEbo2IM', 'CLIENTE', '11111111-1111-1111-1111-111111111111'),
	('aaaaaaaa-0000-0000-0000-000000000002', N'cliente2', N'{argon2}$argon2id$v=19$m=19456,t=2,p=1$F49rIpI7NPNOXhnlOHdNkg$8i/vvfRFLl/fg2cXAg1fTr1edSnjxgX0eNBlO35PP10', 'CLIENTE', '22222222-2222-2222-2222-222222222222'),
	('aaaaaaaa-0000-0000-0000-000000000003', N'operador1', N'{argon2}$argon2id$v=19$m=19456,t=2,p=1$NJX9OSJgTq5czMdBl8tiBA$dIvac8XcZlpmAFT9toCfF4NKZIK7ULsFjcpLnA04Doc', 'OPERADOR', NULL);
