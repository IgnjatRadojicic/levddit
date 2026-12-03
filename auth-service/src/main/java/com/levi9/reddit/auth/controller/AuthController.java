package com.levi9.reddit.auth.controller;

import com.levi9.reddit.auth.dto.RegisterDTO;
import com.levi9.reddit.auth.dto.ResendVerificationDTO;
import com.levi9.reddit.auth.dto.VerificationResultDTO;
import com.levi9.reddit.auth.dto.VerifyEmailDTO;
import com.levi9.reddit.auth.service.AuthService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registration. Public (see {@code SecurityConfig}). Login is Spring Security's form login, not a controller.
 * <p>
 * A sign-up form is tied to the browser that submitted it: its id is kept in auth-service's session (the same one
 * that holds the CSRF token), and the code only confirms the form that session points at. So someone who signs up with
 * your address can never get their form confirmed by the code in your inbox.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    /** The id of the sign-up form this browser submitted. Read and written only here. */
    static final String PENDING_REGISTRATION = "pendingRegistrationId";

    private final AuthService auth;

    /**
     * {@code 202} with no body: the form is kept and its code emailed, but no account exists until {@code verify-email}
     * succeeds in this same browser. No tokens.
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void register(@Valid @RequestBody RegisterDTO request, HttpSession session) {
        long attemptId = auth.register(request, attemptIn(session));
        session.setAttribute(PENDING_REGISTRATION, attemptId);
    }

    /** {@code verified: true} creates the account (this browser's sign-up) or confirms a changed address. */
    @PostMapping("/verify-email")
    public VerificationResultDTO verifyEmail(@Valid @RequestBody VerifyEmailDTO request, HttpSession session) {
        boolean verified = auth.verifyEmail(request.email(), request.code(), attemptIn(session));
        if (verified) {
            session.removeAttribute(PENDING_REGISTRATION);
        }
        return new VerificationResultDTO(verified);
    }

    /** Always answers accepted so callers cannot use this endpoint to discover registered email addresses. */
    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resendVerification(@Valid @RequestBody ResendVerificationDTO request, HttpSession session) {
        auth.resendVerification(request.email(), attemptIn(session));
    }

    private static Long attemptIn(HttpSession session) {
        return session.getAttribute(PENDING_REGISTRATION) instanceof Long id ? id : null;
    }
}
