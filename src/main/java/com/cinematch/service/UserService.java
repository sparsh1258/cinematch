package com.cinematch.service;

import com.cinematch.domain.AppUser;
import com.cinematch.repository.AppUserRepository;
import com.cinematch.repository.MovieRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Sign-up and onboarding. */
@Service
public class UserService {

    /** Thrown when someone tries to register a username that already exists. */
    public static class UsernameTakenException extends RuntimeException {
        public UsernameTakenException(String username) {
            super("The username '" + username + "' is already taken");
        }
    }

    /** Rating given to each movie picked as a favourite during onboarding. */
    public static final double FAVORITE_SCORE = 5.0;

    private final AppUserRepository users;
    private final MovieRepository movies;
    private final PasswordEncoder passwordEncoder;
    private final InteractionService interactions;
    private final ApplicationEventPublisher events;

    public UserService(AppUserRepository users, MovieRepository movies, PasswordEncoder passwordEncoder,
                       InteractionService interactions, ApplicationEventPublisher events) {
        this.users = users;
        this.movies = movies;
        this.passwordEncoder = passwordEncoder;
        this.interactions = interactions;
        this.events = events;
    }

    @Transactional
    public AppUser register(String username, String displayName, String rawPassword) {
        String cleanUsername = username.trim();
        if (users.existsByUsernameIgnoreCase(cleanUsername)) {
            throw new UsernameTakenException(cleanUsername);
        }
        String name = displayName == null || displayName.isBlank() ? cleanUsername : displayName.trim();
        return users.save(new AppUser(cleanUsername, passwordEncoder.encode(rawPassword), name));
    }

    /**
     * Saves the chosen genres and rates every chosen favourite 5★. Those few ratings are enough for the
     * content model (and a little collaborative signal) to personalise the very first home page.
     * Re-running it later ("Edit favourite genres") never overwrites a rating the user already gave.
     */
    @Transactional
    public void completeOnboarding(long userId, List<String> genres, List<Long> favoriteMovieIds) {
        AppUser user = users.findById(userId).orElseThrow(() -> new IllegalArgumentException("Unknown user " + userId));
        List<String> validGenres = genres == null ? List.of()
                : genres.stream().filter(CatalogService.GENRES::contains).distinct().toList();
        user.setFavoriteGenreList(validGenres);
        user.setOnboarded(true);
        if (favoriteMovieIds != null) {
            for (Long movieId : favoriteMovieIds.stream().distinct().toList()) {
                if (movieId != null && movies.existsById(movieId) && interactions.ratingOf(userId, movieId).isEmpty()) {
                    interactions.rate(userId, movieId, FAVORITE_SCORE);
                }
            }
        }
        // Genres feed the taste profile too, so cached recommendations must be refreshed even with no new ratings.
        events.publishEvent(new FeedbackChangedEvent(userId));
    }
}
