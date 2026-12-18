package com.dipxinh.identity.internal.infrastructure;

import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.service.AuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class PlatformAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminBootstrap.class);
    private static final int MIN_BOOTSTRAP_PASSWORD_LENGTH = 12;

    private final AppUserRepository appUserRepository;
    private final AuthService authService;
    private final String bootstrapEmail;
    private final String bootstrapPassword;
    private final String bootstrapDisplayName;

    public PlatformAdminBootstrap(
        AppUserRepository appUserRepository,
        AuthService authService,
        @Value("${app.security.bootstrap-admin.email:}") String bootstrapEmail,
        @Value("${app.security.bootstrap-admin.password:}") String bootstrapPassword,
        @Value("${app.security.bootstrap-admin.display-name:Platform Admin}") String bootstrapDisplayName
    ) {
        this.appUserRepository = appUserRepository;
        this.authService = authService;
        this.bootstrapEmail = bootstrapEmail != null ? bootstrapEmail.trim().toLowerCase(Locale.ROOT) : "";
        this.bootstrapPassword = bootstrapPassword != null ? bootstrapPassword : "";
        this.bootstrapDisplayName = bootstrapDisplayName != null && !bootstrapDisplayName.isBlank()
            ? bootstrapDisplayName.trim()
            : "Platform Admin";
    }

    @Override
    public void run(ApplicationArguments args) {
        if (bootstrapEmail.isEmpty() && bootstrapPassword.isEmpty()) {
            return;
        }
        if (bootstrapEmail.isEmpty() || bootstrapPassword.isEmpty()) {
            throw new IllegalStateException(
                "Both PLATFORM_ADMIN_BOOTSTRAP_EMAIL and PLATFORM_ADMIN_BOOTSTRAP_PASSWORD must be set together."
            );
        }
        if (bootstrapPassword.length() < MIN_BOOTSTRAP_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                "PLATFORM_ADMIN_BOOTSTRAP_PASSWORD must be at least " + MIN_BOOTSTRAP_PASSWORD_LENGTH + " characters."
            );
        }
        if (appUserRepository.existsByEmail(bootstrapEmail)) {
            return;
        }

        authService.registerBootstrapAdmin(bootstrapEmail, bootstrapPassword, bootstrapDisplayName);
        log.info("Bootstrapped platform admin account for {}", bootstrapEmail);
    }
}
