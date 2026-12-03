package com.levi9.reddit.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes sign-ups nobody confirmed within a day, which frees their usernames and addresses. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.registration.cleanup", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PendingRegistrationCleanup {
    private final RegistrationService registrations;

    @Scheduled(cron = "${app.registration.cleanup.cron:0 0 * * * *}", zone = "UTC")
    public void runCleanup() {
        log.info("Purged {} expired pending registrations", registrations.purgeExpired());
    }
}
