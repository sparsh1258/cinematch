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
 * Implicit feedback, the signal real OTT platforms rely on most: how much of the movie the user watched.
 * Finishing a movie is a strong "like" even if the user never rates it.
 */
@Entity
@Table(name = "watch_events", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "movie_id"}))
public class WatchEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(optional = false)
    @JoinColumn(name = "movie_id")
    private Movie movie;

    /** 0.0 = opened and left immediately, 1.0 = watched to the end. */
    @Column(nullable = false)
    private double completion;

    @Column(nullable = false)
    private Instant watchedAt;

    protected WatchEvent() {
    }

    public WatchEvent(AppUser user, Movie movie, double completion) {
        this.user = user;
        this.movie = movie;
        update(completion);
    }

    public void update(double newCompletion) {
        this.completion = Math.max(0.0, Math.min(1.0, newCompletion));
        this.watchedAt = Instant.now();
    }

    public Long getId() { return id; }
    public AppUser getUser() { return user; }
    public Movie getMovie() { return movie; }
    public double getCompletion() { return completion; }
    public Instant getWatchedAt() { return watchedAt; }
    public String getWatchedOn() { return Dates.day(watchedAt); }

    public int getCompletionPercent() {
        return (int) Math.round(completion * 100);
    }
}
