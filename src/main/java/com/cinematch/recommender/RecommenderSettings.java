package com.cinematch.recommender;

import com.cinematch.config.CineMatchProperties;

/** The tuning knobs from application.properties, as one immutable value. */
public record RecommenderSettings(int neighbors, int minItemRatings, double shrinkage,
                                  int popularityPriorVotes, int minRatingsToRecommend) {

    public static RecommenderSettings from(CineMatchProperties.Recommender p) {
        return new RecommenderSettings(p.getNeighbors(), p.getMinItemRatings(), p.getShrinkage(),
                p.getPopularityPriorVotes(), p.getMinRatingsToRecommend());
    }
}
