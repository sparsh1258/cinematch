package com.cinematch.recommender;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Content-based filtering — "you like Sci-Fi with twist endings, here are more of those".
 *
 * <h2>Movie vectors</h2>
 * Each movie becomes a sparse vector of features:
 * {@code genre:Sci-Fi}, {@code tag:time travel} (user tags from tags.csv) and {@code decade:1990s}.
 * Weights are TF-IDF: a feature shared by half the catalogue (genre:Drama) gets a low weight, a rare one
 * (tag:cyberpunk) a high weight. Vectors are scaled to length 1, so the dot product of two vectors is
 * their cosine similarity (1 = identical features, 0 = nothing in common).
 *
 * <h2>Taste profile</h2>
 * A user's taste vector is the sum of the vectors of the movies they rated, each multiplied by
 * (rating − their mean): loved movies pull the profile toward their features, disliked ones push it away.
 * Genres picked during onboarding are added on top. Recommending = finding movies whose vector points the
 * same way as the taste vector. This works even for movies nobody has rated (no "item cold start").
 */
public final class ContentModel {

    /** Raw features of one movie, before weighting. */
    public record MovieFeatures(long movieId, List<String> genres, Integer year, Map<String, Integer> tagCounts) {
    }

    static final String GENRE = "genre:";
    static final String TAG = "tag:";
    static final String DECADE = "decade:";

    /** How strongly an onboarding genre counts, compared with a rating 1★ above the user's mean. */
    private static final double FAVORITE_GENRE_WEIGHT = 1.0;

    private final Map<Long, Map<String, Double>> vectors;
    private final int featureCount;

    private ContentModel(Map<Long, Map<String, Double>> vectors, int featureCount) {
        this.vectors = vectors;
        this.featureCount = featureCount;
    }

    public static ContentModel train(Collection<MovieFeatures> movies) {
        // Term frequencies (how strongly each feature describes the movie) and document frequencies.
        Map<Long, Map<String, Double>> termFrequencies = new HashMap<>();
        Map<String, Integer> documentFrequency = new HashMap<>();
        for (MovieFeatures movie : movies) {
            Map<String, Double> tf = new HashMap<>();
            for (String genre : movie.genres()) {
                tf.put(GENRE + genre, 1.0);
            }
            if (movie.year() != null) {
                tf.put(DECADE + (movie.year() / 10 * 10) + "s", 0.5);
            }
            movie.tagCounts().forEach((tag, count) -> tf.put(TAG + tag, 1.0 + Math.log(count)));
            if (tf.isEmpty()) {
                continue;
            }
            termFrequencies.put(movie.movieId(), tf);
            for (String feature : tf.keySet()) {
                documentFrequency.merge(feature, 1, Integer::sum);
            }
        }

        // Inverse document frequency: log((N+1)/(df+1)) + 1  (the +1s avoid division by zero and zero weights).
        int n = termFrequencies.size();
        Map<String, Double> idf = new HashMap<>(documentFrequency.size() * 2);
        documentFrequency.forEach((feature, df) -> idf.put(feature, Math.log((n + 1.0) / (df + 1.0)) + 1.0));

        Map<Long, Map<String, Double>> vectors = new HashMap<>(n * 2);
        termFrequencies.forEach((movieId, tf) -> {
            Map<String, Double> weighted = new HashMap<>(tf.size() * 2);
            tf.forEach((feature, w) -> weighted.put(feature, w * idf.get(feature)));
            vectors.put(movieId, Collections.unmodifiableMap(normalize(weighted)));
        });
        return new ContentModel(Collections.unmodifiableMap(vectors), idf.size());
    }

    public Map<String, Double> vectorOf(long movieId) {
        return vectors.getOrDefault(movieId, Map.of());
    }

    /** The user's taste as a unit vector over features; empty when we know nothing about them yet. */
    public Map<String, Double> tasteProfile(Map<Long, Double> ratings, double userMean, Collection<String> favoriteGenres) {
        Map<String, Double> profile = new HashMap<>();
        for (Map.Entry<Long, Double> rated : ratings.entrySet()) {
            Map<String, Double> vector = vectors.get(rated.getKey());
            double weight = rated.getValue() - userMean;
            if (vector == null || Math.abs(weight) < 1e-9) {
                continue;
            }
            vector.forEach((feature, value) -> profile.merge(feature, weight * value, Double::sum));
        }
        for (String genre : favoriteGenres) {
            profile.merge(GENRE + genre, FAVORITE_GENRE_WEIGHT, Double::sum);
        }
        return normalize(profile);
    }

