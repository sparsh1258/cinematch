package com.cinematch.web;

import com.cinematch.domain.Movie;
import com.cinematch.service.CatalogService;
import com.cinematch.service.PosterService;
import com.cinematch.service.TmdbClient;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/**
 * Every poster on every page is {@code <img src="/posters/{id}">}. With a TMDB key this redirects to the
 * real poster; without one it returns a generated SVG. Pages stay fast either way, because the browser
 * loads posters lazily and in parallel, and caches them.
 */
@Controller
public class PosterController {

    private static final MediaType SVG = MediaType.parseMediaType("image/svg+xml;charset=UTF-8");

    private final CatalogService catalog;
    private final TmdbClient tmdb;
    private final PosterService posters;

    public PosterController(CatalogService catalog, TmdbClient tmdb, PosterService posters) {
        this.catalog = catalog;
        this.tmdb = tmdb;
        this.posters = posters;
    }

    @GetMapping("/posters/{id}")
    public ResponseEntity<String> poster(@PathVariable("id") long id) {
        Optional<Movie> movie = catalog.find(id);
        if (movie.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        Optional<String> real = tmdb.posterUrl(movie.get().getTmdbId());
        if (real.isPresent()) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(real.get()))
                    .cacheControl(CacheControl.maxAge(Duration.ofDays(1)))
                    .build();
        }
        return ResponseEntity.ok()
                .contentType(SVG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)))
                .body(posters.placeholderSvg(movie.get()));
    }
}
