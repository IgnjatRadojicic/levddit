package com.levi9.reddit.auth.controller;

import com.levi9.reddit.auth.dto.InternalRegistrationDTO;
import com.levi9.reddit.auth.service.RegistrationService;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service read for notification-service. Private network only; never routed through the gateway. */
@Hidden
@RestController
@RequestMapping("/internal/pending-registrations")
@RequiredArgsConstructor
public class InternalRegistrationController {
    private final RegistrationService registrations;

    @GetMapping("/{id}")
    @Operation(summary = "Username and email to send a sign-up its code; 404 once confirmed, replaced or expired")
    public InternalRegistrationDTO getForEmail(@PathVariable long id) {
        return registrations.getForEmail(id);
    }
}
