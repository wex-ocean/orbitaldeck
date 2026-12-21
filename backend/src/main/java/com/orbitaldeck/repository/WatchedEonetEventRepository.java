package com.orbitaldeck.repository;

import com.orbitaldeck.domain.WatchedEonetEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WatchedEonetEventRepository extends JpaRepository<WatchedEonetEvent, UUID> {

    @Query("SELECT e FROM WatchedEonetEvent e JOIN FETCH e.user")
    List<WatchedEonetEvent> findAllWithUser();

    List<WatchedEonetEvent> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<WatchedEonetEvent> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndEonetEventId(UUID userId, String eonetEventId);
}
