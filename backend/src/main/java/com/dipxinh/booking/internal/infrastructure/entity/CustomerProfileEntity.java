package com.dipxinh.booking.internal.infrastructure.entity;

import com.dipxinh.shared.util.PhoneNormalizer;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Entity
@Table(
    name = "customer_profiles",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_customer_profiles_shop_id", columnNames = {"shop_id", "id"}),
        @UniqueConstraint(name = "uk_customer_profiles_shop_user", columnNames = {"shop_id", "user_id"})
    }
)
public class CustomerProfileEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "shop_id", nullable = false)
    private UUID shopId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "contact_name", nullable = false, length = 160)
    private String contactName;

    @Column(name = "contact_email", length = 320)
    private String contactEmail;

    @Column(name = "contact_phone", length = 40)
    private String contactPhone;

    @Column(name = "normalized_phone", length = 32)
    private String normalizedPhone;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "measurements", nullable = false, columnDefinition = "jsonb")
    private String measurements = "{}";

    protected CustomerProfileEntity() {}

    public CustomerProfileEntity(
        UUID shopId,
        UUID userId,
        String contactName,
        String contactEmail,
        String contactPhone
    ) {
        this.shopId = shopId;
        this.userId = userId;
        this.contactName = contactName;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.normalizedPhone = PhoneNormalizer.normalize(contactPhone);
        this.measurements = "{}";
    }

    public void updateContactInfo(String contactName, String contactEmail, String contactPhone) {
        if (contactName != null && !contactName.isBlank()) {
            this.contactName = contactName.trim();
        }
        if (contactEmail != null && !contactEmail.isBlank()) {
            this.contactEmail = contactEmail.trim();
        }
        if (contactPhone != null && !contactPhone.isBlank()) {
            this.contactPhone = contactPhone.trim();
            this.normalizedPhone = PhoneNormalizer.normalize(this.contactPhone);
        }
    }

    public void linkUserId(UUID userId) {
        if (this.userId == null && userId != null) {
            this.userId = userId;
        }
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getUserId() { return userId; }
    public String getContactName() { return contactName; }
    public String getContactEmail() { return contactEmail; }
    public String getContactPhone() { return contactPhone; }
    public String getNormalizedPhone() { return normalizedPhone; }
    public String getMeasurements() { return measurements; }
}
