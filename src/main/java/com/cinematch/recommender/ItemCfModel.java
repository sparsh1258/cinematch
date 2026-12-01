package com.cinematch.recommender;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Item-item collaborative filtering — "people who liked X also liked Y".
 *
 * <h2>Training (offline, a few seconds)</h2>
 * <ol>
 *   <li>Keep movies with at least {@code minRatingsPerItem} ratings (2,269 of 9,742 in ml-latest-small).</li>
 *   <li>Mean-centre each user: {@code dev = rating − userMean}. A harsh critic's 3★ and a generous viewer's
 *       4★ may both mean "liked it"; centring removes that personal bias.</li>
 *   <li>For every pair of movies (i, j) compute the adjusted-cosine similarity
 *       {@code Σu dev(u,i)·dev(u,j) / (‖dev(·,i)‖·‖dev(·,j)‖)} and multiply by {@code n/(n+λ)}
 *       (n = co-raters) so a similarity based on 2 people counts less than one based on 200.</li>
 *   <li>Remember only the top-K positive neighbours of each movie.</li>
 * </ol>
 *
 * <h2>Scoring (online, milliseconds)</h2>
 * {@code pred(u, j) = userMean + Σ sim(i,j)·dev(u,i) / (Σ sim(i,j) + damping)} over the movies i the user
 * rated that list j as a neighbour. Only the user's own ratings are needed, so a fresh rating changes the
 * result immediately without retraining.
 */
public final class ItemCfModel {

    /** A similar movie and how similar it is (0..1). */
    public record Neighbor(long movieId, double similarity) {
    }

    /**
     * Result for one candidate movie.
     *
     * @param predictedRating estimated stars (0.5–5)
     * @param support         Σ similarity of the evidence — higher means more confident
     * @param becauseMovieId  the rated movie that pushed this score up the most (null if none did)
     */
    public record CfScore(double predictedRating, double support, Long becauseMovieId) {
    }

    /** How much one of the user's rated movies contributed to a prediction. */
    public record Contribution(long ratedMovieId, double similarity, double deviation) {
        public double weight() {
            return similarity * deviation;
        }
    }

    private static final Comparator<Neighbor> BY_SIMILARITY = Comparator.comparingDouble(Neighbor::similarity);

    /** Added to the denominator so predictions backed by little evidence stay close to the user's mean. */
    private static final double DAMPING = 1.0;

    private final Map<Long, List<Neighbor>> neighbors;
    private final int itemCount;
    private final long similarPairs;

    private ItemCfModel(Map<Long, List<Neighbor>> neighbors, int itemCount, long similarPairs) {
        this.neighbors = neighbors;
        this.itemCount = itemCount;
        this.similarPairs = similarPairs;
    }

    public static ItemCfModel train(Interactions data, int minRatingsPerItem, int maxNeighbors, double shrinkage) {
        // 1. Give every sufficiently-rated movie a dense index 0..n-1 so we can use arrays.
        List<Long> itemIds = new ArrayList<>();
        data.itemStats().forEach((movieId, stats) -> {
            if (stats.count() >= minRatingsPerItem) {
                itemIds.add(movieId);
            }
        });
        Collections.sort(itemIds);
        int n = itemIds.size();
        Map<Long, Integer> indexOf = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            indexOf.put(itemIds.get(i), i);
        }

        // 2. Accumulate dot products of mean-centred ratings for every co-rated pair.
        //    Triangular arrays: dot[i][j] only exists for j < i, which halves the memory (~10 MB for n = 2,269).
        double[] squaredNorm = new double[n];
        float[][] dot = new float[n][];
        int[][] coRaters = new int[n][];
        for (int i = 0; i < n; i++) {
            dot[i] = new float[i];
            coRaters[i] = new int[i];
        }

        int[] idx = new int[256];
        double[] dev = new double[256];
        for (Map<Long, Double> ratings : data.byUser().values()) {
            if (ratings.size() < 2) {
                continue;
            }
            double userMean = RatingMath.mean(ratings.values());
            if (ratings.size() > idx.length) {
                idx = new int[ratings.size()];
                dev = new double[ratings.size()];
            }
            int k = 0;
            for (Map.Entry<Long, Double> r : ratings.entrySet()) {
                Integer i = indexOf.get(r.getKey());
                if (i != null) {
                    idx[k] = i;
                    dev[k] = r.getValue() - userMean;
                    k++;
                }
            }
            for (int a = 0; a < k; a++) {
                squaredNorm[idx[a]] += dev[a] * dev[a];
                for (int b = 0; b < a; b++) {
                    int hi = Math.max(idx[a], idx[b]);
                    int lo = Math.min(idx[a], idx[b]);
                    dot[hi][lo] += (float) (dev[a] * dev[b]);
                    coRaters[hi][lo]++;
                }
            }
        }

