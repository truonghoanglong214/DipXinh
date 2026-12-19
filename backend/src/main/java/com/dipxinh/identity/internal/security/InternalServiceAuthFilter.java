package com.dipxinh.identity.internal.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;

/**
 * Constant-time X-Internal-Service-Key authenticator strictly for /v1/internal/ai/**.
 * Lives in identity.internal.security alongside SecurityConfig to preserve Spring Modulith boundaries.
 */
@Component
public class InternalServiceAuthFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-Internal-Service-Key";
    public static final String AUTHORITY_INTERNAL_AI = "ROLE_INTERNAL_AI";
    private static final String INTERNAL_AI_PREFIX = "/v1/internal/ai/";

    private final byte[] expectedKeyBytes;

    public InternalServiceAuthFilter(@Value("${app.ai.internal-key:}") String internalKey) {
        this.expectedKeyBytes = (internalKey != null && !internalKey.isBlank())
            ? internalKey.trim().getBytes(StandardCharsets.UTF_8)
            : new byte[0];
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (uri == null || !uri.startsWith(INTERNAL_AI_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String provided = request.getHeader(HEADER_NAME);
        if (expectedKeyBytes.length == 0 || provided == null || provided.isBlank()) {
            writeUnauthorized(response, uri);
            return;
        }

        byte[] providedBytes = provided.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedKeyBytes, providedBytes)) {
            writeUnauthorized(response, uri);
            return;
        }

        var auth = new UsernamePasswordAuthenticationToken(
            "internal-ai-service",
            null,
            List.of(new SimpleGrantedAuthority(AUTHORITY_INTERNAL_AI))
        );
        SecurityContextHolder.getContext().setAuthentication(auth);
        filterChain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response, String instance) throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String body = """
            {"title":"Unauthorized","status":401,"detail":"Invalid or missing X-Internal-Service-Key","code":"INTERNAL_UNAUTHORIZED","instance":"%s","timestamp":"%s"}
            """.formatted(instance.replace("\"", ""), Instant.now().toString()).trim();
        response.getWriter().write(body);
    }
}
