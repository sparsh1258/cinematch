package com.cinematch.recommender;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * One consistent, immutable set of trained models. The engine swaps the whole object atomically after
 * retraining, so a request never mixes an old collaborative model with a new popularity model.
 */
public record TrainedModels(Interactions data,
                            ItemCfModel collaborative,
                            ContentModel content,
                            PopularityModel popularity,
                            HybridRecommender hybrid,
                            Instant trainedAt,
                            long trainingMillis) {

    /**
     * Trains the rating-based models. The content model is passed in because it depends only on movie
     * metadata, not on ratings, so it can be reused (e.g. by the offline evaluation).
     */
    public static TrainedModels train(Interactions data, ContentModel content, RecommenderSettings settings) {
        long start = System.nanoTime();
        ItemCfModel collaborative = ItemCfModel.train(data, settings.minItemRatings(), settings.neighbors(), settings.shrinkage());
        PopularityModel popularity = PopularityModel.train(data, settings.popularityPriorVotes());

        Set<Long> eligible = new HashSet<>();
        data.itemStats().forEach((movieId, stats) -> {
            if (stats.count() >= settings.minRatingsToRecommend()) {
                eligible.add(movieId);
            }
        });

        HybridRecommender hybrid = new HybridRecommender(collaborative, content, popularity, Set.copyOf(eligible), data.globalMean());
        long millis = (System.nanoTime() - start) / 1_000_000;
        return new TrainedModels(data, collaborative, content, popularity, hybrid, Instant.now(), millis);
    }
}
