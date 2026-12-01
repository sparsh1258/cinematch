package com.cinematch.recommender;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ContentModelTest {

    private static ContentModel model() {
        return ContentModel.train(List.of(
                new ContentModel.MovieFeatures(1, List.of("Sci-Fi", "Action"), 1999, Map.of("cyberpunk", 3)),
                new ContentModel.MovieFeatures(2, List.of("Sci-Fi"), 2010, Map.of("cyberpunk", 1)),
                new ContentModel.MovieFeatures(3, List.of("Romance", "Drama"), 1997, Map.of()),
                new ContentModel.MovieFeatures(4, List.of("Romance"), 2004, Map.of())));
    }

    @Test
    void vectorsHaveUnitLength() {
        ContentModel model = model();
        assertThat(ContentModel.dot(model.vectorOf(1), model.vectorOf(1))).isCloseTo(1.0, within(1e-9));
    }

    @Test
    void lovingSciFiAndDislikingRomanceRanksSciFiFirst() {
        ContentModel model = model();
        Map<Long, Double> ratings = Map.of(1L, 5.0, 3L, 1.0);

        Map<String, Double> taste = model.tasteProfile(ratings, 3.0, List.of());
        Map<Long, Double> scores = model.scoreAll(taste, Set.of(2L, 4L));

        assertThat(scores.get(2L)).isGreaterThan(scores.get(4L));
        assertThat(scores.get(4L)).isLessThan(0.0); // disliked features push it below zero
        assertThat(model.sharedFeatures(taste, 2L, 3)).contains("Sci-Fi", "cyberpunk");
    }

    @Test
    void onboardingGenresAloneProduceATasteProfile() {
        ContentModel model = model();
        Map<String, Double> taste = model.tasteProfile(Map.of(), 3.5, List.of("Romance"));
        Map<Long, Double> scores = model.scoreAll(taste, Set.of(2L, 4L));
        assertThat(scores.get(4L)).isGreaterThan(scores.get(2L));
    }

    @Test
    void labelsAreHumanReadable() {
        assertThat(ContentModel.label("genre:Sci-Fi")).isEqualTo("Sci-Fi");
        assertThat(ContentModel.label("tag:time travel")).isEqualTo("time travel");
        assertThat(ContentModel.label("decade:1990s")).isEqualTo("1990s films");
    }
}
