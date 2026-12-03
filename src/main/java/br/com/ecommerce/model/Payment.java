package br.com.ecommerce.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {
    @Id
    public String id = UUID.randomUUID().toString();
    @OneToOne(optional = false)
    @JoinColumn(name = "order_id", unique = true)
    public PurchaseOrder order;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 32, nullable = false)
    public PaymentStatus status = PaymentStatus.AWAITING_CONFIRMATION;
    public String externalId;
    public String idempotencyKey;
    @Version
    public Long version;
    public Instant createdAt = Instant.now();
    public Instant updatedAt = Instant.now();
}
