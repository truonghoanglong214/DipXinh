package com.dipxinh.operations.internal.application.service;

import com.dipxinh.operations.api.FittingQueryApi;
import com.dipxinh.operations.internal.web.dto.FittingSlotsDayResponse;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

@Service
public class DefaultFittingQueryApi implements FittingQueryApi {

    private final FittingService fittingService;

    public DefaultFittingQueryApi(FittingService fittingService) {
        this.fittingService = fittingService;
    }

    @Override
    public FittingSlotsDaySnapshot getSlotsForShop(UUID shopId, LocalDate date) {
        FittingSlotsDayResponse resp = fittingService.getSlotsByShopId(shopId, date);
        return new FittingSlotsDaySnapshot(
            resp.date(),
            resp.slotMinutes(),
            resp.capacity(),
            resp.timeZone(),
            resp.slots().stream()
                .map(s -> new FittingSlotSnapshot(
                    s.startsAt(),
                    s.endsAt(),
                    s.label(),
                    s.capacity(),
                    s.bookedCount(),
                    s.remainingSeats(),
                    s.isPast(),
                    s.isAvailable()
                ))
                .toList()
        );
    }
}
