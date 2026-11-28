package br.com.ecommerce.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {
    @Id
    public String id = UUID.randomUUID().toString();
    public String name;
    @Column(unique = true, nullable = false)
    public String email;
    @JsonIgnore
    public String password;
    @Enumerated(EnumType.STRING)
    public Role role = Role.USER;
    public String tenantId = "default";
    public Instant createdAt = Instant.now();
    public Instant updatedAt = Instant.now();
}
