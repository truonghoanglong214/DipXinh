package com.dipxinh.operations.internal.web;

import com.dipxinh.operations.internal.application.service.FittingService;
import com.dipxinh.operations.internal.web.dto.BookFittingAppointmentRequest;
import com.dipxinh.operations.internal.web.dto.FittingAppointmentResponse;
import com.dipxinh.operations.internal.web.dto.FittingSlotsDayResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}")
public class StorefrontFittingController {

    private final FittingService fittingService;

    public StorefrontFittingController(FittingService fittingService) {
        this.fittingService = fittingService;
    }

    @GetMapping("/fitting-slots")
    public ResponseEntity<FittingSlotsDayResponse> getAvailableSlots(
        @PathVariable String slug,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok(fittingService.getStorefrontSlots(slug, date));
    }

    @PostMapping("/fitting-appointments")
    public ResponseEntity<FittingAppointmentResponse> bookAppointment(
        @PathVariable String slug,
        @Valid @RequestBody BookFittingAppointmentRequest request,
        HttpServletRequest httpRequest
    ) {
        String clientIp = httpRequest.getRemoteAddr();
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(fittingService.bookStorefrontFitting(slug, request, clientIp));
    }
}
