-- Transactional outbox (RFC-008, ADR-026): the event of a completed or reversed transfer is written in the SAME
-- transaction as the money, so there is never a debit without its event. A relay publishes it later, with retries.
-- The row is never deleted: it is marked PUBLISHED (or FAILED when the retries run out).

CREATE TABLE transfers.tbq_outbox (
	id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_outbox PRIMARY KEY,  -- event id
	aggregate_id    UNIQUEIDENTIFIER NOT NULL,                                       -- transfer id
	event_type      VARCHAR(40)      NOT NULL CONSTRAINT ck_tbq_outbox_type
	                    CHECK (event_type IN ('TRANSFER_COMPLETED', 'TRANSFER_REVERSED')),
	payload         NVARCHAR(MAX)    NOT NULL,       -- JSON, masked numbers only
	status          VARCHAR(10)      NOT NULL CONSTRAINT ck_tbq_outbox_status
	                    CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
	attempts        INT              NOT NULL CONSTRAINT df_tbq_outbox_attempts DEFAULT 0,
	next_attempt_at DATETIME2(3)     NOT NULL,
	last_error      VARCHAR(200)     NULL,           -- exception type only, never data
	created_at      DATETIME2(3)     NOT NULL,
	published_at    DATETIME2(3)     NULL
);
GO

-- The relay's query: the due PENDING events, oldest first.
CREATE INDEX ix_tbq_outbox_pending ON transfers.tbq_outbox (status, next_attempt_at) INCLUDE (created_at);
GO
