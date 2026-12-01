package com.cinematch.recommender;

import com.cinematch.config.CineMatchProperties;
import com.cinematch.data.MovieLensDataset;
import com.cinematch.domain.AppUser;
import com.cinematch.domain.Movie;
import com.cinematch.domain.UserRating;
import com.cinematch.repository.MovieRepository;
import com.cinematch.service.FeedbackChangedEvent;
import com.cinematch.service.InteractionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The recommender as seen by the rest of the application.
 * <ul>
 *   <li><b>Train offline:</b> {@link #retrain()} builds a new {@link TrainedModels} from MovieLens + CineMatch
 *       users and swaps it in atomically (start-up, every 30 minutes, or the Lab's "Retrain" button).</li>
 *   <li><b>Score online:</b> {@link #recommendFor} combines the current models with the user's live ratings.</li>
 *   <li><b>Cache:</b> each user's list is cached until they give new feedback ({@link #onFeedback}).</li>
 * </ul>
 */
@Service
public class RecommendationEngine {

    private static final Logger log = LoggerFactory.getLogger(RecommendationEngine.class);

    /** How many recommendations are computed and cached per user (pages show fewer). */
    private static final int CACHE_DEPTH = 60;

    public record Prediction(Double predictedRating, List<Long> becauseMovieIds, List<String> sharedFeatures) {
    }

    public record SeedRow(long seedMovieId, List<Long> movieIds) {
    }

    public record EngineStats(boolean ready, int trainingRatings, int users, int movies, int collaborativeMovies,
                              long similarPairs, double averageNeighbors, int contentMovies, int contentFeatures,
                              double globalMean, Instant trainedAt, long trainingMillis) {
    }

    private final MovieLensDataset dataset;
    private final MovieRepository movies;
    private final InteractionService interactions;
    private final CineMatchProperties properties;

    /** A cached list remembers which models and which feedback version it was computed from. */
    private record CachedRecommendations(TrainedModels models, long feedbackVersion,
                                         List<HybridRecommender.Recommendation> recommendations) {
    }

    private volatile TrainedModels models;
    private final Map<Long, CachedRecommendations> cache = new ConcurrentHashMap<>();
    /** Bumped on every feedback event, so a list computed from older data is never reused. */
    private final Map<Long, Long> feedbackVersions = new ConcurrentHashMap<>();
    private final ReentrantLock trainLock = new ReentrantLock();

    public RecommendationEngine(MovieLensDataset dataset, MovieRepository movies, InteractionService interactions,
                                CineMatchProperties properties) {
        this.dataset = dataset;
        this.movies = movies;
        this.interactions = interactions;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ training

    public void retrain() {
        if (!trainLock.tryLock()) {
            log.info("Training is already running, skipping this request");
            return;
        }
        try {
            long start = System.nanoTime();
            ContentModel content = trainContentModel();
            Interactions data = buildInteractions();
            TrainedModels trained = TrainedModels.train(data, content, settings());
            this.models = trained;
            cache.clear();
            log.info("Recommender trained on {} ratings from {} users: {} movies in the collaborative model "
                            + "({} avg neighbours), {} movies with content vectors, {} ms",
                    data.size(), data.userCount(), trained.collaborative().itemCount(),
                    String.format("%.1f", trained.collaborative().averageNeighbors()),
                    content.movieCount(), (System.nanoTime() - start) / 1_000_000);
        } finally {
            trainLock.unlock();
        }
    }

    /** Picks up new CineMatch ratings in the collaborative and popularity models. */
    @Scheduled(fixedDelayString = "${cinematch.recommender.retrain-minutes:30}",
            initialDelayString = "${cinematch.recommender.retrain-minutes:30}",
            timeUnit = TimeUnit.MINUTES)
    public void scheduledRetrain() {
        if (models != null) {
            retrain();
        }
    }

    public RecommenderSettings settings() {
        return RecommenderSettings.from(properties.getRecommender());
    }

    private Interactions buildInteractions() {
        Map<String, Map<Long, Double>> byUser = new HashMap<>();
        for (MovieLensDataset.DatasetRating r : dataset.ratings()) {
            byUser.computeIfAbsent(Interactions.datasetUserKey(r.userId()), key -> new HashMap<>())
                    .put(r.movieId(), r.rating());
        }
        interactions.allInteractions()
                .forEach((userId, ratings) -> byUser.put(Interactions.appUserKey(userId), ratings));
        return new Interactions(byUser);
    }

    private ContentModel trainContentModel() {
        List<ContentModel.MovieFeatures> features = new ArrayList<>();
        for (Movie m : movies.findAll()) {
            features.add(new ContentModel.MovieFeatures(m.getId(), m.getGenreList(), m.getReleaseYear(),
                    dataset.tagsOf(m.getId())));
        }
        return ContentModel.train(features);
    }

    /** Fires after the feedback transaction commits, so the next request sees the new rating. */
    @TransactionalEventListener(fallbackExecution = true)
    public void onFeedback(FeedbackChangedEvent event) {
        feedbackVersions.merge(event.userId(), 1L, Long::sum);
        cache.remove(event.userId());
    }

    // ------------------------------------------------------------------ serving

    public boolean isReady() {
        return models != null;
    }

    public Optional<TrainedModels> models() {
        return Optional.ofNullable(models);
    }

    public HybridRecommender.UserContext contextFor(AppUser user) {
        return new HybridRecommender.UserContext(
                interactions.interactionsOf(user.getId()),
                interactions.excludedMovieIds(user.getId()),
                user.getFavoriteGenreList());
    }

    public List<HybridRecommender.Recommendation> recommendFor(AppUser user, int limit) {
        TrainedModels m = models;
        if (m == null) {
            return List.of();
        }
        long version = feedbackVersions.getOrDefault(user.getId(), 0L);
        CachedRecommendations cached = cache.get(user.getId());
        List<HybridRecommender.Recommendation> recs;
        if (cached != null && cached.models() == m && cached.feedbackVersion() == version) {
            recs = cached.recommendations();
        } else {
            // Computed outside any lock; if feedback arrives meanwhile, the version check rejects this entry next time.
            recs = m.hybrid().recommend(contextFor(user), CACHE_DEPTH);
            cache.put(user.getId(), new CachedRecommendations(m, version, recs));
        }
        return recs.size() > limit ? recs.subList(0, limit) : recs;
    }

    public List<Long> similarTo(long movieId, Set<Long> exclude, int limit) {
        TrainedModels m = models;
        return m == null ? List.of() : m.hybrid().similarTo(movieId, exclude, limit);
    }

    /** "Predicted 4.3★ for you — because you liked A, B; matches Sci-Fi". Empty if already rated or unknown. */
    public Optional<Prediction> predict(AppUser user, long movieId) {
        TrainedModels m = models;
        if (m == null) {
            return Optional.empty();
        }
        Map<Long, Double> ratings = interactions.interactionsOf(user.getId());
        if (ratings.containsKey(movieId)) {
            return Optional.empty();
        }
        HybridRecommender.UserContext context = new HybridRecommender.UserContext(ratings, Set.of(), user.getFavoriteGenreList());
        double mean = m.hybrid().userMean(context);
        ItemCfModel.CfScore score = m.collaborative().score(ratings, mean).get(movieId);
        List<Long> because = m.collaborative().explain(ratings, mean, movieId, 3).stream()
                .map(ItemCfModel.Contribution::ratedMovieId)
                .toList();
        Map<String, Double> taste = m.content().tasteProfile(ratings, mean, user.getFavoriteGenreList());
        List<String> features = m.content().sharedFeatures(taste, movieId, 3);
        if (score == null && features.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Prediction(score == null ? null : score.predictedRating(), because, features));
    }

    /** Rows of "Because you liked X", seeded by the user's most recent ≥ 4★ ratings. */
    public List<SeedRow> becauseYouLiked(AppUser user, int rows, int perRow) {
        TrainedModels m = models;
        if (m == null) {
            return List.of();
        }
        Set<Long> exclude = new HashSet<>(interactions.excludedMovieIds(user.getId()));
        List<SeedRow> result = new ArrayList<>();
        for (UserRating rating : interactions.ratingsOf(user.getId())) {
            if (result.size() >= rows) {
                break;
            }
            long seed = rating.getMovie().getId();
            if (rating.getScore() < 4.0 || !m.collaborative().knows(seed)) {
                continue;
            }
            List<Long> similar = m.hybrid().similarTo(seed, exclude, perRow);
            if (similar.size() >= 6) {
                result.add(new SeedRow(seed, similar));
                exclude.addAll(similar); // keep the rows from repeating each other
            }
        }
        return result;
    }

    /** The user's strongest taste features, e.g. ["Sci-Fi", "time travel", "1990s films"]. */
    public List<String> tasteSummary(AppUser user, int limit) {
        TrainedModels m = models;
        if (m == null) {
            return List.of();
        }
        Map<Long, Double> ratings = interactions.interactionsOf(user.getId());
        HybridRecommender.UserContext context = new HybridRecommender.UserContext(ratings, Set.of(), user.getFavoriteGenreList());
        Map<String, Double> taste = m.content().tasteProfile(ratings, m.hybrid().userMean(context), user.getFavoriteGenreList());
        return m.content().topFeatures(taste, limit);
    }

    public EngineStats stats() {
        TrainedModels m = models;
        if (m == null) {
            return new EngineStats(false, 0, 0, 0, 0, 0, 0, 0, 0, 0, null, 0);
        }
        return new EngineStats(true, m.data().size(), m.data().userCount(), m.data().itemCount(),
                m.collaborative().itemCount(), m.collaborative().similarPairs(), m.collaborative().averageNeighbors(),
                m.content().movieCount(), m.content().featureCount(), m.data().globalMean(), m.trainedAt(),
                m.trainingMillis());
    }
}
