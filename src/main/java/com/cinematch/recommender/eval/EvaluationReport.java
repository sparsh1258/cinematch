package com.cinematch.recommender.eval;

import java.time.Instant;
import java.util.List;

/** Result of one offline evaluation run, shown in the Model Lab. */
public record EvaluationReport(List<StrategyResult> results,
                               int evaluatedUsers,
                               int trainRatings,
                               int testRatings,
                               int k,
                               long millis,
                               Instant finishedAt) {

    /** Averages over all evaluated users; coverage = share of the recommendable catalogue that appeared in any list. */
    public record StrategyResult(String name, String description, double precision, double recall,
                                 double ndcg, double hitRate, double coverage) {
    }

    public StrategyResult best() {
        return results.stream()
                .max((a, b) -> Double.compare(a.ndcg(), b.ndcg()))
                .orElse(null);
    }
}
