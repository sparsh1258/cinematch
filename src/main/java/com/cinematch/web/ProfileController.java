package com.cinematch.web;

import com.cinematch.domain.AppUser;
import com.cinematch.domain.UserRating;
import com.cinematch.recommender.RecommendationEngine;
import com.cinematch.service.CurrentUserService;
import com.cinematch.service.InteractionService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
public class ProfileController {

    /** One bar of the "genres you love" chart. */
    public record GenreShare(String genre, int count, int percent) {
    }

    private final CurrentUserService currentUser;
    private final InteractionService interactions;
    private final RecommendationEngine engine;

    public ProfileController(CurrentUserService currentUser, InteractionService interactions, RecommendationEngine engine) {
        this.currentUser = currentUser;
        this.interactions = interactions;
        this.engine = engine;
    }

    @GetMapping("/profile")
    public String profile(Model model) {
        AppUser user = currentUser.require();
        List<UserRating> ratings = interactions.ratingsOf(user.getId());
        model.addAttribute("ratings", ratings);
        model.addAttribute("history", interactions.historyOf(user.getId()));
        model.addAttribute("watchlistCount", interactions.watchlistOf(user.getId()).size());
        model.addAttribute("genreShares", genreShares(ratings));
        model.addAttribute("taste", engine.tasteSummary(user, 8));
        return "profile";
    }

    @GetMapping("/watchlist")
    public String watchlist(Model model) {
        AppUser user = currentUser.require();
        model.addAttribute("items", interactions.watchlistOf(user.getId()));
        return "watchlist";
    }

    /** Which genres appear most among the movies the user rated 4★ or higher. */
    static List<GenreShare> genreShares(List<UserRating> ratings) {
        Map<String, Integer> counts = new HashMap<>();
        int liked = 0;
        for (UserRating r : ratings) {
            if (r.getScore() >= 4.0) {
                liked++;
                for (String genre : r.getMovie().getGenreList()) {
                    counts.merge(genre, 1, Integer::sum);
                }
            }
        }
        List<GenreShare> shares = new ArrayList<>();
        int total = liked;
        counts.forEach((genre, count) -> shares.add(new GenreShare(genre, count, (int) Math.round(100.0 * count / total))));
        shares.sort((a, b) -> Integer.compare(b.count(), a.count()));
        return shares.size() > 6 ? shares.subList(0, 6) : shares;
    }
}
