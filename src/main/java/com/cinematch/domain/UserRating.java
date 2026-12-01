package com.cinematch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * Explicit feedback: "I give this movie 4 stars". One row per (user, movie); rating again updates it.
 * {@code @ManyToOne} is loaded eagerly by default, so templates can show {@code rating.movie.title}.
 */
@Entity
@Table(name = "user_ratings", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "movie_id"}))
public class UserRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "movie_id")
    private Movie movie;

    /** 0.5 – 5.0 stars, same scale as MovieLens. */
    @Column(nullable = false)
    private double score;

    @Column(nullable = false)
    private Instant ratedAt;

    protected UserRating() {
    }

    public UserRating(AppUser user, Movie movie, double score) {
        this.user = user;
        this.movie = movie;
        update(score);
    }

    public void update(double newScore) {
        this.score = newScore;
        this.ratedAt = Instant.now();
    }

    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public Movie getMovie() { return movie; }
    public double getScore() { return score; }
    public Instant getRatedAt() { return ratedAt; }
    public String getRatedOn() { return Dates.day(ratedAt); }
}
