package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import com.levi9.reddit.auth.dto.RegisterDTO;
import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.entity.UserRole;
import com.levi9.reddit.auth.exception.ConflictException;
import com.levi9.reddit.auth.exception.ErrorType;
import com.levi9.reddit.auth.repository.UserRepository;
import com.levi9.reddit.auth.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Register, against real Postgres, following the agreed rules (workspace DECISIONS.md, 2026-11-18):
 * a new public account stays unverified until its code is consumed; a taken username may be named; a taken email must
 * never be named. Each call commits, and results are read back from the database. Verification and welcome events
 * reach the notification queue (Moto) only at their respective transaction commits.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AuthServiceRegisterTests {
    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private AuthService auth;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private NotificationQueueProperties queueProperties;

    @Autowired
    private JsonMapper json;

    private NotificationQueue queue;

    @BeforeEach
    void cleanTables() {
        jdbc.execute("TRUNCATE oauth2_authorization, users RESTART IDENTITY CASCADE");
        queue = new NotificationQueue(sqs, queueProperties, json);
        queue.clear();
    }

    @Test
    void aRegistrationSendsVerificationAndTheWelcomeOnlyAfterItIsConfirmed() {
        User created = auth.register(request("welcome_ana", "ana@example.test"));

        JsonNode message = queue.awaitEvent("EMAIL_VERIFICATION", created.getId());
        JsonNode payload = message.get("payload");
        assertThat(payload.get("userId").asLong()).isEqualTo(created.getId());
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("userId", "code");
        assertThat(payload.get("code").asString()).matches("\\d{6}");
        assertThat(created.isVerified()).isFalse();
        assertThat(created.getVerificationCodeHash()).doesNotContain(payload.get("code").asString());

        assertThat(auth.verifyEmail("ana@example.test", payload.get("code").asString())).isTrue();
        JsonNode welcome = queue.awaitEvent("USER_REGISTERED", "welcome_ana").get("payload");
        assertThat(welcome.propertyNames()).containsExactlyInAnyOrder("userId", "username");
        assertThat(users.findById(created.getId()).orElseThrow().isVerified()).isTrue();
        assertThat(auth.verifyEmail("ana@example.test", payload.get("code").asString())).isFalse();
    }

    @Test
    void incorrectVerificationAttemptsInvalidateTheCodeAndResendIssuesANewOne() {
        User created = auth.register(request("verify_ana", "verify@example.test"));
        JsonNode first = queue.awaitEvent("EMAIL_VERIFICATION", created.getId()).get("payload");
        String oldHash = created.getVerificationCodeHash();

        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(auth.verifyEmail("verify@example.test", "000000")).isFalse();
        }
        assertThat(users.findById(created.getId()).orElseThrow().getVerificationCodeHash()).isNull();
        assertThat(auth.verifyEmail("verify@example.test", first.get("code").asString())).isFalse();

        auth.resendVerification("verify@example.test");
        JsonNode resent = queue.awaitEvent("EMAIL_VERIFICATION", created.getId()).get("payload");
        assertThat(users.findById(created.getId()).orElseThrow().getVerificationCodeHash()).isNotEqualTo(oldHash);
        assertThat(auth.verifyEmail("verify@example.test", resent.get("code").asString())).isTrue();
    }

    @Test
    void aRejectedRegistrationIsNotReported() {
        User first = auth.register(request("taken", "first@example.test"));
        queue.awaitEvent("EMAIL_VERIFICATION", first.getId());

        assertThatThrownBy(() -> auth.register(request("TAKEN", "second@example.test")))
                .isInstanceOf(ConflictException.class);
        queue.assertNoEvent("EMAIL_VERIFICATION", first.getId(), Duration.ofSeconds(2));
        queue.assertNoEvent("USER_REGISTERED", "TAKEN", Duration.ofSeconds(2));
    }

    @Test
    void anAccountCreatedByAnAdminIsNotReported() {
        auth.createByAdmin(request("made_by_admin", "made@example.test"), UserRole.USER);

        queue.assertNoEvent("USER_REGISTERED", "made_by_admin", Duration.ofSeconds(2));
    }

    @Test
    void adminCreationPersistsTheChosenRoleWithAHashedPassword() {
        for (UserRole role : UserRole.values()) {
            String username = "created_" + role.name();
            User created = auth.createByAdmin(request(username, username + "@example.test"), role);
            User saved = users.findById(created.getId()).orElseThrow();
            assertThat(saved.getRole()).isEqualTo(role);
            assertThat(saved.getPasswordHash()).isNotEqualTo(PASSWORD);
            assertThat(passwordEncoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
            assertThat(saved.isBanned()).isFalse();
            assertThat(saved.isDeleted()).isFalse();
        }
        auth.register(request("public_user", "public@example.test"));
        assertThat(users.findByUsernameIgnoringCase("public_user").orElseThrow().getRole()).isEqualTo(UserRole.USER);
    }

    @Test
    void createsAUserAccountWithTheGivenDetails() {
        auth.register(request("Marko_92", "Marko@Example.test"));

        User saved = users.findByUsernameIgnoringCase("marko_92").orElseThrow();
        assertThat(saved.getUsername()).isEqualTo("Marko_92");
        assertThat(saved.getEmail()).isEqualTo("Marko@Example.test");
        assertThat(saved.getFirstName()).isEqualTo("Marko");
        assertThat(saved.getLastName()).isEqualTo("Markovic");
        assertThat(saved.getRole()).isEqualTo(UserRole.USER);
        assertThat(saved.isBanned()).isFalse();
        assertThat(saved.isDeleted()).isFalse();
    }

    @Test
    void storesOnlyAHashOfThePassword() {
        auth.register(request("marko", "marko@example.test"));

        String stored = users.findByUsernameIgnoringCase("marko").orElseThrow().getPasswordHash();
        assertThat(stored).isNotEqualTo(PASSWORD).doesNotContain(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, stored)).isTrue();
    }

    @Test
    void returnsTheSavedUserWithItsId() {
        User returned = auth.register(request("marko", "marko@example.test"));

        assertThat(returned.getId()).isEqualTo(users.findByUsernameIgnoringCase("marko").orElseThrow().getId());
        assertThat(returned.getUsername()).isEqualTo("marko");
    }

    @Test
    void rejectsATakenUsernameIgnoringCaseAndSavesNothing() {
        auth.register(request("Marko", "marko@example.test"));

        assertThatThrownBy(() -> auth.register(request("mARKO", "other@example.test")))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getErrorType()).isEqualTo(ErrorType.USERNAME_TAKEN));
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void rejectsATakenEmailIgnoringCaseWithoutRevealingIt() {
        auth.register(request("marko", "marko@example.test"));

        assertThatThrownBy(() -> auth.register(request("ana", "MARKO@example.test")))
                .isInstanceOfSatisfying(ConflictException.class, e -> {
                    assertThat(e.getErrorType()).isEqualTo(ErrorType.REGISTRATION_FAILED);
                    assertThat(e.getMessage()).doesNotContainIgnoringCase("email")
                            .doesNotContainIgnoringCase("marko@example.test");
                });
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void namesTheUsernameWhenBothUsernameAndEmailAreTaken() {
        auth.register(request("marko", "marko@example.test"));

        assertThatThrownBy(() -> auth.register(request("marko", "marko@example.test")))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getErrorType()).isEqualTo(ErrorType.USERNAME_TAKEN));
    }

    @Test
    void twoSimultaneousRegistrationsOfOneUsernameGiveOneAccountAndOneConflict() throws Exception {
        List<Outcome> outcomes = registerAtTheSameMoment(
                request("marko", "first@example.test"), request("MARKO", "second@example.test"));

        assertThat(outcomes).containsExactlyInAnyOrder(Outcome.CREATED, Outcome.USERNAME_TAKEN);
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void twoSimultaneousRegistrationsOfOneEmailGiveOneAccountAndOneHiddenConflict() throws Exception {
        List<Outcome> outcomes = registerAtTheSameMoment(
                request("marko", "same@example.test"), request("ana", "SAME@example.test"));

        assertThat(outcomes).containsExactlyInAnyOrder(Outcome.CREATED, Outcome.REGISTRATION_FAILED);
        assertThat(users.count()).isEqualTo(1);
    }

    private enum Outcome { CREATED, USERNAME_TAKEN, REGISTRATION_FAILED }

    /** Both requests start together; BCrypt between the checks and the insert makes them overlap. */
    private List<Outcome> registerAtTheSameMoment(RegisterDTO first, RegisterDTO second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (RegisterDTO request : List.of(first, second)) {
                futures.add(pool.submit((Callable<Outcome>) () -> {
                    start.await();
                    try {
                        auth.register(request);
                        return Outcome.CREATED;
                    } catch (ConflictException e) {
                        return Outcome.valueOf(e.getErrorType().name());
                    }
                }));
            }
            start.countDown();
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> future : futures) {
                try {
                    outcomes.add(future.get());
                } catch (ExecutionException e) {
                    throw new AssertionError("registration failed with something other than a 409", e.getCause());
                }
            }
            return outcomes;
        }
    }

    private static RegisterDTO request(String username, String email) {
        return new RegisterDTO(username, email, PASSWORD, "Marko", "Markovic");
    }
}
