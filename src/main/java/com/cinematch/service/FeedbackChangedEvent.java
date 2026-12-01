package com.cinematch.service;

/**
 * Published whenever a user rates, watches or saves a movie.
 * The recommender listens for it to throw away that user's cached recommendations — the two classes
 * never call each other directly, which keeps them loosely coupled (and avoids a circular dependency).
 */
public record FeedbackChangedEvent(long userId) {
}
