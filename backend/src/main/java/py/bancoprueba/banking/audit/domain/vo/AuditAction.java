package py.bancoprueba.banking.audit.domain.vo;

/** What happened. New actions are added as new modules start auditing their operations. */
public enum AuditAction {

	LOGIN_SUCCEEDED,

	LOGIN_FAILED,

	ACCESS_DENIED,

	/** A customer asked for an account that is not theirs. */
	ACCOUNT_ACCESS_DENIED,

	/** A transfer moved the money. */
	TRANSFER_COMPLETED,

	/** A transfer was rejected by a business rule (the result says which). */
	TRANSFER_REJECTED

}
