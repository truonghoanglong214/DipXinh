package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataCustomerProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class DefaultCustomerDirectoryApi implements CustomerDirectoryApi {

    private final SpringDataCustomerProfileRepository customerRepo;

    public DefaultCustomerDirectoryApi(SpringDataCustomerProfileRepository customerRepo) {
        this.customerRepo = customerRepo;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CustomerInfo findOrCreateWalkInCustomer(UUID shopId, String name, String phone, String email) {
        String normalizedPhone = phone != null ? phone.trim() : "";
        String normalizedName = name != null ? name.trim() : "";
        String normalizedEmail = email != null && !email.isBlank() ? email.trim() : null;

        CustomerProfileEntity entity = customerRepo.findFirstByShopIdAndContactPhone(shopId, normalizedPhone)
            .map(existing -> {
                existing.updateContactInfo(normalizedName, normalizedEmail, normalizedPhone);
                return customerRepo.save(existing);
            })
            .orElseGet(() -> customerRepo.save(new CustomerProfileEntity(
                shopId,
                null,
                normalizedName,
                normalizedEmail,
                normalizedPhone
            )));
        return toInfo(entity);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CustomerInfo findOrCreateStorefrontCustomer(UUID shopId, UUID userId, String name, String phone, String email) {
        String normalizedPhone = phone != null ? phone.trim() : "";
        String normalizedName = name != null ? name.trim() : "";
        String normalizedEmail = email != null && !email.isBlank() ? email.trim() : null;

        CustomerProfileEntity entity = customerRepo.findByShopIdAndUserId(shopId, userId)
            .map(existing -> {
                existing.updateContactInfo(normalizedName, normalizedEmail, normalizedPhone);
                return customerRepo.save(existing);
            })
            .orElseGet(() -> customerRepo.save(new CustomerProfileEntity(
                shopId,
                userId,
                normalizedName,
                normalizedEmail,
                normalizedPhone
            )));
        return toInfo(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findCustomerIdsByUserId(UUID userId) {
        if (userId == null) {
            return List.of();
        }
        return customerRepo.findAllByUserId(userId).stream()
            .map(CustomerProfileEntity::getId)
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CustomerInfo> findById(UUID customerId) {
        return customerRepo.findById(customerId).map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, CustomerInfo> findAllByIds(Collection<UUID> customerIds) {
        if (customerIds == null || customerIds.isEmpty()) {
            return Map.of();
        }
        return customerRepo.findAllById(customerIds).stream()
            .collect(Collectors.toMap(CustomerProfileEntity::getId, this::toInfo));
    }

    private CustomerInfo toInfo(CustomerProfileEntity e) {
        return new CustomerInfo(
            e.getId(),
            e.getShopId(),
            e.getUserId(),
            e.getContactName(),
            e.getContactPhone(),
            e.getContactEmail()
        );
    }
}
