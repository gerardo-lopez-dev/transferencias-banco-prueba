package py.bancoprueba.banking.claims.application.ports.output;

/**
 * The classifier used when the primary one fails (RF9 (c)). It has to be local and total: no network, and it never
 * throws for a text that passed the masker. It is a separate type so the container can tell the two apart.
 */
public interface FallbackClaimClassifier extends ClaimClassifier {
}
