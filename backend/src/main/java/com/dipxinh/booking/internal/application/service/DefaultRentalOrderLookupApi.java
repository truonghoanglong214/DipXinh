package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.api.RentalOrderLookupApi;
import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.entity.RentalOrderEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataCustomerProfileRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderItemRepository;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import com.dipxinh.shared.util.PhoneNormalizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class DefaultRentalOrderLookupApi implements RentalOrderLookupApi {

    private final SpringDataRentalOrderRepository orderRepo;
    private final SpringDataRentalOrderItemRepository itemRepo;
    private final SpringDataCustomerProfileRepository customerRepo;

    public DefaultRentalOrderLookupApi(
        SpringDataRentalOrderRepository orderRepo,
        SpringDataRentalOrderItemRepository itemRepo,
        SpringDataCustomerProfileRepository customerRepo
    ) {
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.customerRepo = customerRepo;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SanitizedRentalOrderLookup> lookupByCodeAndPhone(UUID shopId, String orderCode, String phone) {
        if (shopId == null || orderCode == null || orderCode.isBlank() || phone == null || phone.isBlank()) {
            return Optional.empty();
        }
        String normInputPhone = PhoneNormalizer.normalize(phone);
        if (normInputPhone == null) {
            return Optional.empty();
        }
        Optional<RentalOrderEntity> orderOpt = orderRepo.findByShopIdAndPublicCodeIgnoreCase(shopId, orderCode.trim());
        if (orderOpt.isEmpty()) {
            return Optional.empty();
        }
        RentalOrderEntity order = orderOpt.get();
        Optional<CustomerProfileEntity> customerOpt = customerRepo.findById(order.getCustomerId());
        if (customerOpt.isEmpty()) {
            return Optional.empty();
        }
        CustomerProfileEntity customer = customerOpt.get();
        String normCustomerPhone = customer.getNormalizedPhone() != null
            ? customer.getNormalizedPhone()
            : PhoneNormalizer.normalize(customer.getContactPhone());
        if (!normInputPhone.equals(normCustomerPhone)) {
            return Optional.empty();
        }
        int itemCount = itemRepo.findAllByShopIdAndOrderId(shopId, order.getId()).stream()
            .mapToInt(item -> item.getQuantity())
            .sum();
        return Optional.of(new SanitizedRentalOrderLookup(
            order.getPublicCode(),
            order.getStatus().name(),
            order.getHoldStage() != null ? order.getHoldStage().name() : null,
            order.getPickupAt(),
            order.getReturnDueAt(),
            order.getRentalAmount(),
            order.getAdvancePaid(),
            order.getDepositRequired(),
            order.getDepositCollected(),
            order.getDepositRefunded(),
            itemCount
        ));
    }
}
