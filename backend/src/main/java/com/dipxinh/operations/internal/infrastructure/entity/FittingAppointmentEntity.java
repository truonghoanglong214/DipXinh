package com.dipxinh.operations.internal.infrastructure.entity;

import com.dipxinh.operations.internal.domain.FittingAppointmentStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fitting_appointments")
public class FittingAppointmentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private FittingAppointmentStatus status = FittingAppointmentStatus.CONFIRMED;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    protected FittingAppointmentEntity() {}

    public FittingAppointmentEntity(
        UUID shopId,
        UUID customerId,
        Instant startsAt,
        Instant endsAt,
        FittingAppointmentStatus status,
        String notes
    ) {
        this.shopId = shopId;
        this.customerId = customerId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.status = status;
        this.notes = notes;
    }

    public void updateStatus(FittingAppointmentStatus nextStatus) {
        this.status = nextStatus;
    }

    public void reschedule(Instant newStartsAt, Instant newEndsAt) {
        this.startsAt = newStartsAt;
        this.endsAt = newEndsAt;
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getCustomerId() { return customerId; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public FittingAppointmentStatus getStatus() { return status; }
    public String getNotes() { return notes; }
}
