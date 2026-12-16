package com.meetcode.user.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "rating_histories", schema = "app")
public class RatingHistory {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false, updatable = false) private UUID userId;
    @Column(name = "battle_id", nullable = false, updatable = false) private UUID battleId;
    @Column(name = "old_rating", nullable = false, updatable = false) private int oldRating;
    @Column(name = "new_rating", nullable = false, updatable = false) private int newRating;
    @Column(nullable = false, insertable = false, updatable = false) private int delta;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    protected RatingHistory() {}
    public UUID getId() { return id; }
    public UUID getBattleId() { return battleId; }
    public int getOldRating() { return oldRating; }
    public int getNewRating() { return newRating; }
    public int getDelta() { return delta; }
    public Instant getCreatedAt() { return createdAt; }
}
