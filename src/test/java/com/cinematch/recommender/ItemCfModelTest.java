package com.cinematch.recommender;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Toy world: movies 1 (A) and 2 (B) are loved by the same people, movie 3 (C) by the opposite people.
 * Movie 4 has a single rating and is therefore left out of the collaborative model.
 */
class ItemCfModelTest {

    private static final long A = 1, B = 2, C = 3, D = 4;

    private static Interactions toyData() {
        return new Interactions(Map.of(
                "u1", Map.of(A, 5.0, B, 5.0, C, 1.0),
                "u2", Map.of(A, 4.0, B, 5.0, C, 2.0),
                "u3", Map.of(A, 1.0, B, 2.0, C, 5.0),
                "u4", Map.of(A, 5.0, B, 4.0, C, 1.0, D, 3.0)));
    }

    @Test
    void moviesLovedByTheSamePeopleAreNeighbours() {
        ItemCfModel model = ItemCfModel.train(toyData(), 2, 10, 0);

        List<ItemCfModel.Neighbor> neighborsOfA = model.neighborsOf(A);
        assertThat(neighborsOfA).extracting(ItemCfModel.Neighbor::movieId).containsExactly(B);
        assertThat(neighborsOfA.get(0).similarity()).isBetween(0.0, 1.0);
        assertThat(model.neighborsOf(D)).isEmpty();
        assertThat(model.itemCount()).isEqualTo(3);
    }

    @Test
    void likingAPredictsLikingBAndExplainsWhy() {
        ItemCfModel model = ItemCfModel.train(toyData(), 2, 10, 0);
        Map<Long, Double> newUser = Map.of(A, 5.0);
        double userMean = 3.0;

        Map<Long, ItemCfModel.CfScore> scores = model.score(newUser, userMean);

        assertThat(scores).containsKey(B).doesNotContainKey(C).doesNotContainKey(A);
        assertThat(scores.get(B).predictedRating()).isGreaterThan(userMean);
        assertThat(scores.get(B).becauseMovieId()).isEqualTo(A);
        assertThat(model.explain(newUser, userMean, B, 3))
                .extracting(ItemCfModel.Contribution::ratedMovieId)
                .containsExactly(A);
    }

    @Test
    void zeroNeighboursIsAllowedAndKeepsNothing() {
        ItemCfModel model = ItemCfModel.train(toyData(), 2, 0, 0);
        assertThat(model.neighborsOf(A)).isEmpty();
    }

    @Test
    void shrinkageLowersSimilarityBasedOnFewPeople() {
        double unshrunk = ItemCfModel.train(toyData(), 2, 10, 0).neighborsOf(A).get(0).similarity();
        double shrunk = ItemCfModel.train(toyData(), 2, 10, 10).neighborsOf(A).get(0).similarity();
        assertThat(shrunk).isLessThan(unshrunk);
    }
}
