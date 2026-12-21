package com.orbitaldeck.scheduler;

import com.orbitaldeck.service.ApodService;
import com.orbitaldeck.service.DonkiService;
import com.orbitaldeck.service.EonetService;
import com.orbitaldeck.service.NeoWsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;

@Component
public class TelemetrySnapshotScheduler {

    private static final Logger log = LoggerFactory.getLogger(TelemetrySnapshotScheduler.class);

    private final NeoWsService neoWsService;
    private final DonkiService donkiService;
    private final EonetService eonetService;
    private final ApodService apodService;

    public TelemetrySnapshotScheduler(
            NeoWsService neoWsService,
            DonkiService donkiService,
            EonetService eonetService,
            ApodService apodService
    ) {
        this.neoWsService = neoWsService;
        this.donkiService = donkiService;
        this.eonetService = eonetService;
        this.apodService = apodService;
    }

    @Scheduled(
            fixedDelayString = "${app.scheduling.snapshot-refresh-ms:3600000}",
            initialDelayString = "${app.scheduling.snapshot-initial-delay-ms:3000}"
    )
    public void refreshSnapshots() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        refreshApod();
        refreshDonki();
        refreshEonet();
        refreshNeoWs(today);
    }

    private void refreshApod() {
        try {
            apodService.getApod(null, 6);
            apodService.getApod(null, null);
            log.debug("Refreshed APOD cache and snapshot");
        } catch (RuntimeException ex) {
            log.warn("Scheduled APOD snapshot refresh failed: {}", ex.getMessage());
        }
    }

    private void refreshDonki() {
        try {
            donkiService.getSpaceWeather(null, null);
            log.debug("Refreshed DONKI cache and snapshot");
        } catch (RuntimeException ex) {
            log.warn("Scheduled DONKI snapshot refresh failed: {}", ex.getMessage());
        }
    }

    private void refreshEonet() {
        try {
            eonetService.getEarthEvents(null, null, 30, null);
            log.debug("Refreshed default EONET cache (days=30, status=all)");
        } catch (RuntimeException ex) {
            log.warn("Scheduled EONET default refresh failed: {}", ex.getMessage());
        }
        try {
            eonetService.getEarthEvents(null, "open", 14, null);
            log.debug("Refreshed UI default EONET cache (days=14, status=open)");
        } catch (RuntimeException ex) {
            log.warn("Scheduled EONET UI refresh failed: {}", ex.getMessage());
        }
    }

    private void refreshNeoWs(LocalDate today) {
        try {
            neoWsService.getFeed(today, today.plusDays(6), false, "missDistance", "asc", 0, 20);
            log.debug("Refreshed NEOWS cache and snapshot for {}", today);
        } catch (RuntimeException ex) {
            log.warn("Scheduled NEOWS snapshot refresh failed: {}", ex.getMessage());
        }
    }
}
