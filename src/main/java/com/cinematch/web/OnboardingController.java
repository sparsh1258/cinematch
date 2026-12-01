package com.cinematch.web;

import com.cinematch.domain.AppUser;
import com.cinematch.service.CatalogService;
import com.cinematch.service.CurrentUserService;
import com.cinematch.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;

/**
 * Cold start for new users, in two steps:
 * (1) pick favourite genres, (2) pick at least 3 movies you love from well-known titles in those genres.
 */
@Controller
@RequestMapping("/onboarding")
public class OnboardingController {

    public static final int MIN_FAVORITES = 3;
    private static final int CHOICES = 36;

    private final CurrentUserService currentUser;
    private final CatalogService catalog;
    private final UserService userService;

    public OnboardingController(CurrentUserService currentUser, CatalogService catalog, UserService userService) {
        this.currentUser = currentUser;
        this.catalog = catalog;
        this.userService = userService;
    }

    @GetMapping
    public String chooseGenres(Model model) {
        AppUser user = currentUser.require();
        model.addAttribute("selected", user.getFavoriteGenreList());
        return "onboarding-genres";
    }

    @GetMapping("/movies")
    public String chooseMovies(@RequestParam(name = "genres", required = false) List<String> genres,
                               @RequestParam(name = "few", required = false) String few,
                               Model model) {
        AppUser user = currentUser.require();
        List<String> chosen = genres == null ? List.of() : genres;
        model.addAttribute("genres", chosen);
        model.addAttribute("choices", catalog.onboardingChoices(chosen, CHOICES));
        model.addAttribute("minFavorites", minimumFavorites(user));
        model.addAttribute("tooFew", few != null);
        return "onboarding-movies";
    }

    @PostMapping
    public String finish(@RequestParam(name = "genres", required = false) List<String> genres,
                         @RequestParam(name = "movieIds", required = false) List<Long> movieIds) {
        AppUser user = currentUser.require();
        List<String> chosen = genres == null ? List.of() : genres;
        int picked = movieIds == null ? 0 : movieIds.size();
        if (picked < minimumFavorites(user)) {
            UriComponentsBuilder back = UriComponentsBuilder.fromPath("/onboarding/movies");
            if (!chosen.isEmpty()) {
                back.queryParam("genres", chosen.toArray());
            }
            return "redirect:" + back.queryParam("few", "1").toUriString();
        }
        boolean firstTime = !user.isOnboarded();
        userService.completeOnboarding(user.getId(), chosen, movieIds);
        return firstTime ? "redirect:/?welcome" : "redirect:/profile";
    }

    /** New users must pick 3 favourites; returning users editing their genres don't have to pick again. */
    private static int minimumFavorites(AppUser user) {
        return user.isOnboarded() ? 0 : MIN_FAVORITES;
    }
}
