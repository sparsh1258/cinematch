package com.cinematch.recommender;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * The training data every model learns from: user → (movie → rating).
 * <p>
 * Users are string keys so MovieLens users ("ml:17") and CineMatch users ("app:3") can live side by side.
 * The object is immutable: training builds a new one, so models never see half-updated data.
 */
public final class Interactions {

    /** Number of ratings and mean rating of one movie. */
    public record ItemStats(int count, double mean) {
    }

    private final Map<String, Map<Long, Double>> byUser;
    private final Map<Long, ItemStats> itemStats;
    private final double globalMean;
    private final int size;

    public Interactions(Map<String, Map<Long, Double>> byUser) {
        Map<String, Map<Long, Double>> copy = new HashMap<>(byUser.size() * 2);
        Map<Long, double[]> perItem = new HashMap<>(); // movieId → [count, sum]
        double total = 0;
        int n = 0;

        for (Map.Entry<String, Map<Long, Double>> user : byUser.entrySet()) {
            if (user.getValue().isEmpty()) {
                continue;
            }
            copy.put(user.getKey(), Collections.unmodifiableMap(new HashMap<>(user.getValue())));
            for (Map.Entry<Long, Double> r : user.getValue().entrySet()) {
                double[] s = perItem.computeIfAbsent(r.getKey(), id -> new double[2]);
                s[0]++;
                s[1] += r.getValue();
                total += r.getValue();
                n++;
            }
        }

        Map<Long, ItemStats> stats = new HashMap<>(perItem.size() * 2);
        perItem.forEach((movieId, s) -> stats.put(movieId, new ItemStats((int) s[0], s[1] / s[0])));

        this.byUser = Collections.unmodifiableMap(copy);
        this.itemStats = Collections.unmodifiableMap(stats);
        this.globalMean = n == 0 ? 3.5 : total / n;
        this.size = n;
    }

    public static String datasetUserKey(long movieLensUserId) {
        return "ml:" + movieLensUserId;
    }

    public static String appUserKey(long appUserId) {
        return "app:" + appUserId;
    }

    public Map<String, Map<Long, Double>> byUser() {
        return byUser;
    }

    public Map<Long, ItemStats> itemStats() {
        return itemStats;
    }

    public double globalMean() {
        return globalMean;
    }

    /** Total number of (user, movie, rating) triples. */
    public int size() {
        return size;
    }

    public int userCount() {
        return byUser.size();
    }

    public int itemCount() {
        return itemStats.size();
    }
}
