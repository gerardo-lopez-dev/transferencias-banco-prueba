-- Makes the audit log append-only: any UPDATE or DELETE is rejected, whoever runs it (HU-07.1).
-- Kept in its own script because CREATE TRIGGER must be the first statement of a T-SQL batch
-- and Flyway sends each script as one batch.

CREATE TRIGGER audit.tr_tbq_audit_log_immutable
ON audit.tbq_audit_log
INSTEAD OF UPDATE, DELETE
AS
BEGIN
	THROW 51000, 'audit log is append-only', 1;
END;
