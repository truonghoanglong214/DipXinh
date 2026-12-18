package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.service.AuthService;
import com.dipxinh.identity.internal.application.service.ShopService;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.MyShopResponse;
import com.dipxinh.identity.internal.web.dto.UserProfileResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/me")
public class MeController {
    private final AuthService authService;
    private final ShopService shopService;

    public MeController(AuthService authService, ShopService shopService)
    {
        this.authService = authService;
        this.shopService = shopService;
    }

    @GetMapping
    public ResponseEntity<UserProfileResponse> getMe(@AuthenticationPrincipal UserPrincipal principal)
    {
        AppUser appUser = authService.getProfile(principal.userId());
        return ResponseEntity.ok(new UserProfileResponse(
            appUser.getId(),
            appUser.getEmail(),
            appUser.getDisplayName(),
            authService.isPlatformAdmin(appUser.getEmail()),
            appUser.isEmailVerified()
        ));
    }

    @GetMapping("/shops")
    public ResponseEntity<List<MyShopResponse>>
    getMyShops(@AuthenticationPrincipal UserPrincipal principal) {
        var response = shopService.getMyShopsWithRole(principal.userId())
            .stream()
            .map(item -> new MyShopResponse(
                item.shop().id(),
                item.shop().slug(),
                item.shop().name(),
                item.shop().status(),
                item.shop().ownerUserId(),
                item.roleCode(),
                item.storefrontTheme(),
                item.shop().createdAt()
            ))
            .toList();

        return ResponseEntity.ok(response);
    }
}
