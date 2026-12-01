package com.cinematch.service;

import com.cinematch.domain.AppUser;
import com.cinematch.domain.Movie;
import com.cinematch.domain.WatchlistItem;
import com.cinematch.recommender.HybridRecommender;
import com.cinematch.recommender.RecommendationEngine;
import com.cinematch.recommender.TrainedModels;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Assembles the rows of the home page from the recommender and the catalogue. */
@Service
public class HomeFeedService {

    private static final int ROW_SIZE = 20;
    private static final List<String> VISITOR_GENRES = List.of("Sci-Fi", "Animation", "Comedy", "Thriller");

    private final RecommendationEngine engine;
    private final CatalogService catalog;
    private final InteractionService interactions;

    public HomeFeedService(RecommendationEngine engine, CatalogService catalog, InteractionService interactions) {
        this.engine = engine;
        this.catalog = catalog;
        this.interactions = interactions;
    }

    public HomeFeed forUser(AppUser user) {
        if (!engine.isReady()) {
            HomeFeed visitor = forVisitor();
            return new HomeFeed(visitor.hero(), visitor.rows(), true);
        }
        List<MovieRow> rows = new ArrayList<>();

        // 1. Personalised hybrid picks, each with its reason.
        List<HybridRecommender.Recommendation> recs = engine.recommendFor(user, ROW_SIZE);
        Set<Long> ids = new HashSet<>();
        for (HybridRecommender.Recommendation r : recs) {
            ids.add(r.movieId());
            if (r.becauseMovieId() != null) {
                ids.add(r.becauseMovieId());
            }
        }
        Map<Long, Movie> movies = catalog.byIds(ids);
        List<MovieCard> picks = new ArrayList<>();
        for (HybridRecommender.Recommendation r : recs) {
            Movie movie = movies.get(r.movieId());
            if (movie != null) {
                picks.add(new MovieCard(movie, reasonFor(r, movies), r.predictedRating()));
            }
        }
        if (!picks.isEmpty()) {
            rows.add(new MovieRow("Top picks for you",
                    "Blended from your ratings, your taste profile and what everyone loves", picks));
        }

        // 2. "Because you liked X" rows from collaborative neighbours.
        for (RecommendationEngine.SeedRow seed : engine.becauseYouLiked(user, 2, 16)) {
            Optional<Movie> seedMovie = catalog.find(seed.seedMovieId());
            if (seedMovie.isPresent()) {
                rows.add(new MovieRow("Because you liked " + seedMovie.get().getTitle(),
                        "Viewers who loved it also enjoyed these", cards(catalog.byIdsInOrder(seed.movieIds()))));
            }
        }

        // 3. Watchlist.
        List<WatchlistItem> saved = interactions.watchlistOf(user.getId());
        if (!saved.isEmpty()) {
            rows.add(new MovieRow("My list", "Saved for later",
                    saved.stream().map(item -> MovieCard.of(item.getMovie())).toList()));
        }

        // 4. Favourite genre, all-time greats, popular — all minus what the user already knows.
        Set<Long> exclude = interactions.excludedMovieIds(user.getId());
        String genre = favoriteGenre(user);
        if (genre != null) {
            rows.add(new MovieRow("Top " + genre + " picks", "Because " + genre + " is one of your genres",
                    cards(catalog.popularInGenre(genre, ROW_SIZE, exclude))));
        }
        rows.add(allTimeGreats(exclude));
        rows.add(new MovieRow("Popular on CineMatch", "Most-watched across all viewers",
                cards(catalog.popular(ROW_SIZE, exclude))));

        MovieCard hero = picks.isEmpty() ? firstCard(rows) : picks.get(0);
        return new HomeFeed(hero, rows.stream().filter(row -> !row.cards().isEmpty()).toList(), false);
    }

    public HomeFeed forVisitor() {
        List<MovieRow> rows = new ArrayList<>();
        rows.add(new MovieRow("Popular right now", "Most-watched across all viewers", cards(catalog.popular(ROW_SIZE, Set.of()))));
        if (engine.isReady()) {
            rows.add(allTimeGreats(Set.of()));
        }
        for (String genre : VISITOR_GENRES) {
            rows.add(new MovieRow("Top " + genre, null, cards(catalog.popularInGenre(genre, ROW_SIZE, Set.of()))));
        }
        List<MovieRow> nonEmpty = rows.stream().filter(row -> !row.cards().isEmpty()).toList();
        return new HomeFeed(firstCard(nonEmpty), nonEmpty, !engine.isReady());
    }

    /** The explanation shown under a recommended poster. */
    public static String reasonFor(HybridRecommender.Recommendation r, Map<Long, Movie> movies) {
        return switch (r.source()) {
            case COLLABORATIVE -> {
                Movie because = r.becauseMovieId() == null ? null : movies.get(r.becauseMovieId());
                yield because == null ? "Viewers like you loved it" : "Because you liked " + because.getTitle();
            }
            case CONTENT -> r.matchedFeatures().isEmpty()
                    ? "Matches your taste"
                    : "Matches your taste for " + String.join(" & ", r.matchedFeatures());
            case POPULAR -> "Highly rated by everyone";
        };
    }

    private MovieRow allTimeGreats(Set<Long> exclude) {
        Optional<TrainedModels> models = engine.models();
        if (models.isEmpty()) {
            return new MovieRow("All-time greats", null, List.of());
        }
        List<Long> top = models.get().popularity().topRated().stream()
                .filter(id -> !exclude.contains(id))
                .limit(ROW_SIZE)
                .toList();
        return new MovieRow("All-time greats", "Best Bayesian-average rating among all viewers", cards(catalog.byIdsInOrder(top)));
    }

    /** First onboarding genre, or else the strongest genre in the user's taste profile. */
    private String favoriteGenre(AppUser user) {
        if (!user.getFavoriteGenreList().isEmpty()) {
            return user.getFavoriteGenreList().get(0);
        }
        return engine.tasteSummary(user, 10).stream().filter(CatalogService.GENRES::contains).findFirst().orElse(null);
    }

    private static List<MovieCard> cards(List<Movie> movies) {
        return movies.stream().map(MovieCard::of).toList();
    }

    private static MovieCard firstCard(List<MovieRow> rows) {
        return rows.stream().flatMap(row -> row.cards().stream()).findFirst().orElse(null);
    }
}
