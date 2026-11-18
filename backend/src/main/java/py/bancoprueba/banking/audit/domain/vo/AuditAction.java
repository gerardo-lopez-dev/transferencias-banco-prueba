package py.bancoprueba.banking.audit.domain.vo;

/** What happened. New actions are added as new modules start auditing their operations. */
public enum AuditAction {

	LOGIN_SUCCEEDED,

	LOGIN_FAILED,

	ACCESS_DENIED,

	/** A customer asked for an account that is not theirs. */
	ACCOUNT_ACCESS_DENIED

}
