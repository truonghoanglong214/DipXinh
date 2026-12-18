package com.dipxinh.booking.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Public customer profile directory exposed by booking module for operations (fitting appointments).
 */
public interface CustomerDirectoryApi {

    record CustomerInfo(
        UUID id,
        UUID shopId,
        UUID userId,
        String contactName,
        String contactPhone,
        String contactEmail
    ) {}

    CustomerInfo findOrCreateWalkInCustomer(UUID shopId, String name, String phone, String email);

    CustomerInfo findOrCreateGuestCustomer(UUID shopId, String name, String phone, String email);

    CustomerInfo findOrCreateAnonymousFittingCustomer(UUID shopId, String name, String phone, String email);

    CustomerInfo findOrCreateStorefrontCustomer(UUID shopId, UUID userId, String name, String phone, String email);

    List<UUID> findCustomerIdsByUserId(UUID userId);

    Optional<CustomerInfo> findById(UUID customerId);

    Map<UUID, CustomerInfo> findAllByIds(Collection<UUID> customerIds);
}
