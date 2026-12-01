package com.cinematch.service;

import com.cinematch.domain.Movie;
import com.cinematch.domain.UserRating;
import com.cinematch.domain.WatchEvent;
import com.cinematch.domain.WatchlistItem;
import com.cinematch.recommender.RatingMath;
import com.cinematch.repository.AppUserRepository;
import com.cinematch.repository.MovieRepository;
import com.cinematch.repository.UserMovieValue;
import com.cinematch.repository.UserRatingRepository;
import com.cinematch.repository.WatchEventRepository;
import com.cinematch.repository.WatchlistRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Everything a user does with a movie: ratings (explicit feedback), watch progress (implicit feedback)
 * and the watchlist. Writes publish a {@link FeedbackChangedEvent}; reads turn the raw rows into the
 * movie → score map the recommender understands.
 */
@Service
public class InteractionService {

    private final UserRatingRepository ratings;
    private final WatchEventRepository watches;
    private final WatchlistRepository watchlist;
    private final MovieRepository movies;
    private final AppUserRepository users;
    private final ApplicationEventPublisher events;

    public InteractionService(UserRatingRepository ratings, WatchEventRepository watches, WatchlistRepository watchlist,
                              MovieRepository movies, AppUserRepository users, ApplicationEventPublisher events) {
        this.ratings = ratings;
        this.watches = watches;
        this.watchlist = watchlist;
        this.movies = movies;
        this.users = users;
        this.events = events;
    }

    /**
     * How a watch maps onto the star scale when the user never rated the movie.
     * Finishing a movie is a clear "liked it"; abandoning it early is a clear "didn't".
     */
    public static double implicitScore(double completion) {
        if (completion >= 0.9) {
            return 4.0;
        }
        if (completion >= 0.5) {
            return 3.5;
        }
        if (completion >= 0.2) {
            return 2.5;
        }
        return 1.5;
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public void rate(long userId, long movieId, double score) {
        double stars = RatingMath.toHalfStars(score);
        Optional<UserRating> existing = ratings.findByUserIdAndMovieId(userId, movieId);
        if (existing.isPresent()) {
            existing.get().update(stars); // managed entity: Hibernate writes the change at commit ("dirty checking")
        } else {
            ratings.save(new UserRating(users.getReferenceById(userId), requireMovie(movieId), stars));
        }
        events.publishEvent(new FeedbackChangedEvent(userId));
    }

    @Transactional
    public void removeRating(long userId, long movieId) {
        ratings.findByUserIdAndMovieId(userId, movieId).ifPresent(ratings::delete);
        events.publishEvent(new FeedbackChangedEvent(userId));
    }

    /** @return true if the movie is now on the watchlist, false if it was removed */
    @Transactional
    public boolean toggleWatchlist(long userId, long movieId) {
        Optional<WatchlistItem> existing = watchlist.findByUserIdAndMovieId(userId, movieId);
        boolean added;
        if (existing.isPresent()) {
            watchlist.delete(existing.get());
            added = false;
        } else {
            watchlist.save(new WatchlistItem(users.getReferenceById(userId), requireMovie(movieId)));
            added = true;
        }
        events.publishEvent(new FeedbackChangedEvent(userId));
        return added;
    }

    @Transactional
    public void recordWatch(long userId, long movieId, double completion) {
        Optional<WatchEvent> existing = watches.findByUserIdAndMovieId(userId, movieId);
        if (existing.isPresent()) {
            existing.get().update(completion);
        } else {
            watches.save(new WatchEvent(users.getReferenceById(userId), requireMovie(movieId), completion));
        }
        events.publishEvent(new FeedbackChangedEvent(userId));
    }

    private Movie requireMovie(long movieId) {
        return movies.findById(movieId).orElseThrow(() -> new IllegalArgumentException("Unknown movie: " + movieId));
    }

    // ------------------------------------------------------------------ reads for the recommender

    /** movie → score for one user. Explicit ratings win over implicit watch scores. */
    @Transactional(readOnly = true)
    public Map<Long, Double> interactionsOf(long userId) {
        Map<Long, Double> result = new HashMap<>();
        for (WatchEvent w : watches.findByUserIdOrderByWatchedAtDesc(userId)) {
            result.put(w.getMovie().getId(), implicitScore(w.getCompletion()));
        }
        for (UserRating r : ratings.findByUserIdOrderByRatedAtDesc(userId)) {
            result.put(r.getMovie().getId(), r.getScore());
        }
        return result;
    }

    /** user → (movie → score) for every CineMatch user, used when retraining the models. */
    @Transactional(readOnly = true)
    public Map<Long, Map<Long, Double>> allInteractions() {
        Map<Long, Map<Long, Double>> result = new HashMap<>();
        for (UserMovieValue w : watches.findAllValues()) {
            result.computeIfAbsent(w.userId(), id -> new HashMap<>()).put(w.movieId(), implicitScore(w.value()));
        }
        for (UserMovieValue r : ratings.findAllValues()) {
            result.computeIfAbsent(r.userId(), id -> new HashMap<>()).put(r.movieId(), r.value());
        }
        return result;
    }

    /** Movies never to recommend to this user again: already rated, already watched, or already saved. */
    @Transactional(readOnly = true)
    public Set<Long> excludedMovieIds(long userId) {
        Set<Long> excluded = new HashSet<>();
        ratings.findByUserIdOrderByRatedAtDesc(userId).forEach(r -> excluded.add(r.getMovie().getId()));
        watches.findByUserIdOrderByWatchedAtDesc(userId).forEach(w -> excluded.add(w.getMovie().getId()));
        watchlist.findByUserIdOrderByAddedAtDesc(userId).forEach(i -> excluded.add(i.getMovie().getId()));
        return excluded;
    }

    // ------------------------------------------------------------------ reads for pages

    @Transactional(readOnly = true)
    public Optional<Double> ratingOf(long userId, long movieId) {
        return ratings.findByUserIdAndMovieId(userId, movieId).map(UserRating::getScore);
    }

    @Transactional(readOnly = true)
    public boolean inWatchlist(long userId, long movieId) {
        return watchlist.existsByUserIdAndMovieId(userId, movieId);
    }

    @Transactional(readOnly = true)
    public Optional<WatchEvent> watchOf(long userId, long movieId) {
        return watches.findByUserIdAndMovieId(userId, movieId);
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<UserRating> ratingsOf(long userId) {
        return ratings.findByUserIdOrderByRatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public List<WatchlistItem> watchlistOf(long userId) {
        return watchlist.findByUserIdOrderByAddedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public List<WatchEvent> historyOf(long userId) {
        return watches.findByUserIdOrderByWatchedAtDesc(userId);
    }
}
