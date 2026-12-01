package com.cinematch.recommender;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/** Small numeric helpers shared by the models. */
public final class RatingMath {

    /** How many "global average" votes a user's mean is blended with (see {@link #shrunkMean}). */
    public static final double USER_MEAN_PRIOR_VOTES = 3.0;

    private RatingMath() {
    }

    public static double mean(Collection<Double> values) {
        if (values.isEmpty()) {
            return 0.0;
        }
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        return sum / values.size();
    }

    /**
     * A user's mean rating, pulled toward the global mean when they have rated little:
     * {@code (Σ ratings + k · globalMean) / (n + k)}.
     * <p>
     * Why: a new user who rated three favourites 5★ has a plain mean of 5.0, so every
     * deviation (rating − mean) would be 0 and they would look like they have no taste at all.
     * With k = 3 and globalMean = 3.5 their mean becomes 4.25, and the 5★ ratings count as "liked".
     */
    public static double shrunkMean(Collection<Double> values, double globalMean, double priorVotes) {
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        return (sum + priorVotes * globalMean) / (values.size() + priorVotes);
    }

    /** Clamp to 0.5–5 and round to the nearest half star. */
    public static double toHalfStars(double score) {
        double clamped = clamp(score, 0.5, 5.0);
        return Math.round(clamped * 2) / 2.0;
    }

    public static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Rescales scores linearly to 0..1 (lowest → 0, highest → 1) so that scores from different models
     * — predicted stars, cosine similarities, Bayesian averages — can be added together fairly.
     */
    public static <K> Map<K, Double> minMaxNormalize(Map<K, Double> scores) {
        Map<K, Double> normalized = new HashMap<>(scores.size() * 2);
        if (scores.isEmpty()) {
            return normalized;
        }
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (double v : scores.values()) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        double range = max - min;
        for (Map.Entry<K, Double> e : scores.entrySet()) {
            normalized.put(e.getKey(), range < 1e-12 ? 0.0 : (e.getValue() - min) / range);
        }
        return normalized;
    }
}
