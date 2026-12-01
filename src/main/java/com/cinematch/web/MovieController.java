package com.cinematch.web;

import com.cinematch.domain.AppUser;
import com.cinematch.domain.Movie;
import com.cinematch.recommender.RecommendationEngine;
import com.cinematch.service.CatalogService;
import com.cinematch.service.CurrentUserService;
import com.cinematch.service.InteractionService;
import com.cinematch.service.MovieCard;
import com.cinematch.service.MovieRow;
import com.cinematch.service.TmdbClient;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Movie detail page and the feedback actions on it. Every POST ends with a redirect back to the page
 * (Post-Redirect-Get), so refreshing the browser never submits a rating twice.
 */
@Controller
public class MovieController {

    /** What the detail page shows under "Why we think you'll like it". */
    public record PredictionView(Double predictedRating, List<Movie> because, List<String> features) {
    }

    private final CatalogService catalog;
    private final CurrentUserService currentUser;
    private final InteractionService interactions;
    private final RecommendationEngine engine;
    private final TmdbClient tmdb;

    public MovieController(CatalogService catalog, CurrentUserService currentUser, InteractionService interactions,
                           RecommendationEngine engine, TmdbClient tmdb) {
        this.catalog = catalog;
        this.currentUser = currentUser;
        this.interactions = interactions;
        this.engine = engine;
        this.tmdb = tmdb;
    }

    private Movie requireMovie(long id) {
        return catalog.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "We couldn't find that movie."));
    }

    @GetMapping("/movies/{id}")
    public String detail(@PathVariable("id") long id, Model model) {
        Movie movie = requireMovie(id);
        model.addAttribute("movie", movie);

        List<Movie> similar = catalog.byIdsInOrder(engine.similarTo(id, Set.of(), 16));
        model.addAttribute("similarRow", new MovieRow("More like this",
                "People who liked it also liked these, plus movies with similar genres and tags",
                similar.stream().map(MovieCard::of).toList()));

        model.addAttribute("watchInfo", tmdb.watchProviders(movie.getTmdbId()).orElse(null));

        Optional<AppUser> user = currentUser.current();
        if (user.isPresent()) {
            long userId = user.get().getId();
            model.addAttribute("userRating", interactions.ratingOf(userId, id).orElse(null));
            model.addAttribute("inWatchlist", interactions.inWatchlist(userId, id));
            model.addAttribute("watch", interactions.watchOf(userId, id).orElse(null));
            engine.predict(user.get(), id).ifPresent(p -> model.addAttribute("prediction",
                    new PredictionView(p.predictedRating(), catalog.byIdsInOrder(p.becauseMovieIds()), p.sharedFeatures())));
        }
        return "movie";
    }

    @PostMapping("/movies/{id}/rate")
    public String rate(@PathVariable("id") long id, @RequestParam("score") double score, RedirectAttributes redirect) {
        AppUser user = currentUser.require();
        requireMovie(id);
        interactions.rate(user.getId(), id, score);
        redirect.addFlashAttribute("message", "Thanks! Your recommendations have been updated.");
        return "redirect:/movies/" + id;
    }

    @PostMapping("/movies/{id}/unrate")
    public String unrate(@PathVariable("id") long id, RedirectAttributes redirect) {
        AppUser user = currentUser.require();
        interactions.removeRating(user.getId(), id);
        redirect.addFlashAttribute("message", "Rating removed.");
        return "redirect:/movies/" + id;
    }

    @PostMapping("/movies/{id}/watchlist")
    public String toggleWatchlist(@PathVariable("id") long id, RedirectAttributes redirect) {
        AppUser user = currentUser.require();
        requireMovie(id);
        boolean added = interactions.toggleWatchlist(user.getId(), id);
        redirect.addFlashAttribute("message", added ? "Added to My list." : "Removed from My list.");
        return "redirect:/movies/" + id;
    }

    @PostMapping("/movies/{id}/watched")
    public String watched(@PathVariable("id") long id, @RequestParam("completion") double completion,
                          RedirectAttributes redirect) {
        AppUser user = currentUser.require();
        requireMovie(id);
        interactions.recordWatch(user.getId(), id, completion);
        redirect.addFlashAttribute("message", "Watch progress saved. It counts as a signal even without a rating.");
        return "redirect:/movies/" + id;
    }
}
