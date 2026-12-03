package com.levi9.reddit.auth.controller;

import com.levi9.reddit.auth.dto.RegisterDTO;
import com.levi9.reddit.auth.dto.ResendVerificationDTO;
import com.levi9.reddit.auth.dto.VerificationResultDTO;
import com.levi9.reddit.auth.dto.VerifyEmailDTO;
import com.levi9.reddit.auth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Registration. Public (see {@code SecurityConfig}). Login is Spring Security's form login, not a controller. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;

    /**
     * {@code 202} with no body: the sign-up is kept and its code emailed, but no account exists until
     * {@code verify-email} succeeds. No tokens.
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void register(@Valid @RequestBody RegisterDTO request) {
        auth.register(request);
    }

    /** {@code verified: true} creates the account (a new sign-up) or confirms a changed address. */
    @PostMapping("/verify-email")
    public VerificationResultDTO verifyEmail(@Valid @RequestBody VerifyEmailDTO request) {
        return new VerificationResultDTO(auth.verifyEmail(request.email(), request.code()));
    }

    /** Always answers accepted so callers cannot use this endpoint to discover registered email addresses. */
    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resendVerification(@Valid @RequestBody ResendVerificationDTO request) {
        auth.resendVerification(request.email());
    }
}
