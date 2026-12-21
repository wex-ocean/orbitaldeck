package com.orbitaldeck.repository;

import com.orbitaldeck.domain.WatchlistAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WatchlistAlertRepository extends JpaRepository<WatchlistAlert, UUID> {

    boolean existsByUserIdAndDedupeKey(UUID userId, String dedupeKey);

    List<WatchlistAlert> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    List<WatchlistAlert> findAllByUserIdAndAcknowledgedFalseOrderByCreatedAtDesc(UUID userId);

    long countByUserIdAndAcknowledgedFalse(UUID userId);

    Optional<WatchlistAlert> findByIdAndUserId(UUID id, UUID userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE WatchlistAlert a SET a.acknowledged = true WHERE a.user.id = :userId AND a.acknowledged = false")
    int acknowledgeAllByUserId(@Param("userId") UUID userId);
}
