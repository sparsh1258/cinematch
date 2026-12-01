package com.cinematch.recommender;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HybridRecommenderTest {

    @Test
    void weightsShiftFromContentToCollaborativeAsUsersRateMore() {
        HybridRecommender.Weights nothingKnown = HybridRecommender.Weights.forUser(0, false);
        assertThat(nothingKnown.popularity()).isEqualTo(1.0);

        HybridRecommender.Weights newUser = HybridRecommender.Weights.forUser(0, true);
        assertThat(newUser.collaborative()).isEqualTo(0.0);
        assertThat(newUser.content()).isCloseTo(0.6, within(1e-9));
        assertThat(newUser.popularity()).isCloseTo(0.4, within(1e-9));

        HybridRecommender.Weights regular = HybridRecommender.Weights.forUser(40, true);
        assertThat(regular.collaborative()).isCloseTo(0.6, within(1e-9));
        assertThat(regular.content()).isCloseTo(0.3, within(1e-9));
        assertThat(regular.popularity()).isCloseTo(0.1, within(1e-9));

        HybridRecommender.Weights halfway = HybridRecommender.Weights.forUser(7, true);
        assertThat(halfway.collaborative() + halfway.content() + halfway.popularity()).isCloseTo(1.0, within(1e-9));
    }

    @Test
    void neverRecommendsRatedOrExcludedMovies() {
        Interactions data = new Interactions(Map.of(
                "u1", Map.of(1L, 5.0, 2L, 4.5, 3L, 2.0, 4L, 4.0, 5L, 3.0),
                "u2", Map.of(1L, 4.0, 2L, 5.0, 3L, 1.5, 4L, 3.5, 5L, 4.0),
                "u3", Map.of(1L, 2.0, 2L, 2.5, 3L, 5.0, 4L, 2.0, 5L, 4.5),
                "u4", Map.of(1L, 4.5, 2L, 4.0, 3L, 1.0, 4L, 5.0, 5L, 2.5)));
        ContentModel content = ContentModel.train(List.of(
                new ContentModel.MovieFeatures(1, List.of("Sci-Fi"), 1999, Map.of()),
                new ContentModel.MovieFeatures(2, List.of("Sci-Fi", "Action"), 2003, Map.of()),
                new ContentModel.MovieFeatures(3, List.of("Romance"), 1997, Map.of()),
                new ContentModel.MovieFeatures(4, List.of("Action"), 2008, Map.of()),
                new ContentModel.MovieFeatures(5, List.of("Comedy"), 2012, Map.of())));
        TrainedModels models = TrainedModels.train(data, content, new RecommenderSettings(10, 2, 0, 2, 1));

        HybridRecommender.UserContext user = new HybridRecommender.UserContext(Map.of(1L, 5.0), Set.of(2L), List.of("Sci-Fi"));
        for (HybridRecommender.Strategy strategy : HybridRecommender.Strategy.values()) {
            assertThat(models.hybrid().rank(strategy, user, 10))
                    .as(strategy.label())
                    .doesNotContain(1L, 2L);
        }
        assertThat(models.hybrid().recommend(user, 10)).isNotEmpty();
    }
}
