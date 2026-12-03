package com.levi9.reddit.auth.service;

import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.entity.UserRole;
import com.levi9.reddit.auth.dto.UpdateUserDTO;
import com.levi9.reddit.auth.exception.ErrorType;
import com.levi9.reddit.auth.exception.ForbiddenException;
import com.levi9.reddit.auth.exception.NotFoundException;
import com.levi9.reddit.auth.exception.UnauthorizedException;
import com.levi9.reddit.auth.repository.UserRepository;
import com.levi9.reddit.auth.security.AuthorizationRevoker;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class UserServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final AuthorizationRevoker authorizations = mock(AuthorizationRevoker.class);
    private final EmailVerificationService verification = mock(EmailVerificationService.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final UserService service = new UserService(users, authorizations, passwords, verification);
    private User user;

    @BeforeEach
    void setUp() {
        user = new User("reader", "reader@example.test", passwords.encode("secret"), "First", "Last");
        when(users.findUserById(1L)).thenReturn(Optional.of(user));
    }

    @Test
    void changesPasswordAndRevokesTokens() {
        when(users.findUserById(42L)).thenReturn(Optional.of(user));

        service.changePassword(42L, "secret", "new secret", "current-token");

        assertThat(passwords.matches("new secret", user.getPasswordHash())).isTrue();
        assertThat(passwords.matches("secret", user.getPasswordHash())).isFalse();
        verify(authorizations).revokeAllExcept(42L, "current-token");
    }

    @Test
    void changingEmailMarksItUnverifiedAndIssuesAVerificationCode() {
        UpdateUserDTO request = new UpdateUserDTO();
        request.setEmail("new-reader@example.test");
        ReflectionTestUtils.setField(request, "currentPassword", "secret");
        when(users.findUserById(1L)).thenReturn(Optional.of(user));

        service.updateProfile(1L, request);

        assertThat(user.getEmail()).isEqualTo("new-reader@example.test");
        assertThat(user.isVerified()).isFalse();
        verify(verification).issue(user, false);
        verify(authorizations).revokeAllOf(1L);
    }

    @Test
    void rejectsPasswordChangeWithWrongCurrentPassword() {
        when(users.findUserById(42L)).thenReturn(Optional.of(user));
        String previousHash = user.getPasswordHash();

        assertThatThrownBy(() -> service.changePassword(42L, "wrong", "new secret", "current-token"))
                .isInstanceOfSatisfying(UnauthorizedException.class,
                        error -> assertThat(error.getErrorType()).isEqualTo(ErrorType.INVALID_CREDENTIALS));

        assertThat(user.getPasswordHash()).isEqualTo(previousHash);
        verifyNoInteractions(authorizations);
    }

    @Test
    void deletesUserAndRevokesTokens() {
        service.delete(1L, "secret");
        assertThat(user.isDeleted()).isTrue();
        verify(authorizations).revokeAllOf(1L);
    }

    @Test
    void rejectsWrongPasswordWithoutDeleting() {
        assertThatThrownBy(() -> service.delete(1L, "wrong"))
                .isInstanceOfSatisfying(UnauthorizedException.class,
                        error -> assertThat(error.getErrorType()).isEqualTo(ErrorType.INVALID_CREDENTIALS));
        assertThat(user.isDeleted()).isFalse();
        verifyNoInteractions(authorizations);
    }

    @Test
    void rejectsAlreadyDeletedUser() {
        user.delete();
        assertThatThrownBy(() -> service.delete(1L, "secret"))
                .isInstanceOfSatisfying(NotFoundException.class,
                        error -> assertThat(error.getErrorType()).isEqualTo(ErrorType.USER_NOT_FOUND));
        verifyNoInteractions(authorizations);
    }

    @Test
    void rejectsUserThatDoesNotExist() {
        when(users.findUserById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(1L, "secret"))
                .isInstanceOfSatisfying(NotFoundException.class,
                        error -> assertThat(error.getErrorType()).isEqualTo(ErrorType.USER_NOT_FOUND));
        verifyNoInteractions(authorizations);
    }

    @Test
    void rejectsAdministratorWithoutRevokingTokens() {
        User admin = mock(User.class);
        when(admin.getRole()).thenReturn(UserRole.ADMIN);
        when(users.findUserById(1L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.delete(1L, "secret"))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        error -> assertThat(error.getErrorType()).isEqualTo(ErrorType.ACCOUNT_DELETION_FORBIDDEN));
        verifyNoInteractions(authorizations);
        verify(admin, never()).delete();
    }
}
