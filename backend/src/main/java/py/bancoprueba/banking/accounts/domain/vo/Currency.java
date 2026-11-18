package py.bancoprueba.banking.accounts.domain.vo;

/** Currency of an account, with the number of decimals its amounts have (RF4). */
public enum Currency {

	PYG(0), USD(2);

	private final int scale;

	Currency(int scale) {
		this.scale = scale;
	}

	public int scale() {
		return scale;
	}

}
