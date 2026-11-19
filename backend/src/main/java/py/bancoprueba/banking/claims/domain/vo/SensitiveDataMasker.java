package py.bancoprueba.banking.claims.domain.vo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces personal data with markers before any classifier sees the text (RF9 (a), D2). It is plain Java.
 *
 * <p>The rules run in this order, because the longer and more specific patterns must go before the short ones:
 * email, card, phone, account, identity document. When in doubt it masks too much: a masked amount does not change
 * the category. The exceptions are amounts with a currency ({@code Gs 1.500.000}, {@code USD 250.00},
 * {@code 2 millones de guaraníes}), dates and times, which stay as they are.
 *
 * <p>Limit: it is a set of formats, not a detector. A format nobody foresaw can pass.
 */
public final class SensitiveDataMasker {

	public static final String EMAIL = "[CORREO]";

	public static final String CARD = "[TARJETA]";

	public static final String PHONE = "[TELEFONO]";

	public static final String ACCOUNT = "[CUENTA]";

	public static final String DOCUMENT = "[DOCUMENTO]";

	/** {@code name@domain.tld}: letters, digits and {@code _ . + -} before the «@», and at least one dot after it. */
	private static final Pattern EMAIL_PATTERN = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");

	/** 13 to 19 digits, with one space or hyphen allowed between digits. */
	private static final Pattern CARD_PATTERN = Pattern.compile("(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)");

	/** Paraguayan mobile: {@code 09xx xxx xxx} or {@code +595 9xx xxx xxx}, with optional separators. */
	private static final Pattern PHONE_PATTERN = Pattern
		.compile("(?<![\\d+])(?:\\+595[ .-]?|0)9\\d{2}[ .-]?\\d{3}[ .-]?\\d{3}(?!\\d)");

	/** 8 to 20 digits in a row, like an {@code AccountNumber}. */
	private static final Pattern ACCOUNT_PATTERN = Pattern.compile("(?<!\\d)\\d{8,20}(?!\\d)");

	/** The number after «CI», «C.I.» or «cédula» (and words like «es» or «número»). Group 1 is the number. */
	private static final Pattern PREFIXED_DOCUMENT_PATTERN = Pattern.compile(
			"(?iu)(?<![\\p{L}\\d])(?:C\\.?\\s?I\\.?|c[eé]dula)(?:[\\s:]+(?:de identidad|es|es el|n[uú]mero|nro\\.?|n[°º]\\.?))*[\\s:]*(\\d+(?:\\.\\d+)*)");

	/** 5 to 8 digits, with optional thousands dots ({@code 4.567.890}). */
	private static final Pattern DOCUMENT_PATTERN = Pattern
		.compile("(?<![\\d.,])(?:\\d{5,8}|\\d{2,3}\\.\\d{3}|\\d{1,2}(?:\\.\\d{3}){2})(?!\\d|[.,]\\d)");

	/** Amounts with a currency, dates and times: never masked. */
	private static final List<Pattern> PROTECTED_PATTERNS = List.of(
			// Currency before the number: «Gs. 1.500.000», «PYG 500», «USD 20,50», «$ 100».
			Pattern.compile("(?iu)(?<![\\p{L}])(?:gs|pyg|usd)\\.?\\s*\\d+(?:[.,]\\d+)*|\\$\\s*\\d+(?:[.,]\\d+)*"),
			// Currency after the number, in words: «1.500.000 guaraníes», «2 millones guaranies», «50 dólares».
			Pattern.compile("(?iu)\\d+(?:[.,]\\d+)*(?:\\s+(?:mil|millones|millón|millon))?\\s*(?:guaran[ií]es|d[oó]lares)"),
			// Date dd/mm/yyyy or dd-mm-yy: «18/11/2026», «1-2-26».
			Pattern.compile("(?<!\\d)\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}(?!\\d)"),
			// ISO date: «2026-11-18».
			Pattern.compile("(?<!\\d)\\d{4}-\\d{2}-\\d{2}(?!\\d)"),
			// Time: «14:30», «9:05:12».
			Pattern.compile("(?<!\\d)\\d{1,2}:\\d{2}(?::\\d{2})?(?!\\d)"));

	public MaskedClaimText mask(ClaimText text) {
		String masked = replaceAll(text.value(), EMAIL_PATTERN, 0, EMAIL);
		masked = replaceAll(masked, CARD_PATTERN, 0, CARD);
		masked = replaceAll(masked, PHONE_PATTERN, 0, PHONE);
		masked = replaceAll(masked, ACCOUNT_PATTERN, 0, ACCOUNT);
		masked = replaceAll(masked, PREFIXED_DOCUMENT_PATTERN, 1, DOCUMENT);
		masked = replaceAll(masked, DOCUMENT_PATTERN, 0, DOCUMENT);
		return new MaskedClaimText(masked);
	}

	/** Replaces {@code group} of every match that does not touch a protected span. */
	private static String replaceAll(String text, Pattern pattern, int group, String marker) {
		List<int[]> protectedSpans = protectedSpans(text);
		Matcher matcher = pattern.matcher(text);
		StringBuilder result = new StringBuilder(text.length());
		int last = 0;
		while (matcher.find()) {
			int start = matcher.start(group);
			int end = matcher.end(group);
			if (overlaps(protectedSpans, start, end)) {
				continue;
			}
			result.append(text, last, start).append(marker);
			last = end;
		}
		return result.append(text, last, text.length()).toString();
	}

	private static List<int[]> protectedSpans(String text) {
		List<int[]> spans = new ArrayList<>();
		for (Pattern pattern : PROTECTED_PATTERNS) {
			Matcher matcher = pattern.matcher(text);
			while (matcher.find()) {
				spans.add(new int[] { matcher.start(), matcher.end() });
			}
		}
		return spans;
	}

	private static boolean overlaps(List<int[]> spans, int start, int end) {
		return spans.stream().anyMatch(span -> start < span[1] && span[0] < end);
	}

}
