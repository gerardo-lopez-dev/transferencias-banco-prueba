package py.bancoprueba.banking.audit.domain.vo;

/** What happened. New actions are added as new modules start auditing their operations. */
public enum AuditAction {

	LOGIN_SUCCEEDED,

	LOGIN_FAILED,

	/** A login was refused only because the account is waiting after repeated failures (never with the password). */
	LOGIN_THROTTLED,

	ACCESS_DENIED,

	/** A customer asked for an account that is not theirs. */
	ACCOUNT_ACCESS_DENIED,

	/** A transfer moved the money. */
	TRANSFER_COMPLETED,

	/** A transfer was rejected by a business rule (the result says which). */
	TRANSFER_REJECTED,

	/** An operator reversed a transfer. */
	TRANSFER_REVERSED,

	/** A reversal was refused (the result says why: window, state, funds). */
	REVERSAL_REJECTED,

	/** A customer asked for a transfer that is not theirs. */
	TRANSFER_ACCESS_DENIED,

	/** A claim was classified (the result says by whom, the category and the priority; never the text). */
	CLAIM_CLASSIFIED

}
