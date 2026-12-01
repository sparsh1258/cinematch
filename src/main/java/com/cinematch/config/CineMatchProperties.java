package com.cinematch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed view of every {@code cinematch.*} line in application.properties.
 * Spring Boot calls the setters at start-up ("relaxed binding": {@code data-dir} → {@code setDataDir}).
 */
@ConfigurationProperties(prefix = "cinematch")
public class CineMatchProperties {

    private String dataDir = "./data";
    private String datasetUrl = "https://files.grouplens.org/datasets/movielens/ml-latest-small.zip";
    private boolean autoDownload = true;
    private final Demo demo = new Demo();
    private final Recommender recommender = new Recommender();
    private final Tmdb tmdb = new Tmdb();

    public String getDataDir() { return dataDir; }
    public void setDataDir(String dataDir) { this.dataDir = dataDir; }
    public String getDatasetUrl() { return datasetUrl; }
    public void setDatasetUrl(String datasetUrl) { this.datasetUrl = datasetUrl; }
    public boolean isAutoDownload() { return autoDownload; }
    public void setAutoDownload(boolean autoDownload) { this.autoDownload = autoDownload; }
    public Demo getDemo() { return demo; }
    public Recommender getRecommender() { return recommender; }
    public Tmdb getTmdb() { return tmdb; }

    public static class Demo {
        private boolean enabled = true;
        private String username = "demo";
        private String password = "demo1234";

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }

    public static class Recommender {
        /** How many similar movies each movie remembers in the collaborative model. */
        private int neighbors = 50;
        /** Movies with fewer ratings than this are left out of the collaborative model. */
        private int minItemRatings = 10;
        /** λ in n/(n+λ): shrinks similarities that are based on few co-raters. */
        private double shrinkage = 10;
        /** m in the Bayesian average: how many "average" votes every movie starts with. */
        private int popularityPriorVotes = 20;
        /** Movies with fewer ratings than this are never recommended (too obscure / noisy). */
        private int minRatingsToRecommend = 5;
        /** Background retraining interval. */
        private int retrainMinutes = 30;

        public int getNeighbors() { return neighbors; }
        public void setNeighbors(int neighbors) { this.neighbors = neighbors; }
        public int getMinItemRatings() { return minItemRatings; }
        public void setMinItemRatings(int minItemRatings) { this.minItemRatings = minItemRatings; }
        public double getShrinkage() { return shrinkage; }
        public void setShrinkage(double shrinkage) { this.shrinkage = shrinkage; }
        public int getPopularityPriorVotes() { return popularityPriorVotes; }
        public void setPopularityPriorVotes(int popularityPriorVotes) { this.popularityPriorVotes = popularityPriorVotes; }
        public int getMinRatingsToRecommend() { return minRatingsToRecommend; }
        public void setMinRatingsToRecommend(int minRatingsToRecommend) { this.minRatingsToRecommend = minRatingsToRecommend; }
        public int getRetrainMinutes() { return retrainMinutes; }
        public void setRetrainMinutes(int retrainMinutes) { this.retrainMinutes = retrainMinutes; }
    }

    public static class Tmdb {
        private String apiKey = "";
        private String region = "IN";

        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getRegion() { return region; }
        public void setRegion(String region) { this.region = region; }
    }
}
