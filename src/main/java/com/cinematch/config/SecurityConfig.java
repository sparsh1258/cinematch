package com.cinematch.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may see what.
 * <ul>
 *   <li>Browsing the catalogue, movie pages, posters and the Model Lab page are public.</li>
 *   <li>Everything that writes data (ratings, watchlist, onboarding...) needs a signed-in user.</li>
 * </ul>
 * Users are loaded by {@link com.cinematch.service.AppUserDetailsService}; Spring Boot wires it in automatically
 * because it is the only {@code UserDetailsService} bean.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/browse", "/lab", "/register", "/login", "/error",
                                "/css/**", "/js/**", "/favicon.svg", "/favicon.ico").permitAll()
                        .requestMatchers(HttpMethod.GET, "/movies/*", "/posters/*", "/api/movies", "/api/movies/**").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/", true)
                        .permitAll())
                .logout(logout -> logout
                        .logoutSuccessUrl("/?signedOut")
                        .permitAll())
                // JSON clients get a plain 401 instead of being redirected to the HTML login page.
                .exceptionHandling(ex -> ex.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        request -> request.getRequestURI().startsWith(request.getContextPath() + "/api/")));
        return http.build();
    }

    /** BCrypt = slow, salted, one-way hash. We never store plain-text passwords. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
