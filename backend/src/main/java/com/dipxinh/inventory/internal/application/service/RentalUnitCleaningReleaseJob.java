package com.dipxinh.inventory.internal.application.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
public class RentalUnitCleaningReleaseJob {

    private final RentalUnitService rentalUnitService;
    private final Clock clock;

    public RentalUnitCleaningReleaseJob(RentalUnitService rentalUnitService, Clock clock) {
        this.rentalUnitService = rentalUnitService;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000L)
    @Transactional
    public void releaseExpiredCleaningUnits() {
        rentalUnitService.releaseAllExpiredCleaningUnits(Instant.now(clock));
    }
}
