package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataCustomerProfileRepository;
import com.dipxinh.shared.util.PhoneNormalizer;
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
        return findOrCreateByPhone(shopId, name, phone, email, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CustomerInfo findOrCreateGuestCustomer(UUID shopId, String name, String phone, String email) {
        return findOrCreateByPhone(shopId, name, phone, email, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CustomerInfo findOrCreateAnonymousFittingCustomer(UUID shopId, String name, String phone, String email) {
        return findOrCreateByPhone(shopId, name, phone, email, false);
    }

    private CustomerInfo findOrCreateByPhone(
        UUID shopId,
        String name,
        String phone,
        String email,
        boolean updateExistingContact
    ) {
        String rawPhone = phone != null ? phone.trim() : "";
        String normPhone = PhoneNormalizer.normalize(rawPhone);
        String normalizedName = name != null ? name.trim() : "";
        String normalizedEmail = email != null && !email.isBlank() ? email.trim() : null;

        Optional<CustomerProfileEntity> existingOpt = normPhone != null
            ? customerRepo.findFirstByShopIdAndNormalizedPhone(shopId, normPhone)
            : customerRepo.findFirstByShopIdAndContactPhone(shopId, rawPhone);

        CustomerProfileEntity entity = existingOpt
            .map(existing -> {
                if (updateExistingContact) {
                    existing.updateContactInfo(normalizedName, normalizedEmail, rawPhone);
                    return customerRepo.save(existing);
                }
                return existing;
            })
            .orElseGet(() -> customerRepo.save(new CustomerProfileEntity(
                shopId,
                null,
                normalizedName,
                normalizedEmail,
                rawPhone
            )));
        return toInfo(entity);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CustomerInfo findOrCreateStorefrontCustomer(UUID shopId, UUID userId, String name, String phone, String email) {
        String rawPhone = phone != null ? phone.trim() : "";
        String normPhone = PhoneNormalizer.normalize(rawPhone);
        String normalizedName = name != null ? name.trim() : "";
        String normalizedEmail = email != null && !email.isBlank() ? email.trim() : null;

        Optional<CustomerProfileEntity> byUser = customerRepo.findByShopIdAndUserId(shopId, userId);
        if (byUser.isPresent()) {
            CustomerProfileEntity existing = byUser.get();
            existing.updateContactInfo(normalizedName, normalizedEmail, rawPhone);
            return toInfo(customerRepo.save(existing));
        }

        if (normPhone != null) {
            Optional<CustomerProfileEntity> unlinkedByPhone =
                customerRepo.findFirstByShopIdAndNormalizedPhoneAndUserIdIsNull(shopId, normPhone);
            if (unlinkedByPhone.isPresent()) {
                CustomerProfileEntity existing = unlinkedByPhone.get();
                existing.linkUserId(userId);
                existing.updateContactInfo(normalizedName, normalizedEmail, rawPhone);
                return toInfo(customerRepo.save(existing));
            }
        }

        CustomerProfileEntity created = customerRepo.save(new CustomerProfileEntity(
            shopId,
            userId,
            normalizedName,
            normalizedEmail,
            rawPhone
        ));
        return toInfo(created);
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
