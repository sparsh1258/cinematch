package com.cinematch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point. Run this class (or the "CineMatch" run configuration in IntelliJ),
 * then open http://localhost:8080.
 *
 * <ul>
 *   <li>{@code @SpringBootApplication} turns on component scanning for every class under
 *       {@code com.cinematch} and Spring Boot's auto-configuration (Tomcat, JPA, security...).</li>
 *   <li>{@code @EnableScheduling} lets {@code RecommendationEngine} retrain itself in the background.</li>
 *   <li>{@code @ConfigurationPropertiesScan} binds {@code cinematch.*} properties to
 *       {@link com.cinematch.config.CineMatchProperties}.</li>
 * </ul>
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class CineMatchApplication {

    public static void main(String[] args) {
        SpringApplication.run(CineMatchApplication.class, args);
    }
}
