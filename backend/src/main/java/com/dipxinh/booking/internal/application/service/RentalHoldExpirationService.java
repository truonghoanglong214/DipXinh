package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.internal.infrastructure.repository.SpringDataRentalOrderRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
public class RentalHoldExpirationService {

    private final SpringDataRentalOrderRepository orderRepo;
    private final Clock clock;

    public RentalHoldExpirationService(SpringDataRentalOrderRepository orderRepo, Clock clock) {
        this.orderRepo = orderRepo;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000L)
    @Transactional
    public void releaseExpiredHolds() {
        orderRepo.expireAllStaleHolds(Instant.now(clock));
    }
}
