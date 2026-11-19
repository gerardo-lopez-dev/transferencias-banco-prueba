-- Login throttling state (HU-02.4): consecutive failures and the end of the wait. Not an accounting record, so it is updated in place.

ALTER TABLE authentication.tbq_users ADD
	failed_logins INT          NOT NULL CONSTRAINT df_tbq_users_failed_logins DEFAULT 0
	                           CONSTRAINT ck_tbq_users_failed_logins CHECK (failed_logins >= 0),
	locked_until  DATETIME2(3) NULL;   -- UTC; NULL or in the past means not waiting