    /** Cosine similarity between the taste profile and each candidate movie. */
    public Map<Long, Double> scoreAll(Map<String, Double> profile, Set<Long> candidates) {
        Map<Long, Double> scores = new HashMap<>(candidates.size() * 2);
        if (profile.isEmpty()) {
            return scores;
        }
        for (Long movieId : candidates) {
            Map<String, Double> vector = vectors.get(movieId);
            if (vector != null) {
                scores.put(movieId, dot(profile, vector));
            }
        }
        return scores;
    }

    public double similarity(long movieA, long movieB) {
        return dot(vectorOf(movieA), vectorOf(movieB));
    }

    /** Candidates most similar to one movie (content only), best first. */
    public List<Map.Entry<Long, Double>> mostSimilar(long movieId, Set<Long> candidates, int limit) {
        Map<String, Double> target = vectorOf(movieId);
        if (target.isEmpty()) {
            return List.of();
        }
        List<Map.Entry<Long, Double>> scored = new ArrayList<>();
        for (Long candidate : candidates) {
            if (candidate == movieId) {
                continue;
            }
            Map<String, Double> vector = vectors.get(candidate);
            if (vector != null) {
                double s = dot(target, vector);
                if (s > 0) {
                    scored.add(Map.entry(candidate, s));
                }
            }
        }
        scored.sort(Map.Entry.<Long, Double>comparingByValue().reversed());
        return scored.size() > limit ? scored.subList(0, limit) : scored;
    }

    /**
     * Human-readable features that the taste profile and the movie share, strongest first —
     * used for explanations like "Matches your taste for Sci-Fi &amp; time travel".
     */
    public List<String> sharedFeatures(Map<String, Double> profile, long movieId, int limit) {
        Map<String, Double> vector = vectorOf(movieId);
        List<Map.Entry<String, Double>> shared = new ArrayList<>();
        vector.forEach((feature, value) -> {
            double contribution = profile.getOrDefault(feature, 0.0) * value;
            if (contribution > 0) {
                shared.add(Map.entry(feature, contribution));
            }
        });
        shared.sort(Map.Entry.<String, Double>comparingByValue().reversed());
        return shared.stream().limit(limit).map(e -> label(e.getKey())).toList();
    }

    /** The strongest positive features of a taste profile (for the profile page). */
    public List<String> topFeatures(Map<String, Double> profile, int limit) {
        return profile.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .map(e -> label(e.getKey()))
                .toList();
    }

    /** "genre:Sci-Fi" → "Sci-Fi", "tag:time travel" → "time travel", "decade:1990s" → "1990s films". */
    public static String label(String feature) {
        if (feature.startsWith(GENRE)) {
            return feature.substring(GENRE.length());
        }
        if (feature.startsWith(TAG)) {
            return feature.substring(TAG.length());
        }
        if (feature.startsWith(DECADE)) {
            return feature.substring(DECADE.length()) + " films";
        }
        return feature;
    }

    public static double dot(Map<String, Double> a, Map<String, Double> b) {
        Map<String, Double> small = a.size() <= b.size() ? a : b;
        Map<String, Double> large = small == a ? b : a;
        double sum = 0;
        for (Map.Entry<String, Double> e : small.entrySet()) {
            Double other = large.get(e.getKey());
            if (other != null) {
                sum += e.getValue() * other;
            }
        }
        return sum;
    }

    static Map<String, Double> normalize(Map<String, Double> vector) {
        double squared = 0;
        for (double v : vector.values()) {
            squared += v * v;
        }
        if (squared < 1e-18) {
            return new HashMap<>();
        }
        double length = Math.sqrt(squared);
        Map<String, Double> unit = new HashMap<>(vector.size() * 2);
        vector.forEach((feature, value) -> unit.put(feature, value / length));
        return unit;
    }

    public int movieCount() {
        return vectors.size();
    }

    public int featureCount() {
        return featureCount;
    }
}
