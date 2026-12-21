package com.ayush.monitoring.server.admin;

import com.ayush.monitoring.server.account.PasswordRules;
import com.ayush.monitoring.server.account.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates the service account at startup. Its email and password always follow the environment
 * variables. Without them, nothing changes.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ServiceAccountSetup implements ApplicationRunner {

    private final UserRepository users;
    private final PasswordEncoder passwords;

    @Value("${monitoring.service-account.email:}")
    private String email;

    @Value("${monitoring.service-account.password:}")
    private String password;

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() && password.isEmpty()) {
            throw new IllegalStateException("MONITORING_SERVICE_ACCOUNT_EMAIL and MONITORING_SERVICE_ACCOUNT_PASSWORD must not be empty");
        }
        if (!Emails.isValid(email)) {
            throw new IllegalStateException("MONITORING_SERVICE_ACCOUNT_EMAIL must be an email address");
        }
        if (!PasswordRules.isValid(password)) {
            throw new IllegalStateException("MONITORING_SERVICE_ACCOUNT_PASSWORD must be %d-%d characters"
                    .formatted(PasswordRules.MIN_LENGTH, PasswordRules.MAX_BYTES));
        }
        UserRepository.Login existing = users.findLogin(email).orElse(null);
        if (existing != null && !existing.serviceAccount()) {
            throw new IllegalStateException(
                    "MONITORING_SERVICE_ACCOUNT_EMAIL belongs to a normal user. Choose a different one");
        }
        if (existing == null || !passwords.matches(password, existing.hashedPassword())) {
            users.saveServiceAccount(email, passwords.encode(password));
            log.info("Saved the service account {}", email);
        }
    }
}
