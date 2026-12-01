package com.cinematch.recommender.eval;

import java.util.List;
import java.util.Set;

/**
 * Standard top-K ranking metrics. "Relevant" = a movie the user rated ≥ 4★ in the hidden test period.
 * <pre>
 *   Precision@K = hits in the top K / K               "how much of the list was good?"
 *   Recall@K    = hits in the top K / #relevant       "how much of what they liked did we find?"
 *   HitRate@K   = 1 if at least one hit, else 0       "was the list useful at all?"
 *   NDCG@K      = DCG / ideal DCG, DCG = Σ 1/log2(position + 1) over hits
 *                 "hits near the top count more than hits at position 10"
 * </pre>
 */
public final class Metrics {

    private Metrics() {
    }

    public static int hits(List<Long> recommended, Set<Long> relevant, int k) {
        int hits = 0;
        for (int i = 0; i < Math.min(k, recommended.size()); i++) {
            if (relevant.contains(recommended.get(i))) {
                hits++;
            }
        }
        return hits;
    }

    public static double precisionAtK(List<Long> recommended, Set<Long> relevant, int k) {
        return k == 0 ? 0 : (double) hits(recommended, relevant, k) / k;
    }

    public static double recallAtK(List<Long> recommended, Set<Long> relevant, int k) {
        return relevant.isEmpty() ? 0 : (double) hits(recommended, relevant, k) / relevant.size();
    }

    public static double hitRateAtK(List<Long> recommended, Set<Long> relevant, int k) {
        return hits(recommended, relevant, k) > 0 ? 1.0 : 0.0;
    }

    public static double ndcgAtK(List<Long> recommended, Set<Long> relevant, int k) {
        double dcg = 0;
        for (int i = 0; i < Math.min(k, recommended.size()); i++) {
            if (relevant.contains(recommended.get(i))) {
                dcg += 1.0 / log2(i + 2); // position 1 → 1/log2(2) = 1
            }
        }
        double idealDcg = 0;
        for (int i = 0; i < Math.min(k, relevant.size()); i++) {
            idealDcg += 1.0 / log2(i + 2);
        }
        return idealDcg == 0 ? 0 : dcg / idealDcg;
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }
}
