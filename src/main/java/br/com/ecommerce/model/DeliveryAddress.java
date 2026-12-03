package br.com.ecommerce.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Registro histórico imutável do endereço de entrega composto ao pedido no checkout.
 */
@Entity
@Table(name = "delivery_addresses")
public class DeliveryAddress {
    @Id
    public String id = UUID.randomUUID().toString();
    @Column(nullable = false)
    public String recipientName;
    @Column(nullable = false)
    public String zipCode;
    @Column(nullable = false)
    public String street;
    @Column(nullable = false)
    public String number;
    public String complement;
    @Column(nullable = false)
    public String neighborhood;
    @Column(nullable = false)
    public String city;
    @Column(nullable = false)
    public String state;
    @Column(nullable = false)
    public String country;
    public Instant createdAt = Instant.now();
}
