package com.orbitaldeck.repository;

import com.orbitaldeck.domain.WatchedEonetEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WatchedEonetEventRepository extends JpaRepository<WatchedEonetEvent, UUID> {

    List<WatchedEonetEvent> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<WatchedEonetEvent> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndEonetEventId(UUID userId, String eonetEventId);
}
