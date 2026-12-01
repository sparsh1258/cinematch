package com.cinematch.repository;

/**
 * A slim (user, movie, value) projection used when the recommender loads every interaction at once.
 * Selecting three numbers is far cheaper than loading full entities with their users and movies.
 */
public record UserMovieValue(Long userId, Long movieId, Double value) {
}
