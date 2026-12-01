package com.cinematch.recommender;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Blends the three models into one ranked list.
 *
 * <pre>
 *   score = w_cf · cf  +  w_content · content  +  w_pop · popularity        (each part scaled to 0..1)
 *
 *   α = min(1, ratings / 15)        how much we trust this user's own history
 *   w_cf      = 0.6 · α
 *   w_content = 0.3 + 0.3 · (1 − α)
 *   w_pop     = 0.1 + 0.3 · (1 − α)
 * </pre>
 * A brand-new user is served by content (their onboarding genres) and popularity; after ~15 ratings the
 * collaborative signal dominates. The part that contributed most to a movie's score becomes its reason.
 */
public final class HybridRecommender {

    /** Which model "won" a recommendation — decides the explanation text. */
    public enum Source { COLLABORATIVE, CONTENT, POPULAR }

    /** The single-model baselines plus the hybrid, compared in the Model Lab. */
    public enum Strategy {
        MOST_POPULAR("Most popular", "Same list for everyone: most-rated movies"),
        TOP_RATED("Top rated", "Same list for everyone: Bayesian average rating"),
        CONTENT("Content-based", "TF-IDF taste profile over genres, tags and decade"),
        COLLABORATIVE("Item-item CF", "Adjusted-cosine neighbours of the movies you rated"),
        HYBRID("Hybrid", "Weighted blend of the three, weights depend on how much you rated");

        private final String label;
        private final String description;

        Strategy(String label, String description) {
            this.label = label;
            this.description = description;
        }

        public String label() { return label; }
        public String description() { return description; }
    }

    /** Everything we know about the user at request time. */
    public record UserContext(Map<Long, Double> ratings, Set<Long> exclude, List<String> favoriteGenres) {
    }

    public record Recommendation(long movieId, double score, Source source, Long becauseMovieId,
                                 List<String> matchedFeatures, Double predictedRating) {
    }

    public record Weights(double collaborative, double content, double popularity) {

        public static final int RATINGS_FOR_FULL_TRUST = 15;

        public static Weights forUser(int ratingCount, boolean hasTasteProfile) {
            if (ratingCount == 0 && !hasTasteProfile) {
                return new Weights(0.0, 0.0, 1.0);
            }
            double alpha = Math.min(1.0, ratingCount / (double) RATINGS_FOR_FULL_TRUST);
            return new Weights(0.6 * alpha, 0.3 + 0.3 * (1 - alpha), 0.1 + 0.3 * (1 - alpha));
        }
    }

    private record Scored(long movieId, double score, Source source) {
    }

    /** How many top candidates each model nominates before blending. */
    private static final int CANDIDATES_PER_SOURCE = 300;

    private final ItemCfModel collaborative;
    private final ContentModel content;
    private final PopularityModel popularity;
    private final Set<Long> eligible;
    private final double globalMean;

    public HybridRecommender(ItemCfModel collaborative, ContentModel content, PopularityModel popularity,
                             Set<Long> eligible, double globalMean) {
        this.collaborative = collaborative;
        this.content = content;
        this.popularity = popularity;
        this.eligible = eligible;
        this.globalMean = globalMean;
    }

    public double userMean(UserContext user) {
        return RatingMath.shrunkMean(user.ratings().values(), globalMean, RatingMath.USER_MEAN_PRIOR_VOTES);
    }

