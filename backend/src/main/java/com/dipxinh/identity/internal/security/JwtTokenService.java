package com.dipxinh.identity.internal.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtTokenService {
    private static final String DEFAULT_DEV_SECRET = "dipxinh-super-secret-key-for-development-must-be-very-long-and-secure-32bytes";
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey secretKey;
    private final long expirationMinutes;
    private final String issuer;
    private final String audience;
    private final Clock clock;

    public JwtTokenService(
        @Value("${app.security.jwt.secret:" + DEFAULT_DEV_SECRET + "}") String secret,
        @Value("${app.security.jwt.expiration-minutes:15}") long expirationMinutes,
        @Value("${app.security.jwt.issuer:dipxinh-api}") String issuer,
        @Value("${app.security.jwt.audience:dipxinh-web}") String audience,
        Clock clock,
        Environment env
    ) {
        byte[] secretBytes = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        boolean isProd = Arrays.asList(env.getActiveProfiles()).contains("prod");

        if (isProd && (secret == null || secret.isBlank() || DEFAULT_DEV_SECRET.equals(secret) ||
            secretBytes.length < MIN_SECRET_BYTES)) {
            throw new IllegalStateException(
                "JWT secret must be explicitly configured and at least 32 bytes when 'prod' profile is active"
            );
        }

        this.secretKey = Keys.hmacShaKeyFor(secretBytes);
        this.expirationMinutes = expirationMinutes;
        this.issuer = issuer;
        this.audience = audience;
        this.clock = clock;
    }

    public String generateAccessToken(UUID userId, UUID sessionId, String email) {
        Instant now = Instant.now(clock);
        Instant expiry = now.plus(expirationMinutes, ChronoUnit.MINUTES);

        return Jwts.builder()
            .subject(userId.toString())
            .claim("sid", sessionId.toString())
            .claim("email", email)
            .issuer(issuer)
            .audience().add(audience).and()
            .issuedAt(Date.from(now))
            .expiration(Date.from(expiry))
            .signWith(secretKey)
            .compact();
    }

    public Claims extractClaims(String token) {
        return Jwts.parser()
            .verifyWith(secretKey)
            .requireIssuer(issuer)
            .requireAudience(audience)
            .clock(() -> Date.from(Instant.now(clock)))
            .build()
            .parseSignedClaims(token)
            .getPayload();
    }
}
