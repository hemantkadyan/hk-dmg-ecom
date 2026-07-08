package com.dmg.hkecom.fulfillment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "shipments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "fulfillment_assignment_id", nullable = false)
    private Long fulfillmentAssignmentId;

    @Column(name = "tracking_number", nullable = false)
    private String trackingNumber;

    @Column(name = "shipped_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant shippedAt = Instant.now();
}
