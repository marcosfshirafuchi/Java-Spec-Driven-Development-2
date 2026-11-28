package br.com.ecommerce.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "products", indexes = @Index(columnList = "name"))
public class Product {
    @Id
    public String id = UUID.randomUUID().toString();
    public String name;
    @Column(length = 4000)
    public String description;
    @Column(unique = true, nullable = false)
    public String sku;
    @Column(precision = 10, scale = 2)
    public BigDecimal price;
    public int stock = 0;
    @Enumerated(EnumType.STRING)
    public ProductStatus status = ProductStatus.ACTIVE;
    public String tenantId = "default";
    @ManyToOne(optional = false)
    @JoinColumn(name = "category_id")
    public Category category;
    public Instant createdAt = Instant.now();
    public Instant updatedAt = Instant.now();
}
