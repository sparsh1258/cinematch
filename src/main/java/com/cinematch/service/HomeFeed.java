package com.cinematch.service;

import java.util.List;

/**
 * Everything the home page shows.
 *
 * @param hero       the big banner movie at the top (may be null if the catalogue is still importing)
 * @param rows       the rows below it
 * @param warmingUp  true while the recommender is still training after start-up
 */
public record HomeFeed(MovieCard hero, List<MovieRow> rows, boolean warmingUp) {
}
