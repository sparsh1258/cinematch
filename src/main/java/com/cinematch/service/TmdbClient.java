package com.cinematch.service;

import com.cinematch.config.CineMatchProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional integration with The Movie Database (TMDB) for real posters and "where to stream" data
 * (TMDB's watch-provider data comes from JustWatch). Disabled unless {@code TMDB_API_KEY} is set;
 * every failure is swallowed so the app works the same without it. Results are cached in memory.
 */
@Service
public class TmdbClient {

    private static final Logger log = LoggerFactory.getLogger(TmdbClient.class);
    private static final String IMAGE_BASE = "https://image.tmdb.org/t/p/";

    public record WatchProvider(String name, String logoUrl, String kind) {
    }

    public record WatchInfo(String region, String link, List<WatchProvider> providers) {
    }

    private final RestClient rest;
    private final String apiKey;
    private final String region;
    private final Map<Long, Optional<String>> posterCache = new ConcurrentHashMap<>();
    private final Map<Long, Optional<WatchInfo>> providerCache = new ConcurrentHashMap<>();

    public TmdbClient(CineMatchProperties properties) {
        this.apiKey = properties.getTmdb().getApiKey() == null ? "" : properties.getTmdb().getApiKey().trim();
        this.region = properties.getTmdb().getRegion();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3000);
        requestFactory.setReadTimeout(5000);
        this.rest = RestClient.builder()
                .baseUrl("https://api.themoviedb.org/3")
                .requestFactory(requestFactory)
                .build();
    }

    public boolean isEnabled() {
        return !apiKey.isEmpty();
    }

    public String region() {
        return region;
    }

    /** Full URL of the poster image, if TMDB has one. */
    public Optional<String> posterUrl(Long tmdbId) {
        if (!isEnabled() || tmdbId == null) {
            return Optional.empty();
        }
        Optional<String> cached = posterCache.get(tmdbId);
        if (cached != null) {
            return cached;
        }
        try {
            JsonNode movie = rest.get().uri("/movie/{id}?api_key={key}", tmdbId, apiKey).retrieve().body(JsonNode.class);
            String path = movie == null ? null : movie.path("poster_path").asText(null);
            Optional<String> result = path == null || path.isBlank()
                    ? Optional.empty()
                    : Optional.of(IMAGE_BASE + "w342" + path);
            posterCache.put(tmdbId, result); // cache real answers only, so a network blip is retried later
            return result;
        } catch (Exception e) {
            log.debug("TMDB poster lookup failed for {}: {}", tmdbId, e.getMessage());
            return Optional.empty();
        }
    }

    /** Streaming / rent / buy options in the configured region (default India). */
    public Optional<WatchInfo> watchProviders(Long tmdbId) {
        if (!isEnabled() || tmdbId == null) {
            return Optional.empty();
        }
        Optional<WatchInfo> cached = providerCache.get(tmdbId);
        if (cached != null) {
            return cached;
        }
        try {
            JsonNode body = rest.get().uri("/movie/{id}/watch/providers?api_key={key}", tmdbId, apiKey)
                    .retrieve().body(JsonNode.class);
            JsonNode local = body == null ? null : body.path("results").path(region);
            Optional<WatchInfo> result = Optional.empty();
            if (local != null && !local.isMissingNode()) {
                List<WatchProvider> providers = new ArrayList<>();
                addProviders(local.path("flatrate"), "Stream", providers);
                addProviders(local.path("free"), "Free", providers);
                addProviders(local.path("ads"), "With ads", providers);
                addProviders(local.path("rent"), "Rent", providers);
                addProviders(local.path("buy"), "Buy", providers);
                result = Optional.of(new WatchInfo(region, local.path("link").asText(null), providers));
            }
            providerCache.put(tmdbId, result); // cache real answers only
            return result;
        } catch (Exception e) {
            log.debug("TMDB provider lookup failed for {}: {}", tmdbId, e.getMessage());
            return Optional.empty();
        }
    }

    private static void addProviders(JsonNode array, String kind, List<WatchProvider> out) {
        if (!array.isArray()) {
            return;
        }
        for (JsonNode p : array) {
            String name = p.path("provider_name").asText("");
            String logo = p.path("logo_path").asText("");
            boolean duplicate = out.stream().anyMatch(existing -> existing.name().equals(name) && existing.kind().equals(kind));
            if (!name.isEmpty() && !duplicate) {
                out.add(new WatchProvider(name, logo.isEmpty() ? null : IMAGE_BASE + "w92" + logo, kind));
            }
        }
    }
}
