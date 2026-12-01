package com.cinematch.recommender.eval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MetricsTest {

    private final List<Long> recommended = List.of(1L, 2L, 3L, 4L, 5L);
    private final Set<Long> relevant = Set.of(2L, 5L, 9L);

    @Test
    void precisionRecallAndHitRate() {
        assertThat(Metrics.precisionAtK(recommended, relevant, 5)).isCloseTo(0.4, within(1e-9));     // 2 of 5
        assertThat(Metrics.recallAtK(recommended, relevant, 5)).isCloseTo(2.0 / 3, within(1e-9));    // 2 of 3
        assertThat(Metrics.hitRateAtK(recommended, relevant, 5)).isEqualTo(1.0);
        assertThat(Metrics.hitRateAtK(recommended, Set.of(42L), 5)).isEqualTo(0.0);
    }

    @Test
    void ndcgRewardsHitsNearTheTop() {
        // hits at positions 2 and 5: DCG = 1/log2(3) + 1/log2(6); ideal = 1 + 1/log2(3) + 1/log2(4)
        assertThat(Metrics.ndcgAtK(recommended, relevant, 5)).isCloseTo(0.4776, within(1e-4));
        assertThat(Metrics.ndcgAtK(List.of(2L, 5L, 9L), relevant, 3)).isCloseTo(1.0, within(1e-9));
    }
}
