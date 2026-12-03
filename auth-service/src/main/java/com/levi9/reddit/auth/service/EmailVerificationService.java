package com.levi9.reddit.auth.service;

import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.notification.EmailVerificationPayload;
import com.levi9.reddit.auth.notification.NotificationEvent;
import com.levi9.reddit.auth.notification.NotificationEventType;
import com.levi9.reddit.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;

/** Confirming a changed address of an existing account. A new account is confirmed by {@link RegistrationService}. */
@Service
@RequiredArgsConstructor
public class EmailVerificationService {
    static final Duration CODE_LIFETIME = Duration.ofMinutes(15);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    static String newCode() {
        return String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
    }

    public void issue(User user) {
        String code = newCode();
        user.issueVerificationCode(passwords.encode(code), clock.instant().plus(CODE_LIFETIME));
        events.publishEvent(NotificationEvent.of(NotificationEventType.EMAIL_VERIFICATION,
                new EmailVerificationPayload(user.getId(), code), clock));
    }

    @Transactional
    public boolean verify(String email, String code) {
        User user = users.findUserByEmailIgnoringCase(email)
                .filter(candidate -> !candidate.isDeleted())
                .orElse(null);
        if (user == null) return false;
        if (user.isVerified()) return false;
        if (user.getVerificationCodeHash() == null || user.getVerificationExpiresAt() == null
                || !clock.instant().isBefore(user.getVerificationExpiresAt())) {
            user.expireVerificationCode();
            return false;
        }
        if (!passwords.matches(code, user.getVerificationCodeHash())) {
            user.recordFailedVerification();
            return false;
        }
        user.verifyEmail();
        return true;
    }

    @Transactional
    public void resend(String email) {
        users.findUserByEmailIgnoringCase(email)
                .filter(candidate -> !candidate.isDeleted() && !candidate.isVerified())
                .ifPresent(this::issue);
    }
}
