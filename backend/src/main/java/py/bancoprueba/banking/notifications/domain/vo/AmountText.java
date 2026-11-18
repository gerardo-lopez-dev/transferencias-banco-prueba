package py.bancoprueba.banking.notifications.domain.vo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Writes an amount the way Paraguay does: dot for thousands, comma for decimals ({@code PYG 1.500.000},
 * {@code USD 2.500,00}). It works on the exact {@link BigDecimal} (never a double) and keeps the scale it is given.
 */
public final class AmountText {

	private AmountText() {
	}

	/** @param amount plain decimal text with the scale of its currency, for example {@code 2500.00} */
	public static String of(String currency, String amount) {
		BigDecimal value = new BigDecimal(amount);
		DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
		symbols.setGroupingSeparator('.');
		symbols.setDecimalSeparator(',');
		DecimalFormat format = new DecimalFormat("#,##0", symbols);
		format.setMinimumFractionDigits(Math.max(value.scale(), 0));
		format.setMaximumFractionDigits(Math.max(value.scale(), 0));
		format.setRoundingMode(RoundingMode.UNNECESSARY);
		return currency + " " + format.format(value);
	}

}
