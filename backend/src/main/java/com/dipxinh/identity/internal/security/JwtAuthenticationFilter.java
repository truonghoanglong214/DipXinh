package com.dipxinh.identity.internal.security;

import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.AuthSessionRepository;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.domain.AuthSession;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final AppUserRepository appUserRepository;
    private final Clock clock;
    private final JwtTokenService jwtTokenService;
    private final AuthSessionRepository authSessionRepository;

    public JwtAuthenticationFilter(
        AppUserRepository appUserRepository,
        Clock clock,
        JwtTokenService jwtTokenService,
        AuthSessionRepository authSessionRepository
    ) {
        this.appUserRepository = appUserRepository;
        this.clock = clock;
        this.jwtTokenService = jwtTokenService;
        this.authSessionRepository = authSessionRepository;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {

        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7).trim();
        try {
            Claims claims = jwtTokenService.extractClaims(token);
            UUID userId = UUID.fromString(claims.getSubject());
            UUID sessionId = UUID.fromString(claims.get("sid", String.class));
            String email = claims.get("email", String.class);

            Instant now = Instant.now(clock);
            Optional<AuthSession> sessionOpt = authSessionRepository.findById(sessionId);
            boolean userCanLogin = appUserRepository.findById(userId)
                .map(AppUser::canLogin)
                .orElse(false);

            if (sessionOpt.isPresent() && sessionOpt.get().isActive(now) && userCanLogin) {
                UserPrincipal principal = new UserPrincipal(userId, sessionId, email);
                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    principal,
                    null,
                    Collections.emptyList()
                );
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        } catch (Exception ex) {
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}
