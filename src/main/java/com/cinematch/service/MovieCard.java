package com.cinematch.service;

import com.cinematch.domain.Movie;

/**
 * What one poster tile on a page needs: the movie, an optional explanation and an optional
 * predicted rating for the signed-in user.
 */
public record MovieCard(Movie movie, String reason, Double predictedRating) {

    public static MovieCard of(Movie movie) {
        return new MovieCard(movie, null, null);
    }
}
