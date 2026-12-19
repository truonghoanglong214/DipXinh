package com.dipxinh.operations.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.operations.internal.application.service.FittingService;
import com.dipxinh.operations.internal.web.dto.BookFittingAppointmentRequest;
import com.dipxinh.operations.internal.web.dto.FittingAppointmentResponse;
import com.dipxinh.operations.internal.web.dto.FittingPolicyDto;
import com.dipxinh.operations.internal.web.dto.RescheduleFittingRequest;
import com.dipxinh.operations.internal.web.dto.UpdateFittingStatusRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}")
public class ShopFittingController {

    private final FittingService fittingService;

    public ShopFittingController(FittingService fittingService) {
        this.fittingService = fittingService;
    }

    @GetMapping("/fitting-policy")
    public ResponseEntity<FittingPolicyDto> getPolicy(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(fittingService.getFittingPolicy(shopId, principal.userId()));
    }

    @PutMapping("/fitting-policy")
    public ResponseEntity<FittingPolicyDto> updatePolicy(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody FittingPolicyDto request
    ) {
        return ResponseEntity.ok(fittingService.updateFittingPolicy(shopId, principal.userId(), request));
    }

    @GetMapping("/fitting-appointments")
    public ResponseEntity<List<FittingAppointmentResponse>> listAppointments(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
        @RequestParam(required = false) UUID customerId
    ) {
        return ResponseEntity.ok(fittingService.listShopAppointments(shopId, principal.userId(), date, customerId));
    }

    @PostMapping("/fitting-appointments")
    public ResponseEntity<FittingAppointmentResponse> createAppointment(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody BookFittingAppointmentRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(fittingService.createShopAppointment(shopId, principal.userId(), request));
    }

    @PatchMapping("/fitting-appointments/{appointmentId}/reschedule")
    public ResponseEntity<FittingAppointmentResponse> rescheduleAppointment(
        @PathVariable UUID shopId,
        @PathVariable UUID appointmentId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody RescheduleFittingRequest request
    ) {
        return ResponseEntity.ok(
            fittingService.rescheduleAppointment(shopId, appointmentId, principal.userId(), request.startsAt())
        );
    }

    @PatchMapping("/fitting-appointments/{appointmentId}/status")
    public ResponseEntity<FittingAppointmentResponse> updateStatus(
        @PathVariable UUID shopId,
        @PathVariable UUID appointmentId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody UpdateFittingStatusRequest request
    ) {
        return ResponseEntity.ok(
            fittingService.updateAppointmentStatus(shopId, appointmentId, principal.userId(), request.status())
        );
    }
}
