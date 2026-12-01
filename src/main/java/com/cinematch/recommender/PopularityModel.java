package com.cinematch.recommender;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Non-personalized baseline: what everybody likes.
 * <p>
 * Ranking by plain average is broken — a movie with a single 5★ rating would beat The Godfather.
 * So we use the Bayesian (IMDb-style) weighted rating:
 * <pre>
 *     WR = v/(v+m) · R  +  m/(v+m) · C
 *     v = number of ratings, R = the movie's mean, C = global mean, m = prior votes (20)
 * </pre>
 * Every movie starts as if it had m average votes; real votes gradually override that.
 */
public final class PopularityModel {

    private final Map<Long, Double> weightedRating;
    private final Map<Long, Integer> ratingCount;
    private final List<Long> byWeightedRating;
    private final List<Long> byRatingCount;

    private PopularityModel(Map<Long, Double> weightedRating, Map<Long, Integer> ratingCount,
                            List<Long> byWeightedRating, List<Long> byRatingCount) {
        this.weightedRating = weightedRating;
        this.ratingCount = ratingCount;
        this.byWeightedRating = byWeightedRating;
        this.byRatingCount = byRatingCount;
    }

    public static PopularityModel train(Interactions data, int priorVotes) {
        double globalMean = data.globalMean();
        Map<Long, Double> weighted = new HashMap<>();
        Map<Long, Integer> counts = new HashMap<>();
        data.itemStats().forEach((movieId, stats) -> {
            double v = stats.count();
            double score = v / (v + priorVotes) * stats.mean() + priorVotes / (v + priorVotes) * globalMean;
            weighted.put(movieId, score);
            counts.put(movieId, stats.count());
        });

        List<Long> byWeighted = new ArrayList<>(weighted.keySet());
        byWeighted.sort(Comparator.comparingDouble((Long id) -> weighted.get(id)).reversed());
        List<Long> byCount = new ArrayList<>(counts.keySet());
        byCount.sort(Comparator.comparingInt((Long id) -> counts.get(id)).reversed());

        return new PopularityModel(Collections.unmodifiableMap(weighted), Collections.unmodifiableMap(counts),
                List.copyOf(byWeighted), List.copyOf(byCount));
    }

    public double weightedRating(long movieId) {
        return weightedRating.getOrDefault(movieId, 0.0);
    }

    public int ratingCount(long movieId) {
        return ratingCount.getOrDefault(movieId, 0);
    }

    /** All movies, best Bayesian rating first. */
    public List<Long> topRated() {
        return byWeightedRating;
    }

    /** All movies, most rated first. */
    public List<Long> mostPopular() {
        return byRatingCount;
    }
}
