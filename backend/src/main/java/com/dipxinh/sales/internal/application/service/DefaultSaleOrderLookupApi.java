package com.dipxinh.sales.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.sales.api.SaleOrderLookupApi;
import com.dipxinh.sales.internal.infrastructure.entity.SaleOrderEntity;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderItemRepository;
import com.dipxinh.sales.internal.infrastructure.repository.SpringDataSaleOrderRepository;
import com.dipxinh.shared.util.PhoneNormalizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class DefaultSaleOrderLookupApi implements SaleOrderLookupApi {

    private final SpringDataSaleOrderRepository orderRepo;
    private final SpringDataSaleOrderItemRepository itemRepo;
    private final CustomerDirectoryApi customerDirectoryApi;

    public DefaultSaleOrderLookupApi(
        SpringDataSaleOrderRepository orderRepo,
        SpringDataSaleOrderItemRepository itemRepo,
        CustomerDirectoryApi customerDirectoryApi
    ) {
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.customerDirectoryApi = customerDirectoryApi;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SanitizedSaleOrderLookup> lookupByCodeAndPhone(UUID shopId, String orderCode, String phone) {
        if (shopId == null || orderCode == null || orderCode.isBlank() || phone == null || phone.isBlank()) {
            return Optional.empty();
        }
        String normInputPhone = PhoneNormalizer.normalize(phone);
        if (normInputPhone == null) {
            return Optional.empty();
        }
        Optional<SaleOrderEntity> orderOpt = orderRepo.findByShopIdAndPublicCodeIgnoreCase(shopId, orderCode.trim());
        if (orderOpt.isEmpty()) {
            return Optional.empty();
        }
        SaleOrderEntity order = orderOpt.get();
        Optional<CustomerDirectoryApi.CustomerInfo> customerOpt = customerDirectoryApi.findById(order.getCustomerId());
        if (customerOpt.isEmpty()) {
            return Optional.empty();
        }
        String normCustomerPhone = PhoneNormalizer.normalize(customerOpt.get().contactPhone());
        if (!normInputPhone.equals(normCustomerPhone)) {
            return Optional.empty();
        }
        int itemCount = itemRepo.findAllByShopIdAndOrderId(shopId, order.getId()).stream()
            .mapToInt(item -> item.getQuantity())
            .sum();
        return Optional.of(new SanitizedSaleOrderLookup(
            order.getPublicCode(),
            order.getStatus().name(),
            order.getPaymentMethod(),
            order.getTotalAmount(),
            order.getPaidAmount(),
            order.getRefundedAmount(),
            order.getCreatedAt(),
            itemCount
        ));
    }
}
