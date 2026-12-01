package com.cinematch.repository;

import com.cinematch.domain.UserRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface UserRatingRepository extends JpaRepository<UserRating, Long> {

    /** "UserId" is resolved as the nested property path user.id. */
    Optional<UserRating> findByUserIdAndMovieId(Long userId, Long movieId);

    List<UserRating> findByUserIdOrderByRatedAtDesc(Long userId);

    long countByUserId(Long userId);

    @Query("select new com.cinematch.repository.UserMovieValue(r.user.id, r.movie.id, r.score) from UserRating r")
    List<UserMovieValue> findAllValues();
}
