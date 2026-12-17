package com.orbitaldeck.scheduler;

import com.orbitaldeck.client.EonetClient;
import com.orbitaldeck.client.NasaDonkiClient;
import com.orbitaldeck.client.NasaNeoClient;
import com.orbitaldeck.service.SnapshotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class TelemetrySnapshotScheduler {

    private static final Logger log = LoggerFactory.getLogger(TelemetrySnapshotScheduler.class);

    private final NasaNeoClient nasaNeoClient;
    private final NasaDonkiClient nasaDonkiClient;
    private final EonetClient eonetClient;
    private final SnapshotService snapshotService;

    public TelemetrySnapshotScheduler(
            NasaNeoClient nasaNeoClient,
            NasaDonkiClient nasaDonkiClient,
            EonetClient eonetClient,
            SnapshotService snapshotService
    ) {
        this.nasaNeoClient = nasaNeoClient;
        this.nasaDonkiClient = nasaDonkiClient;
        this.eonetClient = eonetClient;
        this.snapshotService = snapshotService;
    }

    @Scheduled(
            fixedDelayString = "${app.scheduling.snapshot-refresh-ms:3600000}",
            initialDelayString = "${app.scheduling.snapshot-initial-delay-ms:60000}"
    )
    public void refreshSnapshots() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        refreshNeoWs(today);
        refreshDonki(today);
        refreshEonet(today);
    }

    private void refreshNeoWs(LocalDate today) {
        try {
            Map<String, Object> feed = nasaNeoClient.getFeed(today.toString(), today.plusDays(6).toString());
            snapshotService.saveSnapshot("NEOWS", today, feed);
            log.debug("Refreshed NEOWS snapshot for {}", today);
        } catch (RuntimeException ex) {
            log.warn("Scheduled NEOWS snapshot refresh failed: {}", ex.getMessage());
        }
    }

    private void refreshDonki(LocalDate today) {
        String startDate = today.minusDays(7).toString();
        String endDate = today.toString();

        List<String> warnings = new java.util.ArrayList<>();
        int successCount = 0;

        List<Map<String, Object>> flr = List.of();
        try {
            List<Map<String, Object>> response = nasaDonkiClient.getSolarFlares(startDate, endDate);
            if (response != null) {
                flr = response;
            }
            successCount++;
        } catch (RuntimeException ex) {
            log.warn("Scheduled DONKI FLR snapshot refresh failed: {}", ex.getMessage());
            warnings.add("FLR stream unavailable (" + ex.getMessage() + ").");
        }

        List<Map<String, Object>> cme = List.of();
        try {
            List<Map<String, Object>> response = nasaDonkiClient.getCoronalMassEjections(startDate, endDate);
            if (response != null) {
                cme = response;
            }
            successCount++;
        } catch (RuntimeException ex) {
            log.warn("Scheduled DONKI CME snapshot refresh failed: {}", ex.getMessage());
            warnings.add("CME stream unavailable (" + ex.getMessage() + ").");
        }

        List<Map<String, Object>> gst = List.of();
        try {
            List<Map<String, Object>> response = nasaDonkiClient.getGeomagneticStorms(startDate, endDate);
            if (response != null) {
                gst = response;
            }
            successCount++;
        } catch (RuntimeException ex) {
            log.warn("Scheduled DONKI GST snapshot refresh failed: {}", ex.getMessage());
            warnings.add("GST stream unavailable (" + ex.getMessage() + ").");
        }

        if (successCount == 0) {
            return;
        }

        if (!warnings.isEmpty() && snapshotService.findLatestSnapshot("DONKI").isPresent()) {
            log.debug("Skipping partial DONKI snapshot overwrite because an existing snapshot is present.");
            return;
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("flr", flr);
        payload.put("cme", cme);
        payload.put("gst", gst);
        if (!warnings.isEmpty()) {
            payload.put("warnings", List.copyOf(warnings));
        }

        snapshotService.saveSnapshot("DONKI", today, payload);
        log.debug("Refreshed DONKI snapshot for {}", today);
    }

    private void refreshEonet(LocalDate today) {
        try {
            Map<String, Object> events = eonetClient.getEventsGeoJson(null, "open", 30, null);
            snapshotService.saveSnapshot("EONET", today, events);
            log.debug("Refreshed EONET snapshot for {}", today);
        } catch (RuntimeException ex) {
            log.warn("Scheduled EONET snapshot refresh failed: {}", ex.getMessage());
        }
    }
}