        // 3. Turn dot products into similarities and keep the best K per movie (min-heaps of size K).
        double[] norm = new double[n];
        for (int i = 0; i < n; i++) {
            norm[i] = Math.sqrt(squaredNorm[i]);
        }
        List<PriorityQueue<Neighbor>> heaps = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            heaps.add(new PriorityQueue<>(maxNeighbors + 1, BY_SIMILARITY));
        }
        long positivePairs = 0;
        for (int i = 1; i < n; i++) {
            if (norm[i] == 0) {
                continue;
            }
            for (int j = 0; j < i; j++) {
                int co = coRaters[i][j];
                if (co < 2 || norm[j] == 0) {
                    continue;
                }
                double similarity = dot[i][j] / (norm[i] * norm[j]) * (co / (co + shrinkage));
                if (similarity <= 0) {
                    continue;
                }
                positivePairs++;
                offer(heaps.get(i), itemIds.get(j), similarity, maxNeighbors);
                offer(heaps.get(j), itemIds.get(i), similarity, maxNeighbors);
            }
        }

        // 4. Freeze into sorted, read-only lists (most similar first).
        Map<Long, List<Neighbor>> result = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            List<Neighbor> list = new ArrayList<>(heaps.get(i));
            list.sort(BY_SIMILARITY.reversed());
            result.put(itemIds.get(i), List.copyOf(list));
        }
        return new ItemCfModel(Collections.unmodifiableMap(result), n, positivePairs);
    }

    private static void offer(PriorityQueue<Neighbor> heap, long movieId, double similarity, int max) {
        if (max <= 0) {
            return;
        }
        if (heap.size() < max) {
            heap.add(new Neighbor(movieId, similarity));
        } else if (heap.peek().similarity() < similarity) {
            heap.poll();
            heap.add(new Neighbor(movieId, similarity));
        }
    }

    public List<Neighbor> neighborsOf(long movieId) {
        return neighbors.getOrDefault(movieId, List.of());
    }

    public boolean knows(long movieId) {
        return !neighborsOf(movieId).isEmpty();
    }

    /** Scores every movie that is a neighbour of something the user rated. */
    public Map<Long, CfScore> score(Map<Long, Double> userRatings, double userMean) {
        Map<Long, Accumulator> acc = new HashMap<>();
        for (Map.Entry<Long, Double> rated : userRatings.entrySet()) {
            double deviation = rated.getValue() - userMean;
            for (Neighbor nb : neighborsOf(rated.getKey())) {
                if (userRatings.containsKey(nb.movieId())) {
                    continue;
                }
                Accumulator a = acc.computeIfAbsent(nb.movieId(), id -> new Accumulator());
                double contribution = nb.similarity() * deviation;
                a.weightedDeviation += contribution;
                a.similaritySum += nb.similarity();
                if (contribution > a.bestContribution) {
                    a.bestContribution = contribution;
                    a.bestMovieId = rated.getKey();
                }
            }
        }

        Map<Long, CfScore> scores = new HashMap<>(acc.size() * 2);
        acc.forEach((movieId, a) -> {
            double predicted = userMean + a.weightedDeviation / (a.similaritySum + DAMPING);
            scores.put(movieId, new CfScore(RatingMath.clamp(predicted, 0.5, 5.0), a.similaritySum, a.bestMovieId));
        });
        return scores;
    }

    /** The rated movies that most increased the prediction for {@code movieId}, strongest first. */
    public List<Contribution> explain(Map<Long, Double> userRatings, double userMean, long movieId, int limit) {
        List<Contribution> contributions = new ArrayList<>();
        for (Map.Entry<Long, Double> rated : userRatings.entrySet()) {
            for (Neighbor nb : neighborsOf(rated.getKey())) {
                if (nb.movieId() == movieId) {
                    contributions.add(new Contribution(rated.getKey(), nb.similarity(), rated.getValue() - userMean));
                    break;
                }
            }
        }
        contributions.sort(Comparator.comparingDouble(Contribution::weight).reversed());
        return contributions.stream().filter(c -> c.weight() > 0).limit(limit).toList();
    }

    public int itemCount() {
        return itemCount;
    }

    public long similarPairs() {
        return similarPairs;
    }

    public double averageNeighbors() {
        if (neighbors.isEmpty()) {
            return 0;
        }
        long total = 0;
        for (List<Neighbor> list : neighbors.values()) {
            total += list.size();
        }
        return (double) total / neighbors.size();
    }

    private static final class Accumulator {
        double weightedDeviation;
        double similaritySum;
        double bestContribution;
        Long bestMovieId;
    }
}
