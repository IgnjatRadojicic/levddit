package com.levi9.reddit.auth.service;

import com.levi9.reddit.auth.dto.RegisterDTO;
import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.entity.UserRole;
import com.levi9.reddit.auth.exception.ConflictException;
import com.levi9.reddit.auth.exception.ErrorType;
import com.levi9.reddit.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * Registration. Rules: workspace DECISIONS.md (2026-11-18). Errors never reveal whether an email is registered;
 * a taken username may be named, because usernames are public. Login is Spring Security's form login now.
 * Public sign-up waits for its email code ({@link RegistrationService}); admins create accounts directly.
 */
@Service
@RequiredArgsConstructor
public class AuthService {
    // Unique indexes from V1__create_auth_schema.sql. They catch the race the checks below can't.
    private static final String USERNAME_INDEX = "ux_users_username_lower";
    private static final String EMAIL_INDEX = "ux_users_email_lower";

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final EmailVerificationService verification;
    private final RegistrationService registrations;

    /**
     * Keeps a USER sign-up until its emailed code is entered; no account exists before that. The username is checked
     * first, so when both are taken the answer is the harmless {@code USERNAME_TAKEN}.
     */
    public void register(RegisterDTO request) {
        registrations.register(request);
    }

    /**
     * Trusted admin and bootstrap creation starts verified: public registration is the flow that must prove email
     * ownership. Public registration always creates a USER.
     */
    @Transactional
    public User createByAdmin(RegisterDTO request, UserRole role) {
        return create(request, java.util.Objects.requireNonNull(role, "role"));
    }

    /**
     * One endpoint confirms both kinds of address: an account's changed email, else a pending sign-up. Registering
     * never starts with a taken address, so an address belongs to at most one of them.
     */
    @Transactional
    public boolean verifyEmail(String email, String code) {
        return users.existsByEmailIgnoringCase(email)
                ? verification.verify(email, code)
                : registrations.verify(email, code);
    }

    @Transactional
    public void resendVerification(String email) {
        if (users.existsByEmailIgnoringCase(email)) {
            verification.resend(email);
        } else {
            registrations.resend(email);
        }
    }

    private User create(RegisterDTO request, UserRole role) {
        if (users.existsByUsernameIgnoringCase(request.username())) {
            throw usernameTaken();
        }
        if (users.existsByEmailIgnoringCase(request.email())) {
            throw registrationFailed();
        }

        User user = new User(request.username(), request.email(), passwords.encode(request.password()),
                request.firstName(), request.lastName());
        if (role == UserRole.ADMIN) user.grantAdmin();
        try {
            // Flush now so a duplicate from a simultaneous registration fails here, where we can name it.
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            String index = violatedConstraint(e);
            if (USERNAME_INDEX.equals(index)) {
                throw usernameTaken();
            }
            if (EMAIL_INDEX.equals(index)) {
                throw registrationFailed();
            }
            throw e; // any other constraint is a bug, not a client error
        }
        return user;
    }

    static ConflictException usernameTaken() {
        return new ConflictException(ErrorType.USERNAME_TAKEN, "Username is already taken");
    }

    static ConflictException registrationFailed() {
        return new ConflictException(ErrorType.REGISTRATION_FAILED, "Registration failed, please check your details");
    }

    static String violatedConstraint(DataIntegrityViolationException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return violation.getConstraintName();
            }
        }
        return null;
    }
}
