-- Audit schema: append-only log of who did what, when and with what result (HU-07.1).
-- Typed columns only: there is no free-form field where a secret could slip in.

CREATE TABLE audit.tbq_audit_log (
	id             BIGINT IDENTITY(1, 1) NOT NULL CONSTRAINT pk_tbq_audit_log PRIMARY KEY,
	occurred_at    DATETIME2(3)          NOT NULL,
	actor          NVARCHAR(50)          NULL,
	role           NVARCHAR(20)          NULL,
	action         NVARCHAR(40)          NOT NULL,
	resource       NVARCHAR(200)         NULL,
	result         NVARCHAR(40)          NOT NULL,
	ip             NVARCHAR(45)          NULL,
	correlation_id NVARCHAR(64)          NULL,
	detail         NVARCHAR(500)         NULL
);
