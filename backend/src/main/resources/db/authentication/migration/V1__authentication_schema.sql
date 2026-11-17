-- Authentication schema: customers and application users (CLIENTE / OPERADOR roles).

CREATE TABLE authentication.tbq_customers (
	id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_customers PRIMARY KEY,
	name            NVARCHAR(150)    NOT NULL,
	document_number NVARCHAR(20)     NOT NULL CONSTRAINT uq_tbq_customers_document UNIQUE,
	created_at      DATETIME2(3)     NOT NULL CONSTRAINT df_tbq_customers_created_at DEFAULT SYSUTCDATETIME()
);

CREATE TABLE authentication.tbq_users (
	id            UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_users PRIMARY KEY,
	username      NVARCHAR(50)     NOT NULL CONSTRAINT uq_tbq_users_username UNIQUE,
	password_hash NVARCHAR(255)    NOT NULL,
	role          NVARCHAR(20)     NOT NULL CONSTRAINT ck_tbq_users_role CHECK (role IN ('CLIENTE', 'OPERADOR')),
	customer_id   UNIQUEIDENTIFIER NULL CONSTRAINT fk_tbq_users_customer REFERENCES authentication.tbq_customers (id),
	active        BIT              NOT NULL CONSTRAINT df_tbq_users_active DEFAULT 1,
	created_at    DATETIME2(3)     NOT NULL CONSTRAINT df_tbq_users_created_at DEFAULT SYSUTCDATETIME(),
	CONSTRAINT ck_tbq_users_role_customer CHECK (
		(role = 'CLIENTE' AND customer_id IS NOT NULL)
		OR (role = 'OPERADOR' AND customer_id IS NULL)
	)
);
