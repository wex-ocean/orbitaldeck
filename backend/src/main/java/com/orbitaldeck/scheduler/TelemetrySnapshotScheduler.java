package com.orbitaldeck.scheduler;

import com.orbitaldeck.service.ApodService;
import com.orbitaldeck.service.DonkiService;
import com.orbitaldeck.service.EonetService;
import com.orbitaldeck.service.NeoWsService;
import com.orbitaldeck.service.WatchlistAlertEvaluator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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
    private final WatchlistAlertEvaluator watchlistAlertEvaluator;
    private final boolean alertsEnabled;

    public TelemetrySnapshotScheduler(
            NeoWsService neoWsService,
            DonkiService donkiService,
            EonetService eonetService,
            ApodService apodService,
            WatchlistAlertEvaluator watchlistAlertEvaluator,
            @Value("${app.scheduling.alerts-enabled:true}") boolean alertsEnabled
    ) {
        this.neoWsService = neoWsService;
        this.donkiService = donkiService;
        this.eonetService = eonetService;
        this.apodService = apodService;
        this.watchlistAlertEvaluator = watchlistAlertEvaluator;
        this.alertsEnabled = alertsEnabled;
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
        if (alertsEnabled) {
            evaluateAlerts();
        }
    }

    private void evaluateAlerts() {
        try {
            int created = watchlistAlertEvaluator.evaluateLatestSnapshots();
            if (created > 0) {
                log.info("Generated {} new watchlist alert(s) from refreshed snapshots", created);
            }
        } catch (RuntimeException ex) {
            log.warn("Scheduled watchlist alert evaluation failed: {}", ex.getMessage());
        }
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
            eonetService.getEarthEvents(null, "open", 14, null);
            log.debug("Refreshed UI default EONET cache (days=14, status=open)");
        } catch (RuntimeException ex) {
            log.warn("Scheduled EONET UI refresh failed: {}", ex.getMessage());
        }
        try {
            eonetService.getEarthEvents(null, null, 30, null);
            log.debug("Refreshed default EONET cache and snapshot (days=30, status=all)");
        } catch (RuntimeException ex) {
            log.warn("Scheduled EONET default refresh failed: {}", ex.getMessage());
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
