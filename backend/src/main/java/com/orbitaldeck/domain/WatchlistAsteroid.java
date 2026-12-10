package com.orbitaldeck.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "watchlist_asteroids",
        indexes = {
                @Index(name = "idx_watchlist_asteroids_neo_reference_id", columnList = "neo_reference_id"),
                @Index(name = "idx_watchlist_asteroids_user_id", columnList = "user_id")
        }
)
public class WatchlistAsteroid {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "neo_reference_id", nullable = false, length = 64)
    private String neoReferenceId;

    @Column(name = "asteroid_name", nullable = false, length = 255)
    private String asteroidName;

    @Column(name = "alert_threshold_lunar_dist", nullable = false, precision = 10, scale = 4)
    private BigDecimal alertThresholdLunarDist;

    @Column(name = "notify_on_hazardous", nullable = false)
    private boolean notifyOnHazardous = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public WatchlistAsteroid() {
    }

    public WatchlistAsteroid(
            AppUser user,
            String neoReferenceId,
            String asteroidName,
            BigDecimal alertThresholdLunarDist,
            boolean notifyOnHazardous
    ) {
        this.user = user;
        this.neoReferenceId = neoReferenceId;
        this.asteroidName = asteroidName;
        this.alertThresholdLunarDist = alertThresholdLunarDist;
        this.notifyOnHazardous = notifyOnHazardous;
    }

    @PrePersist
    void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public AppUser getUser() {
        return user;
    }

    public void setUser(AppUser user) {
        this.user = user;
    }

    public String getNeoReferenceId() {
        return neoReferenceId;
    }

    public void setNeoReferenceId(String neoReferenceId) {
        this.neoReferenceId = neoReferenceId;
    }

    public String getAsteroidName() {
        return asteroidName;
    }

    public void setAsteroidName(String asteroidName) {
        this.asteroidName = asteroidName;
    }

    public BigDecimal getAlertThresholdLunarDist() {
        return alertThresholdLunarDist;
    }

    public void setAlertThresholdLunarDist(BigDecimal alertThresholdLunarDist) {
        this.alertThresholdLunarDist = alertThresholdLunarDist;
    }

    public boolean isNotifyOnHazardous() {
        return notifyOnHazardous;
    }

    public void setNotifyOnHazardous(boolean notifyOnHazardous) {
        this.notifyOnHazardous = notifyOnHazardous;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
