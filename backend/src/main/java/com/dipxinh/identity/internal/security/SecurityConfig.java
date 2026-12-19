package com.dipxinh.identity.internal.security;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.util.List;

@Configuration
public class SecurityConfig {
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final InternalServiceAuthFilter internalServiceAuthFilter;
    private final List<String> allowedOrigins;
    private final HandlerExceptionResolver handlerExceptionResolver;
    private final boolean swaggerEnabled;

    public SecurityConfig(
        JwtAuthenticationFilter jwtAuthenticationFilter,
        InternalServiceAuthFilter internalServiceAuthFilter,
        @Value("${app.security.cors.allowed-origins}") List<String> allowedOrigins,
        @Qualifier("handlerExceptionResolver") HandlerExceptionResolver handlerExceptionResolver,
        @Value("${springdoc.swagger-ui.enabled:true}") boolean swaggerEnabled
    ) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.internalServiceAuthFilter = internalServiceAuthFilter;
        this.allowedOrigins = allowedOrigins;
        this.handlerExceptionResolver = handlerExceptionResolver;
        this.swaggerEnabled = swaggerEnabled;
    }
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) ->
                    handlerExceptionResolver.resolveException(request, response, null, authException)
                )
                .accessDeniedHandler((request, response, accessDeniedException) ->
                    handlerExceptionResolver.resolveException(request, response, null, accessDeniedException)
                )
            )
            .authorizeHttpRequests(auth -> {
                auth
                    .requestMatchers("/v1/internal/ai/**").hasAuthority(InternalServiceAuthFilter.AUTHORITY_INTERNAL_AI)
                    .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                    .requestMatchers(HttpMethod.GET, "/v1/public/plans").permitAll()
                    .requestMatchers(HttpMethod.GET, "/v1/storefront/shops/**").permitAll()
                    .requestMatchers("/v1/storefront/shops/*/chat/**").permitAll()
                    .requestMatchers(HttpMethod.POST,
                        "/v1/storefront/shops/*/fitting-appointments",
                        "/v1/storefront/shops/*/rental-orders",
                        "/v1/storefront/shops/*/rental-orders/track",
                        "/v1/storefront/shops/*/rental-orders/*/report-transfer",
                        "/v1/storefront/shops/*/rental-orders/*/cancel",
                        "/v1/storefront/shops/*/sale-orders/checkout",
                        "/v1/storefront/shops/*/sale-orders/track",
                        "/v1/storefront/shops/*/sale-orders/*/report-transfer",
                        "/v1/storefront/shops/*/sale-orders/*/cancel"
                    ).permitAll()
                    .requestMatchers(HttpMethod.GET, "/uploads/**").permitAll()
                    .requestMatchers("/error").permitAll()
                    .requestMatchers(HttpMethod.POST, "/v1/auth/login", "/v1/auth/register", "/v1/auth/verify-email", "/v1/auth/resend-verification", "/v1/auth/refresh", "/v1/auth/logout", "/v1/auth/forgot-password", "/v1/auth/reset-password").permitAll();
                if (swaggerEnabled) {
                    auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/swagger").permitAll();
                }
                auth.anyRequest().authenticated();
            })
            .addFilterBefore(internalServiceAuthFilter, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtAuthenticationFilter, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Requested-With", "Idempotency-Key", "X-Visitor-Token"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
