-- Notifications schema (RFC-008): the idempotent consumer of the transfer events and the notices of the customers.
-- Foreign keys go only to earlier modules (authentication). The event id is NOT a foreign key to transfers.tbq_outbox:
-- the consumer knows the event contract, not the tables of the producer.

CREATE TABLE notifications.tbq_processed_events (
	event_id     UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_processed_events PRIMARY KEY,
	processed_at DATETIME2(3)     NOT NULL
);
GO

CREATE TABLE notifications.tbq_notifications (
	id          UNIQUEIDENTIFIER NOT NULL CONSTRAINT pk_tbq_notifications PRIMARY KEY,
	customer_id UNIQUEIDENTIFIER NOT NULL CONSTRAINT fk_tbq_notifications_customer
	                REFERENCES authentication.tbq_customers (id),
	event_id    UNIQUEIDENTIFIER NOT NULL,
	message     NVARCHAR(200)    NOT NULL,
	created_at  DATETIME2(3)     NOT NULL
);
GO

CREATE INDEX ix_tbq_notifications_customer ON notifications.tbq_notifications (customer_id, created_at DESC);
GO
