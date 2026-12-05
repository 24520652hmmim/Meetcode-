package com.meetcode.user.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;

@Entity @Table(name = "users", schema = "app")
public class User {
    @Id private UUID id;
    @Column(nullable = false, unique = true, length = 32, updatable = false) private String username;
    @Column(nullable = false, unique = true, length = 254, updatable = false) private String email;
    @Column(name = "password_hash", nullable = false, length = 255) private String passwordHash;
    @Column(name = "display_name", nullable = false, length = 80) private String displayName;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private UserStatus status;
    @Column(nullable = false) private int rating;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Version private long version;
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "user_roles", schema = "app",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    protected User() {}
    public static User register(String username, String email, String passwordHash,
                                String displayName, Role userRole, Instant now) {
        User user = new User();
        user.id = UUID.randomUUID();
        user.username = username;
        user.email = email;
        user.passwordHash = passwordHash;
        user.displayName = displayName;
        user.status = UserStatus.ACTIVE;
        user.rating = 1200;
        user.createdAt = now;
        user.updatedAt = now;
        user.roles.add(userRole);
        return user;
    }
    public void renameDisplay(String value, Instant now) { displayName = value; updatedAt = now; }
    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getDisplayName() { return displayName; }
    public UserStatus getStatus() { return status; }
    public int getRating() { return rating; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Set<Role> getRoles() { return Collections.unmodifiableSet(roles); }
    // Intentionally no toString, public credential DTO, rating setter or deletion cascade.
}
