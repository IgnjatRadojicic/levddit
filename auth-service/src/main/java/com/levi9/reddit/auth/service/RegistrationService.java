package com.levi9.reddit.auth.service;

import com.levi9.reddit.auth.dto.InternalRegistrationDTO;
import com.levi9.reddit.auth.dto.RegisterDTO;
import com.levi9.reddit.auth.entity.PendingRegistration;
import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.exception.ErrorType;
import com.levi9.reddit.auth.exception.NotFoundException;
import com.levi9.reddit.auth.notification.NotificationEvent;
import com.levi9.reddit.auth.notification.NotificationEventType;
import com.levi9.reddit.auth.notification.RegistrationVerificationPayload;
import com.levi9.reddit.auth.notification.UserRegisteredPayload;
import com.levi9.reddit.auth.repository.PendingRegistrationRepository;
import com.levi9.reddit.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Public sign-up. The form is kept in {@code pending_registrations} and the account is created only when the emailed
 * code is entered, so {@code users} never holds an address nobody proved they own. Same error rules as before: a taken
 * username may be named, a taken email never is.
 */
@Service
@RequiredArgsConstructor
public class RegistrationService {
    static final Duration REGISTRATION_LIFETIME = Duration.ofHours(24);

    // Unique indexes from V6__pending_registrations.sql. They catch two sign-ups racing past the checks.
    private static final String USERNAME_INDEX = "ux_pending_registrations_username_lower";
    private static final String EMAIL_INDEX = "ux_pending_registrations_email_lower";

    private final PendingRegistrationRepository pending;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * Keeps the sign-up and emails its code. Signing up again with the same address replaces the earlier form. The
     * cheap checks run before BCrypt, so a rejected request costs no hashing.
     */
    @Transactional
    public void register(RegisterDTO request) {
        if (users.existsByUsernameIgnoringCase(request.username())) {
            throw AuthService.usernameTaken();
        }
        if (users.existsByEmailIgnoringCase(request.email())) {
            throw AuthService.registrationFailed();
        }
        Instant now = clock.instant();
        pending.deleteExpiredFor(request.username(), request.email(), now);
        boolean usernameHeld = pending.findByUsernameIgnoringCase(request.username())
                .filter(other -> !other.getEmail().equalsIgnoreCase(request.email()))
                .isPresent();
        if (usernameHeld) {
            throw AuthService.usernameTaken();
        }

        String passwordHash = passwords.encode(request.password());
        Instant expiresAt = now.plus(REGISTRATION_LIFETIME);
        PendingRegistration registration = pending.findForUpdateByEmail(request.email())
                .map(existing -> {
                    existing.replace(request.username(), request.email(), passwordHash,
                            request.firstName(), request.lastName(), expiresAt);
                    return existing;
                })
                .orElseGet(() -> new PendingRegistration(request.username(), request.email(), passwordHash,
                        request.firstName(), request.lastName(), expiresAt));
        String code = issueCode(registration, now);
        try {
            // Flush now so a sign-up racing this one fails here, where we can name it.
            pending.saveAndFlush(registration);
        } catch (DataIntegrityViolationException e) {
            String index = AuthService.violatedConstraint(e);
            if (USERNAME_INDEX.equals(index)) {
                throw AuthService.usernameTaken();
            }
            if (EMAIL_INDEX.equals(index)) {
                throw AuthService.registrationFailed();
            }
            throw e;
        }
        publishCode(registration, code);
    }

    /**
     * Creates the account when the code is right, and only then sends the welcome. False for an unknown address, a
     * wrong or expired code, and a username or address taken since signing up (an admin created it, or someone
     * changed their email to it): that sign-up is dropped and the person registers again.
     */
    @Transactional
    public boolean verify(String email, String code) {
        Instant now = clock.instant();
        PendingRegistration registration = pending.findForUpdateByEmail(email)
                .filter(found -> !found.isExpired(now))
                .orElse(null);
        if (registration == null) return false;
        if (!registration.hasLiveCode(now)) {
            registration.expireCode();
            return false;
        }
        if (!passwords.matches(code, registration.getCodeHash())) {
            registration.recordFailedAttempt();
            return false;
        }

        pending.delete(registration);
        if (users.existsByUsernameIgnoringCase(registration.getUsername())
                || users.existsByEmailIgnoringCase(registration.getEmail())) {
            return false;
        }
        User user;
        try {
            user = users.saveAndFlush(registration.toUser());
        } catch (DataIntegrityViolationException e) {
            // Taken in the moment between the check and the insert. Everything rolls back, so the sign-up stays and
            // the next try with the same code lands in the check above.
            throw AuthService.registrationFailed();
        }
        events.publishEvent(NotificationEvent.of(NotificationEventType.USER_REGISTERED,
                new UserRegisteredPayload(user.getId(), user.getUsername()), clock));
        return true;
    }

    /** A new code, at most {@value PendingRegistration#MAX_RESENDS} times per sign-up. Silent either way. */
    @Transactional
    public void resend(String email) {
        Instant now = clock.instant();
        pending.findForUpdateByEmail(email)
                .filter(registration -> !registration.isExpired(now) && registration.canResend())
                .ifPresent(registration -> {
                    registration.recordResend();
                    publishCode(registration, issueCode(registration, now));
                });
    }

    /** Where notification-service sends the code. Gone once the sign-up is confirmed, replaced or expired. */
    @Transactional(readOnly = true)
    public InternalRegistrationDTO getForEmail(long id) {
        Instant now = clock.instant();
        return pending.findById(id)
                .filter(registration -> !registration.isExpired(now))
                .map(registration -> new InternalRegistrationDTO(registration.getId(), registration.getUsername(),
                        registration.getEmail()))
                .orElseThrow(() -> new NotFoundException(ErrorType.REGISTRATION_NOT_FOUND, "Registration not found"));
    }

    /** Hourly: forms nobody confirmed within a day. */
    @Transactional
    public int purgeExpired() {
        return pending.deleteExpired(clock.instant());
    }

    private String issueCode(PendingRegistration registration, Instant now) {
        String code = EmailVerificationService.newCode();
        registration.issueCode(passwords.encode(code), now.plus(EmailVerificationService.CODE_LIFETIME));
        return code;
    }

    // Needs the row's id, so only after the row is saved. The message itself leaves after the commit.
    private void publishCode(PendingRegistration registration, String code) {
        events.publishEvent(NotificationEvent.of(NotificationEventType.REGISTRATION_VERIFICATION,
                new RegistrationVerificationPayload(registration.getId(), code), clock));
    }
}
