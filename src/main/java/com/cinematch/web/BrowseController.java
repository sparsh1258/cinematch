package com.cinematch.web;

import com.cinematch.domain.Movie;
import com.cinematch.service.CatalogService;
import com.cinematch.service.MovieCard;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Controller
public class BrowseController {

    private static final List<String[]> SORTS = List.of(
            new String[]{"popular", "Most popular"},
            new String[]{"rating", "Highest rated"},
            new String[]{"newest", "Newest"},
            new String[]{"title", "Title A–Z"});

    private final CatalogService catalog;

    public BrowseController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/browse")
    public String browse(@RequestParam(name = "q", defaultValue = "") String q,
                         @RequestParam(name = "genre", defaultValue = "") String genre,
                         @RequestParam(name = "sort", defaultValue = "popular") String sort,
                         @RequestParam(name = "page", defaultValue = "0") int page,
                         Model model) {
        Page<Movie> results = catalog.browse(q, genre, sort, page);
        model.addAttribute("results", results);
        model.addAttribute("cards", results.getContent().stream().map(MovieCard::of).toList());
        model.addAttribute("q", q);
        model.addAttribute("genre", genre);
        model.addAttribute("sort", sort);
        model.addAttribute("sorts", SORTS);
        return "browse";
    }
}
