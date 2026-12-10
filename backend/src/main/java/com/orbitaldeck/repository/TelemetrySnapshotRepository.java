package com.orbitaldeck.repository;

import com.orbitaldeck.domain.TelemetrySnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface TelemetrySnapshotRepository extends JpaRepository<TelemetrySnapshot, UUID> {

    Optional<TelemetrySnapshot> findBySourceApiAndSnapshotDate(String sourceApi, LocalDate snapshotDate);

    Optional<TelemetrySnapshot> findTopBySourceApiOrderBySnapshotDateDesc(String sourceApi);
}
