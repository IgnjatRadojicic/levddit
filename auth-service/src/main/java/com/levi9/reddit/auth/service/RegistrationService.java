package com.levi9.reddit.auth.service;

import com.levi9.reddit.auth.dto.InternalRegistrationDTO;
import com.levi9.reddit.auth.dto.RegisterDTO;
import com.levi9.reddit.auth.entity.PendingRegistration;
import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.exception.ErrorType;
import com.levi9.reddit.auth.exception.NotFoundException;
import com.levi9.reddit.auth.exception.TooManyRequestsException;
import com.levi9.reddit.auth.notification.NotificationEvent;
import com.levi9.reddit.auth.notification.NotificationEventType;
import com.levi9.reddit.auth.notification.RegistrationVerificationPayload;
import com.levi9.reddit.auth.notification.UserRegisteredPayload;
import com.levi9.reddit.auth.repository.PendingRegistrationRepository;
import com.levi9.reddit.auth.repository.UserRepository;
import com.levi9.reddit.auth.security.RateLimitProperties;
import com.levi9.reddit.auth.security.RateLimiter;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/**
 * Public sign-up. Each submitted form is kept in {@code pending_registrations} and the account is created only when
 * its emailed code is entered in the browser that submitted it: the caller keeps the returned id in that browser's
 * session and passes it back. The code proves the inbox, the session proves who filled in the form, so a code can
 * never confirm someone else's form for your address. Same error rules as before: a taken username may be named, a
 * taken email never is.
 */
@Service
public class RegistrationService {
    /** Longer than the 30-minute session that can confirm it; after that nobody can, so the row only holds a name. */
    static final Duration REGISTRATION_LIFETIME = Duration.ofHours(1);

    // Unique index from V6__pending_registrations.sql. It catches two sign-ups racing past the username check.
    private static final String USERNAME_INDEX = "ux_pending_registrations_username_lower";

    private final PendingRegistrationRepository pending;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final RateLimiter codeEmails;

    public RegistrationService(PendingRegistrationRepository pending, UserRepository users, PasswordEncoder passwords,
                               ApplicationEventPublisher events, Clock clock, RateLimitProperties limits) {
        this.pending = pending;
        this.users = users;
        this.passwords = passwords;
        this.events = events;
        this.clock = clock;
        this.codeEmails = new RateLimiter(limits.codeEmailsPerAddress(), clock);
    }

    /**
     * Keeps the form and emails its code; answers the id to keep in the browser's session. {@code ownAttemptId} is the
     * id that session already holds, if any: that same browser's earlier form is replaced, nobody else's ever is. The
     * cheap checks run before BCrypt, so a rejected request costs no hashing.
     *
     * @throws TooManyRequestsException when this address already got its code emails for the hour
     */
    @Transactional
    public long register(RegisterDTO request, Long ownAttemptId) {
        if (users.existsByUsernameIgnoringCase(request.username())) {
            throw AuthService.usernameTaken();
        }
        if (users.existsByEmailIgnoringCase(request.email())) {
            throw AuthService.registrationFailed();
        }
        Instant now = clock.instant();
        pending.deleteExpiredByUsername(request.username(), now);
        boolean usernameHeld = pending.findByUsernameIgnoringCase(request.username())
                .filter(other -> !other.getId().equals(ownAttemptId))
                .isPresent();
        if (usernameHeld) {
            throw AuthService.usernameTaken();
        }
        codeEmails.tryAcquire(addressKey(request.email())).ifPresent(wait -> {
            throw new TooManyRequestsException(wait);
        });

        String passwordHash = passwords.encode(request.password());
        Instant expiresAt = now.plus(REGISTRATION_LIFETIME);
        PendingRegistration registration = ownAttempt(ownAttemptId, now)
                .map(own -> {
                    own.replace(request.username(), request.email(), passwordHash,
                            request.firstName(), request.lastName(), expiresAt);
                    return own;
                })
                .orElseGet(() -> new PendingRegistration(request.username(), request.email(), passwordHash,
                        request.firstName(), request.lastName(), expiresAt));
        String code = issueCode(registration, now);
        try {
            // Flush now so a sign-up racing this one for the username fails here, where we can name it.
            pending.saveAndFlush(registration);
        } catch (DataIntegrityViolationException e) {
            if (USERNAME_INDEX.equals(AuthService.violatedConstraint(e))) {
                throw AuthService.usernameTaken();
            }
            throw e;
        }
        publishCode(registration, code);
        return registration.getId();
    }

    /**
     * Creates the account when the code is right for this browser's own form, and only then sends the welcome. False
     * with no form in the session, for an address that isn't that form's, a wrong or expired code, and a username or
     * address taken since signing up (an admin created it, or someone changed their email to it): that form is
     * dropped and the person signs up again. Confirming one form drops every other form for the same address.
     */
    @Transactional
    public boolean verify(Long attemptId, String email, String code) {
        Instant now = clock.instant();
        PendingRegistration registration = ownAttempt(attemptId, now)
                .filter(found -> found.getEmail().equalsIgnoreCase(email))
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

        pending.deleteByEmailIgnoringCase(registration.getEmail());
        if (users.existsByUsernameIgnoringCase(registration.getUsername())
                || users.existsByEmailIgnoringCase(registration.getEmail())) {
            return false;
        }
        User user;
        try {
            user = users.saveAndFlush(registration.toUser());
        } catch (DataIntegrityViolationException e) {
            // Taken in the moment between the check and the insert. Everything rolls back, so the form stays and
            // the next try with the same code lands in the check above.
            throw AuthService.registrationFailed();
        }
        events.publishEvent(NotificationEvent.of(NotificationEventType.USER_REGISTERED,
                new UserRegisteredPayload(user.getId(), user.getUsername()), clock));
        return true;
    }

    /** A new code for this browser's own form, within the address's hourly email budget. Silent either way. */
    @Transactional
    public void resend(Long attemptId, String email) {
        Instant now = clock.instant();
        ownAttempt(attemptId, now)
                .filter(registration -> registration.getEmail().equalsIgnoreCase(email))
                .filter(registration -> codeEmails.tryAcquire(addressKey(registration.getEmail())).isEmpty())
                .ifPresent(registration -> publishCode(registration, issueCode(registration, now)));
    }

    /** Where notification-service sends the code. Gone once the form is confirmed, replaced or expired. */
    @Transactional(readOnly = true)
    public InternalRegistrationDTO getForEmail(long id) {
        Instant now = clock.instant();
        return pending.findById(id)
                .filter(registration -> !registration.isExpired(now))
                .map(registration -> new InternalRegistrationDTO(registration.getId(), registration.getUsername(),
                        registration.getEmail()))
                .orElseThrow(() -> new NotFoundException(ErrorType.REGISTRATION_NOT_FOUND, "Registration not found"));
    }

    /** Hourly: forms nobody confirmed in time. */
    @Transactional
    public int purgeExpired() {
        return pending.deleteExpired(clock.instant());
    }

    // Locked, so two requests from one browser never both use one code.
    private Optional<PendingRegistration> ownAttempt(Long attemptId, Instant now) {
        if (attemptId == null) return Optional.empty();
        return pending.findForUpdateById(attemptId).filter(found -> !found.isExpired(now));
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

    private static String addressKey(String email) {
        return email.toLowerCase(Locale.ROOT);
    }
}
