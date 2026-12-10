package com.orbitaldeck.service;

import com.orbitaldeck.domain.TelemetrySnapshot;
import com.orbitaldeck.repository.TelemetrySnapshotRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

@Service
public class SnapshotService {

    private final TelemetrySnapshotRepository telemetrySnapshotRepository;

    public SnapshotService(TelemetrySnapshotRepository telemetrySnapshotRepository) {
        this.telemetrySnapshotRepository = telemetrySnapshotRepository;
    }

    @Transactional
    public void saveSnapshot(String sourceApi, LocalDate snapshotDate, Map<String, Object> payload) {
        if (payload == null) {
            return;
        }
        TelemetrySnapshot snapshot = telemetrySnapshotRepository
                .findBySourceApiAndSnapshotDate(sourceApi, snapshotDate)
                .map(existing -> {
                    existing.setPayload(payload);
                    return existing;
                })
                .orElseGet(() -> new TelemetrySnapshot(sourceApi, snapshotDate, payload));

        telemetrySnapshotRepository.save(snapshot);
    }

    @Transactional(readOnly = true)
    public Optional<TelemetrySnapshot> findLatestSnapshot(String sourceApi) {
        return telemetrySnapshotRepository.findTopBySourceApiOrderBySnapshotDateDesc(sourceApi);
    }
}
