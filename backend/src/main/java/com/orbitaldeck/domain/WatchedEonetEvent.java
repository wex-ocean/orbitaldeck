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

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "watched_eonet_events",
        indexes = {
                @Index(name = "idx_watched_eonet_events_user_id", columnList = "user_id"),
                @Index(name = "idx_watched_eonet_events_eonet_event_id", columnList = "eonet_event_id")
        }
)
public class WatchedEonetEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "eonet_event_id", nullable = false, length = 64)
    private String eonetEventId;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "category_id", nullable = false, length = 64)
    private String categoryId;

    @Column(name = "last_seen_status", nullable = false, length = 32)
    private String lastSeenStatus;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public WatchedEonetEvent() {
    }

    public WatchedEonetEvent(
            AppUser user,
            String eonetEventId,
            String title,
            String categoryId,
            String lastSeenStatus
    ) {
        this.user = user;
        this.eonetEventId = eonetEventId;
        this.title = title;
        this.categoryId = categoryId;
        this.lastSeenStatus = lastSeenStatus;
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

    public String getEonetEventId() {
        return eonetEventId;
    }

    public void setEonetEventId(String eonetEventId) {
        this.eonetEventId = eonetEventId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(String categoryId) {
        this.categoryId = categoryId;
    }

    public String getLastSeenStatus() {
        return lastSeenStatus;
    }

    public void setLastSeenStatus(String lastSeenStatus) {
        this.lastSeenStatus = lastSeenStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
