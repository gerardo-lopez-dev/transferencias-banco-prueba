package py.bancoprueba.banking.claims.framework.adapters.output.rules;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import py.bancoprueba.banking.claims.application.ports.output.FallbackClaimClassifier;
import py.bancoprueba.banking.claims.domain.vo.Category;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;
import py.bancoprueba.banking.claims.domain.vo.Priority;

/**
 * Keyword rules (RF9 (c)): the same text always gives the same answer, with no network. Matching ignores case and
 * accents, and a keyword matches from the start of a word ({@code estaf} matches «estafa» and «estafaron»). The
 * first category with a hit wins, in this order: FRAUDE, TARJETA, TRANSFERENCIA, CUENTA; with no hit, OTRO.
 * The summary is made of the first sentences of the <em>masked</em> text, up to 200 characters.
 */
public class RuleBasedClaimClassifier implements FallbackClaimClassifier {

	private record Rule(Category category, Pattern keywords) {
	}

	private static final List<Rule> RULES = List.of(
			rule(Category.FRAUDE, "no reconozco", "no autorice", "no autoriz", "sin autorizacion", "sin mi autorizacion",
					"robo", "robaron", "robar", "estaf", "hackearon", "hackeo", "phishing", "fraude", "clonaron", "suplant"),
			rule(Category.TARJETA, "tarjeta", "plastico", "cajero", "debito automatico"),
			rule(Category.TRANSFERENCIA, "transferencia", "transferi", "transfer", "no llego", "destinatario"),
			rule(Category.CUENTA, "cuenta", "saldo", "bloquead", "clave", "acceso"));

	private static final Pattern URGENT = keywords("urgente", "me debitaron", "dos veces");

	/** The spaces after a «.», «!» or «?»: splitting there keeps the punctuation with its sentence. */
	private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+");

	private static final int ELLIPSIS_ROOM = 1;

	@Override
	public ClaimClassification classify(MaskedClaimText text) {
		String normalized = normalize(text.value());
		Category category = RULES.stream()
			.filter(rule -> rule.keywords().matcher(normalized).find())
			.map(Rule::category)
			.findFirst()
			.orElse(Category.OTRO);
		return new ClaimClassification(category, priorityOf(category, normalized), summaryOf(text.value()));
	}

	@Override
	public ClassificationSource source() {
		return ClassificationSource.RULES;
	}

	private static Priority priorityOf(Category category, String normalizedText) {
		if (category == Category.FRAUDE || URGENT.matcher(normalizedText).find()) {
			return Priority.ALTA;
		}
		return switch (category) {
			case TARJETA, TRANSFERENCIA -> Priority.MEDIA;
			case FRAUDE, CUENTA, OTRO -> Priority.BAJA;
		};
	}

	/** The first sentences that fit in 200 characters; if the first one alone is longer, it is cut at a word with «…». */
	private static String summaryOf(String maskedText) {
		// Control characters (line breaks, tabs) become spaces, and runs of spaces become one.
		String clean = maskedText.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
		int max = ClaimClassification.SUMMARY_MAX_LENGTH;
		StringBuilder summary = new StringBuilder();
		for (String sentence : SENTENCE_END.split(clean)) {
			int length = summary.isEmpty() ? sentence.length() : summary.length() + 1 + sentence.length();
			if (length > max) {
				break;
			}
			if (!summary.isEmpty()) {
				summary.append(' ');
			}
			summary.append(sentence);
		}
		if (!summary.isEmpty()) {
			return summary.toString();
		}
		String cut = clean.substring(0, Math.min(clean.length(), max - ELLIPSIS_ROOM));
		int lastSpace = cut.lastIndexOf(' ');
		if (clean.length() > max - ELLIPSIS_ROOM && lastSpace > 0) {
			cut = cut.substring(0, lastSpace);
		}
		return clean.length() > max - ELLIPSIS_ROOM ? cut + "…" : cut;
	}

	private static Rule rule(Category category, String... keywords) {
		return new Rule(category, keywords(keywords));
	}

	/**
	 * Any of the keywords at the start of a word: {@code \b} makes «bloquead» match «bloqueada» but not «desbloqueado».
	 * The keywords are constants of this class (never user input), lowercase and without accents, like
	 * {@link #normalize}.
	 */
	private static Pattern keywords(String... keywords) {
		return Pattern.compile("\\b(?:" + String.join("|", keywords) + ")");
	}

	/** Lowercase without accents: NFD splits «á» into «a» plus an accent mark, and {@code \p{M}} removes the marks. */
	private static String normalize(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
	}

}
