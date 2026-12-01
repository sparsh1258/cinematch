package com.cinematch.repository;

import com.cinematch.domain.WatchEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface WatchEventRepository extends JpaRepository<WatchEvent, Long> {

    Optional<WatchEvent> findByUserIdAndMovieId(Long userId, Long movieId);

    List<WatchEvent> findByUserIdOrderByWatchedAtDesc(Long userId);

    @Query("select new com.cinematch.repository.UserMovieValue(w.user.id, w.movie.id, w.completion) from WatchEvent w")
    List<UserMovieValue> findAllValues();
}
