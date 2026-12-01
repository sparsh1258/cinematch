package com.cinematch.web;

import com.cinematch.domain.AppUser;
import com.cinematch.service.CatalogService;
import com.cinematch.service.CurrentUserService;
import com.cinematch.service.TmdbClient;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

/**
 * Adds attributes every template needs (navigation bar, footer) to every page's model.
 * Limited to the HTML page controllers: without this, every poster image and API call would also
 * look up the current user in the database.
 */
@ControllerAdvice(assignableTypes = {HomeController.class, BrowseController.class, MovieController.class,
        AuthController.class, OnboardingController.class, ProfileController.class, LabController.class})
public class GlobalModelAdvice {

    private final CurrentUserService currentUser;
    private final TmdbClient tmdb;

    public GlobalModelAdvice(CurrentUserService currentUser, TmdbClient tmdb) {
        this.currentUser = currentUser;
        this.tmdb = tmdb;
    }

    @ModelAttribute("currentUser")
    public AppUser currentUser() {
        return currentUser.current().orElse(null);
    }

    @ModelAttribute("allGenres")
    public List<String> allGenres() {
        return CatalogService.GENRES;
    }

    @ModelAttribute("tmdbEnabled")
    public boolean tmdbEnabled() {
        return tmdb.isEnabled();
    }
}
