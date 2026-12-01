package com.cinematch.web;

import com.cinematch.domain.AppUser;
import com.cinematch.domain.Movie;
import com.cinematch.recommender.HybridRecommender;
import com.cinematch.recommender.RecommendationEngine;
import com.cinematch.service.CatalogService;
import com.cinematch.service.CurrentUserService;
import com.cinematch.service.HomeFeedService;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JSON REST API — the same data the web pages use, ready for a React or mobile front end.
 * <pre>
 *   GET /api/movies?q=matrix&amp;genre=Sci-Fi&amp;page=0
 *   GET /api/movies/2571
 *   GET /api/movies/2571/similar
 *   GET /api/me/recommendations?limit=20      (signed in)
 * </pre>
 * Records are serialised to JSON by Jackson automatically.
 */
@RestController
@RequestMapping("/api")
public class ApiController {

    public record MovieDto(long id, String title, Integer year, List<String> genres, int ratingCount,
                           double averageRating, String posterUrl, String imdbUrl) {
        static MovieDto of(Movie m) {
            return new MovieDto(m.getId(), m.getTitle(), m.getReleaseYear(), m.getGenreList(), m.getRatingCount(),
                    Math.round(m.getAverageRating() * 100) / 100.0, "/posters/" + m.getId(), m.getImdbUrl());
        }
    }

    public record PageDto<T>(List<T> content, int page, int totalPages, long totalElements) {
    }

    public record RecommendationDto(MovieDto movie, double score, String source, String reason, Double predictedRating) {
    }

    private final CatalogService catalog;
    private final RecommendationEngine engine;
    private final CurrentUserService currentUser;

    public ApiController(CatalogService catalog, RecommendationEngine engine, CurrentUserService currentUser) {
        this.catalog = catalog;
        this.engine = engine;
        this.currentUser = currentUser;
    }

    @GetMapping("/movies")
    public PageDto<MovieDto> movies(@RequestParam(name = "q", defaultValue = "") String q,
                                    @RequestParam(name = "genre", defaultValue = "") String genre,
                                    @RequestParam(name = "sort", defaultValue = "popular") String sort,
                                    @RequestParam(name = "page", defaultValue = "0") int page) {
        Page<Movie> result = catalog.browse(q, genre, sort, page);
        return new PageDto<>(result.getContent().stream().map(MovieDto::of).toList(),
                result.getNumber(), result.getTotalPages(), result.getTotalElements());
    }

    @GetMapping("/movies/{id}")
    public MovieDto movie(@PathVariable("id") long id) {
        return catalog.find(id).map(MovieDto::of)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown movie " + id));
    }

    @GetMapping("/movies/{id}/similar")
    public List<MovieDto> similar(@PathVariable("id") long id,
                                  @RequestParam(name = "limit", defaultValue = "12") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return catalog.byIdsInOrder(engine.similarTo(id, Set.of(), safeLimit)).stream().map(MovieDto::of).toList();
    }

    @GetMapping("/me/recommendations")
    public List<RecommendationDto> recommendations(@RequestParam(name = "limit", defaultValue = "20") int limit) {
        AppUser user = currentUser.require();
        List<HybridRecommender.Recommendation> recs = engine.recommendFor(user, Math.max(1, Math.min(limit, 60)));
        Set<Long> ids = new HashSet<>();
        recs.forEach(r -> {
            ids.add(r.movieId());
            if (r.becauseMovieId() != null) {
                ids.add(r.becauseMovieId());
            }
        });
        Map<Long, Movie> movies = catalog.byIds(ids);
        return recs.stream()
                .filter(r -> movies.containsKey(r.movieId()))
                .map(r -> new RecommendationDto(MovieDto.of(movies.get(r.movieId())), Math.round(r.score() * 1000) / 1000.0,
                        r.source().name(), HomeFeedService.reasonFor(r, movies), r.predictedRating()))
                .toList();
    }
}
