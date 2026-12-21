package com.orbitaldeck.repository;

import com.orbitaldeck.domain.WatchlistAsteroid;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WatchlistAsteroidRepository extends JpaRepository<WatchlistAsteroid, UUID> {

    @Query("SELECT w FROM WatchlistAsteroid w JOIN FETCH w.user")
    List<WatchlistAsteroid> findAllWithUser();

    List<WatchlistAsteroid> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    List<WatchlistAsteroid> findAllByNeoReferenceId(String neoReferenceId);

    Optional<WatchlistAsteroid> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndNeoReferenceId(UUID userId, String neoReferenceId);
}
