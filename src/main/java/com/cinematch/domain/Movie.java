package com.cinematch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.util.Arrays;
import java.util.List;

/**
 * One movie of the catalogue. The primary key is the MovieLens {@code movieId}, so ratings in
 * ratings.csv and rows in this table line up without any mapping table.
 */
@Entity
@Table(name = "movies", indexes = @Index(name = "idx_movies_title", columnList = "title"))
public class Movie {

    public static final String NO_GENRES = "(no genres listed)";

    @Id
    private Long id;

    /** Clean title without the year, articles moved to the front ("The Usual Suspects"). */
    @Column(nullable = false, length = 300)
    private String title;

    /** Original-language or "a.k.a." title, if MovieLens has one. */
    @Column(length = 300)
    private String altTitle;

    /** Named release_year because YEAR is a reserved word in H2. */
    private Integer releaseYear;

    /** Pipe separated, exactly as in movies.csv: "Adventure|Animation|Children". */
    @Column(nullable = false, length = 300)
    private String genres;

    @Column(length = 16)
    private String imdbId;

    private Long tmdbId;

    /** Number of MovieLens ratings (popularity signal shown on cards). */
    @Column(nullable = false)
    private int ratingCount;

    /** Mean MovieLens rating, 0 when nobody rated it. */
    @Column(nullable = false)
    private double averageRating;

    /** JPA needs a no-argument constructor; protected so application code uses the full one. */
    protected Movie() {
    }

    public Movie(Long id, String title, String altTitle, Integer releaseYear, String genres,
                 String imdbId, Long tmdbId, int ratingCount, double averageRating) {
        this.id = id;
        this.title = title;
        this.altTitle = altTitle;
        this.releaseYear = releaseYear;
        this.genres = genres;
        this.imdbId = imdbId;
        this.tmdbId = tmdbId;
        this.ratingCount = ratingCount;
        this.averageRating = averageRating;
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getAltTitle() { return altTitle; }
    public Integer getReleaseYear() { return releaseYear; }
    public String getGenres() { return genres; }
    public String getImdbId() { return imdbId; }
    public Long getTmdbId() { return tmdbId; }
    public int getRatingCount() { return ratingCount; }
    public double getAverageRating() { return averageRating; }

    /** "Adventure|Animation" → ["Adventure", "Animation"]. */
    public List<String> getGenreList() {
        if (genres == null || genres.isBlank() || NO_GENRES.equals(genres)) {
            return List.of();
        }
        return Arrays.asList(genres.split("\\|"));
    }

    public String getPrimaryGenre() {
        List<String> list = getGenreList();
        return list.isEmpty() ? "Movie" : list.get(0);
    }

    public String getDisplayTitle() {
        return releaseYear == null ? title : title + " (" + releaseYear + ")";
    }

    public String getImdbUrl() {
        return imdbId == null || imdbId.isBlank() ? null : "https://www.imdb.com/title/tt" + imdbId + "/";
    }

    public String getTmdbUrl() {
        return tmdbId == null ? null : "https://www.themoviedb.org/movie/" + tmdbId;
    }
}