    public List<Recommendation> recommend(UserContext user, int limit) {
        double userMean = userMean(user);
        Map<Long, ItemCfModel.CfScore> cf = collaborative.score(user.ratings(), userMean);
        Map<String, Double> taste = content.tasteProfile(user.ratings(), userMean, user.favoriteGenres());
        Weights w = Weights.forUser(user.ratings().size(), !taste.isEmpty());

        Set<Long> pool = allowedPool(user);
        Map<Long, Double> contentScores = content.scoreAll(taste, pool);

        // 1. Each model nominates candidates.
        Set<Long> candidates = new HashSet<>();
        for (Long id : cf.keySet()) {
            if (pool.contains(id)) {
                candidates.add(id);
            }
        }
        candidates.addAll(topKeys(contentScores, CANDIDATES_PER_SOURCE));
        popularity.topRated().stream().filter(pool::contains).limit(CANDIDATES_PER_SOURCE).forEach(candidates::add);

        // 2. Put the three kinds of score on the same 0..1 scale.
        Map<Long, Double> cfRaw = new HashMap<>();
        Map<Long, Double> contentRaw = new HashMap<>();
        Map<Long, Double> popularityRaw = new HashMap<>();
        for (Long id : candidates) {
            ItemCfModel.CfScore s = cf.get(id);
            cfRaw.put(id, s == null ? userMean : s.predictedRating()); // no evidence = neutral prediction
            contentRaw.put(id, contentScores.getOrDefault(id, 0.0));
            popularityRaw.put(id, popularity.weightedRating(id));
        }
        Map<Long, Double> cfNorm = RatingMath.minMaxNormalize(cfRaw);
        Map<Long, Double> contentNorm = RatingMath.minMaxNormalize(contentRaw);
        Map<Long, Double> popularityNorm = RatingMath.minMaxNormalize(popularityRaw);

        // 3. Blend, remember which part contributed most.
        List<Scored> scored = new ArrayList<>(candidates.size());
        for (Long id : candidates) {
            double c = w.collaborative() * cfNorm.get(id);
            double t = w.content() * contentNorm.get(id);
            double p = w.popularity() * popularityNorm.get(id);
            ItemCfModel.CfScore s = cf.get(id);

            Source source = Source.POPULAR;
            double best = p;
            if (t > best && !taste.isEmpty()) {
                source = Source.CONTENT;
                best = t;
            }
            if (c > best && s != null && s.becauseMovieId() != null) {
                source = Source.COLLABORATIVE;
            }
            scored.add(new Scored(id, c + t + p, source));
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());

        // 4. Attach explanations to the winners only.
        List<Recommendation> result = new ArrayList<>(Math.min(limit, scored.size()));
        for (Scored s : scored) {
            if (result.size() >= limit) {
                break;
            }
            ItemCfModel.CfScore cfScore = cf.get(s.movieId());
            result.add(new Recommendation(
                    s.movieId(),
                    s.score(),
                    s.source(),
                    cfScore == null ? null : cfScore.becauseMovieId(),
                    taste.isEmpty() ? List.of() : content.sharedFeatures(taste, s.movieId(), 2),
                    cfScore == null ? null : cfScore.predictedRating()));
        }
        return result;
    }

    /** Ranked movie ids from one strategy (used by the offline evaluation). */
    public List<Long> rank(Strategy strategy, UserContext user, int limit) {
        Set<Long> pool = allowedPool(user);
        return switch (strategy) {
            case MOST_POPULAR -> popularity.mostPopular().stream().filter(pool::contains).limit(limit).toList();
            case TOP_RATED -> popularity.topRated().stream().filter(pool::contains).limit(limit).toList();
            case CONTENT -> {
                double mean = userMean(user);
                Map<String, Double> taste = content.tasteProfile(user.ratings(), mean, user.favoriteGenres());
                yield topKeys(content.scoreAll(taste, pool), limit);
            }
            case COLLABORATIVE -> {
                Map<Long, ItemCfModel.CfScore> cf = collaborative.score(user.ratings(), userMean(user));
                Map<Long, Double> predictions = new HashMap<>();
                cf.forEach((id, s) -> {
                    if (pool.contains(id)) {
                        predictions.put(id, s.predictedRating());
                    }
                });
                yield topKeys(predictions, limit);
            }
            case HYBRID -> recommend(user, limit).stream().map(Recommendation::movieId).toList();
        };
    }

    /**
     * "More like this" for a movie page: 55 % collaborative neighbours, 35 % content similarity,
     * 10 % overall quality as a tie-breaker (many movies share exactly the same genres).
     */
    public List<Long> similarTo(long movieId, Set<Long> exclude, int limit) {
        Map<Long, Double> cfSimilarity = new HashMap<>();
        for (ItemCfModel.Neighbor nb : collaborative.neighborsOf(movieId)) {
            cfSimilarity.put(nb.movieId(), nb.similarity());
        }
        double maxCf = cfSimilarity.values().stream().mapToDouble(Double::doubleValue).max().orElse(1.0);

        Map<Long, Double> blended = new HashMap<>();
        for (Long candidate : eligible) {
            if (candidate == movieId || exclude.contains(candidate)) {
                continue;
            }
            double cf = cfSimilarity.getOrDefault(candidate, 0.0) / maxCf;
            double contentSimilarity = content.similarity(movieId, candidate);
            if (cf <= 0 && contentSimilarity <= 0) {
                continue;
            }
            double quality = RatingMath.clamp((popularity.weightedRating(candidate) - 2.5) / 2.5, 0, 1);
            blended.put(candidate, 0.55 * cf + 0.35 * contentSimilarity + 0.10 * quality);
        }
        return topKeys(blended, limit);
    }

    /** Movies we are allowed to recommend to this user: popular enough, not rated, not excluded. */
    private Set<Long> allowedPool(UserContext user) {
        Set<Long> pool = new HashSet<>(eligible);
        pool.removeAll(user.ratings().keySet());
        pool.removeAll(user.exclude());
        return pool;
    }

    static List<Long> topKeys(Map<Long, Double> scores, int limit) {
        return scores.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }

    public ItemCfModel collaborative() { return collaborative; }
    public ContentModel content() { return content; }
    public PopularityModel popularity() { return popularity; }
    public Set<Long> eligible() { return eligible; }
}
