package com.meetcode.user.domain;

import jakarta.persistence.*;

@Entity @Table(name = "roles", schema = "app")
public class Role {
    @Id private Short id;
    @Column(nullable = false, unique = true, length = 32) private String name;
    protected Role() {}
    public Short getId() { return id; }
    public String getName() { return name; }
}
