package retail.service;

/** Weights of the multi-factor priority score (sum to 1). */
public record ScoringWeights(double deadline, double cover, double manual, double demand, double aging) {
    public static ScoringWeights defaults() { return new ScoringWeights(0.30, 0.30, 0.15, 0.15, 0.10); }
}
