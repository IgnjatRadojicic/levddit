package com.levi9.reddit.auth.controller;

import com.levi9.reddit.auth.dto.InternalUserDTO;
import com.levi9.reddit.auth.service.UserDirectoryService;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service reads for notification-service. Private network only; never routed through the gateway. */
@Hidden
@RestController
@RequestMapping("/internal/users")
@RequiredArgsConstructor
public class InternalUserController {
    private final UserDirectoryService users;

    @GetMapping("/{id}")
    @Operation(summary = "Username and email to send a user a notification email; 404 if missing or deleted")
    public InternalUserDTO getForEmail(@PathVariable long id) {
        return users.getForEmail(id);
    }
}
