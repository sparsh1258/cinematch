package com.cinematch.service;

import com.cinematch.domain.Movie;
import com.cinematch.repository.MovieRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Read-only access to the movie catalogue: search, browse, lookups. */
@Service
public class CatalogService {

    /** The 19 MovieLens genres. */
    public static final List<String> GENRES = List.of(
            "Action", "Adventure", "Animation", "Children", "Comedy", "Crime", "Documentary", "Drama",
            "Fantasy", "Film-Noir", "Horror", "IMAX", "Musical", "Mystery", "Romance", "Sci-Fi",
            "Thriller", "War", "Western");

    public static final int PAGE_SIZE = 24;

    /** When sorting by average rating, ignore movies with fewer ratings than this. */
    private static final int MIN_RATINGS_FOR_RATING_SORT = 20;

    private final MovieRepository movies;

    public CatalogService(MovieRepository movies) {
        this.movies = movies;
    }

    public Page<Movie> browse(String query, String genre, String sort, int page) {
        String key = sort == null ? "" : sort;
        Sort order = switch (key) {
            case "rating" -> Sort.by(Sort.Direction.DESC, "averageRating").and(Sort.by(Sort.Direction.DESC, "ratingCount"));
            case "newest" -> Sort.by(Sort.Direction.DESC, "releaseYear").and(Sort.by(Sort.Direction.DESC, "ratingCount"));
            case "title" -> Sort.by(Sort.Direction.ASC, "title");
            default -> Sort.by(Sort.Direction.DESC, "ratingCount");
        };
        int minRatings = "rating".equals(key) ? MIN_RATINGS_FOR_RATING_SORT : 0;
        return movies.search(query == null ? "" : query.trim(), genre == null ? "" : genre.trim(), minRatings,
                PageRequest.of(Math.max(0, page), PAGE_SIZE, order));
    }

    public Optional<Movie> find(long id) {
        return movies.findById(id);
    }

    public Map<Long, Movie> byIds(Collection<Long> ids) {
        Map<Long, Movie> result = new HashMap<>();
        movies.findAllById(ids).forEach(m -> result.put(m.getId(), m));
        return result;
    }

    /** Same order as {@code ids}; unknown ids are skipped. */
    public List<Movie> byIdsInOrder(List<Long> ids) {
        Map<Long, Movie> map = byIds(ids);
        return ids.stream().map(map::get).filter(Objects::nonNull).toList();
    }

    public List<Movie> popular(int limit, Set<Long> exclude) {
        return movies.findTop400ByOrderByRatingCountDesc().stream()
                .filter(m -> !exclude.contains(m.getId()))
                .limit(limit)
                .toList();
    }

    public List<Movie> popularInGenre(String genre, int limit, Set<Long> exclude) {
        int fetch = Math.min(400, limit + exclude.size());
        return movies.findByGenresContainingOrderByRatingCountDesc(genre, PageRequest.of(0, Math.max(fetch, limit))).stream()
                .filter(m -> !exclude.contains(m.getId()))
                .limit(limit)
                .toList();
    }

    /** Well-known movies to pick favourites from during onboarding, matching any of the chosen genres. */
    public List<Movie> onboardingChoices(List<String> genres, int limit) {
        return movies.findTop400ByOrderByRatingCountDesc().stream()
                .filter(m -> genres == null || genres.isEmpty() || m.getGenreList().stream().anyMatch(genres::contains))
                .limit(limit)
                .toList();
    }

    public long count() {
        return movies.count();
    }
}
