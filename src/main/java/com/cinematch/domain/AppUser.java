package com.cinematch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/** A CineMatch account. Table is "app_users" because USER is a reserved word in most databases. */
@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String username;

    /** BCrypt hash, never the raw password. */
    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 60)
    private String displayName;

    /** Genres picked during onboarding, pipe separated. */
    @Column(nullable = false, length = 300)
    private String favoriteGenres = "";

    /** False until the user has finished the "pick genres + favourites" onboarding. */
    @Column(nullable = false)
    private boolean onboarded;

    @Column(nullable = false)
    private Instant createdAt;

    protected AppUser() {
    }

    public AppUser(String username, String passwordHash, String displayName) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getDisplayName() { return displayName; }
    public boolean isOnboarded() { return onboarded; }
    public Instant getCreatedAt() { return createdAt; }
    public String getMemberSince() { return Dates.day(createdAt); }

    public void setOnboarded(boolean onboarded) { this.onboarded = onboarded; }

    public List<String> getFavoriteGenreList() {
        if (favoriteGenres == null || favoriteGenres.isBlank()) {
            return List.of();
        }
        return Arrays.asList(favoriteGenres.split("\\|"));
    }

    public void setFavoriteGenreList(List<String> genres) {
        this.favoriteGenres = genres == null ? "" : String.join("|", genres);
    }

    /** First letter for the avatar bubble in the navigation bar. */
    public String getInitial() {
        return displayName == null || displayName.isBlank() ? "?" : displayName.substring(0, 1).toUpperCase();
    }
}
