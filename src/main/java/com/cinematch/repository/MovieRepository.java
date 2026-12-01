package com.cinematch.repository;

import com.cinematch.domain.Movie;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Spring Data generates the implementation of this interface at start-up.
 * Method names like {@code findTop400ByOrderByRatingCountDesc} are parsed into SQL automatically;
 * {@code @Query} is used when the query is easier to write by hand (JPQL works on entities, not tables).
 */
public interface MovieRepository extends JpaRepository<Movie, Long> {

    /**
     * Pass "" for q or genre to mean "any" ('%' + '' + '%' matches everything). Sorting comes from the Pageable.
     * minRatings hides barely-rated movies when sorting by average rating (one 5★ vote is not "top rated").
     */
    @Query("""
            select m from Movie m
            where (lower(m.title) like lower(concat('%', :q, '%'))
                   or lower(coalesce(m.altTitle, '')) like lower(concat('%', :q, '%')))
              and m.genres like concat('%', :genre, '%')
              and m.ratingCount >= :minRatings
            """)
    Page<Movie> search(@Param("q") String q, @Param("genre") String genre, @Param("minRatings") int minRatings,
                       Pageable pageable);

    List<Movie> findTop400ByOrderByRatingCountDesc();

    List<Movie> findByGenresContainingOrderByRatingCountDesc(String genre, Pageable pageable);
}
