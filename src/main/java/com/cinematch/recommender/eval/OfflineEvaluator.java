package com.cinematch.recommender.eval;

import com.cinematch.data.MovieLensDataset;
import com.cinematch.recommender.HybridRecommender;
import com.cinematch.recommender.Interactions;
import com.cinematch.recommender.RecommendationEngine;
import com.cinematch.recommender.TrainedModels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Measures how good each strategy is, using only MovieLens data.
 * <ol>
 *   <li>For every user, sort their ratings by time. The newest 20 % become the hidden <b>test set</b>
 *       ("what will they watch next?"), the rest is the <b>training set</b>.</li>
 *   <li>Train all models on the training set only — the models never see the test ratings.</li>
 *   <li>Ask each strategy for 10 movies per user and check how many the user later rated ≥ 4★.</li>
 * </ol>
 * The split is by time rather than random, which is stricter and closer to real life.
 */
@Service
public class OfflineEvaluator {

    private static final Logger log = LoggerFactory.getLogger(OfflineEvaluator.class);

    public static final int K = 10;
    public static final double TEST_FRACTION = 0.2;
    public static final double RELEVANT_THRESHOLD = 4.0;

    private final MovieLensDataset dataset;
    private final RecommendationEngine engine;

    public OfflineEvaluator(MovieLensDataset dataset, RecommendationEngine engine) {
        this.dataset = dataset;
        this.engine = engine;
    }

    public EvaluationReport evaluate() {
        TrainedModels live = engine.models().orElse(null);
        if (live == null || !dataset.isLoaded()) {
            throw new IllegalStateException("The recommender is still warming up. Try again in a few seconds.");
        }
        long start = System.nanoTime();

        // 1. Temporal split per user.
        Map<Long, List<MovieLensDataset.DatasetRating>> byUser = new HashMap<>();
        for (MovieLensDataset.DatasetRating r : dataset.ratings()) {
            byUser.computeIfAbsent(r.userId(), id -> new ArrayList<>()).add(r);
        }
        Map<String, Map<Long, Double>> train = new HashMap<>();
        Map<Long, Set<Long>> relevantByUser = new HashMap<>();
        int testRatings = 0;
        for (Map.Entry<Long, List<MovieLensDataset.DatasetRating>> entry : byUser.entrySet()) {
            List<MovieLensDataset.DatasetRating> history = entry.getValue();
            history.sort(Comparator.comparingLong(MovieLensDataset.DatasetRating::timestamp));
            int testSize = Math.max(1, (int) Math.round(history.size() * TEST_FRACTION));
            int cut = history.size() - testSize;

            Map<Long, Double> trainRatings = new HashMap<>();
            for (int i = 0; i < cut; i++) {
                trainRatings.put(history.get(i).movieId(), history.get(i).rating());
            }
            Set<Long> relevant = new HashSet<>();
            for (int i = cut; i < history.size(); i++) {
                testRatings++;
                if (history.get(i).rating() >= RELEVANT_THRESHOLD) {
                    relevant.add(history.get(i).movieId());
                }
            }
            train.put(Interactions.datasetUserKey(entry.getKey()), trainRatings);
            if (!relevant.isEmpty()) {
                relevantByUser.put(entry.getKey(), relevant);
            }
        }

        // 2. Train on the past only (content model is metadata-only, so the live one is reused).
        Interactions trainData = new Interactions(train);
        TrainedModels models = TrainedModels.train(trainData, live.content(), engine.settings());
        int catalogue = Math.max(1, models.hybrid().eligible().size());

        // 3. Score every strategy on the same users.
        List<EvaluationReport.StrategyResult> results = new ArrayList<>();
        for (HybridRecommender.Strategy strategy : HybridRecommender.Strategy.values()) {
            double precision = 0;
            double recall = 0;
            double ndcg = 0;
            double hitRate = 0;
            Set<Long> everRecommended = new HashSet<>();
            for (Map.Entry<Long, Set<Long>> entry : relevantByUser.entrySet()) {
                Map<Long, Double> history = trainData.byUser()
                        .getOrDefault(Interactions.datasetUserKey(entry.getKey()), Map.of());
                HybridRecommender.UserContext user = new HybridRecommender.UserContext(history, Set.of(), List.of());
                List<Long> recommended = models.hybrid().rank(strategy, user, K);
                precision += Metrics.precisionAtK(recommended, entry.getValue(), K);
                recall += Metrics.recallAtK(recommended, entry.getValue(), K);
                ndcg += Metrics.ndcgAtK(recommended, entry.getValue(), K);
                hitRate += Metrics.hitRateAtK(recommended, entry.getValue(), K);
                everRecommended.addAll(recommended);
            }
            int users = Math.max(1, relevantByUser.size());
            results.add(new EvaluationReport.StrategyResult(strategy.label(), strategy.description(),
                    precision / users, recall / users, ndcg / users, hitRate / users,
                    (double) everRecommended.size() / catalogue));
        }

        long millis = (System.nanoTime() - start) / 1_000_000;
        log.info("Offline evaluation of {} users finished in {} ms", relevantByUser.size(), millis);
        return new EvaluationReport(List.copyOf(results), relevantByUser.size(), trainData.size(), testRatings,
                K, millis, Instant.now());
    }
}
