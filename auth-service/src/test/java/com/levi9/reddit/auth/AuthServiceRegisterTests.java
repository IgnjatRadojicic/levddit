package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import com.levi9.reddit.auth.dto.RegisterDTO;
import com.levi9.reddit.auth.entity.User;
import com.levi9.reddit.auth.entity.UserRole;
import com.levi9.reddit.auth.exception.ConflictException;
import com.levi9.reddit.auth.exception.ErrorType;
import com.levi9.reddit.auth.exception.NotFoundException;
import com.levi9.reddit.auth.exception.TooManyRequestsException;
import com.levi9.reddit.auth.repository.UserRepository;
import com.levi9.reddit.auth.service.AuthService;
import com.levi9.reddit.auth.service.EmailVerificationService;
import com.levi9.reddit.auth.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Register, against real Postgres, following the agreed rules (workspace DECISIONS.md, 2026-11-18 and 2026-12-03):
 * each submitted form waits in pending_registrations and becomes an account only when its emailed code is entered
 * together with that form's id (the controller keeps it in the browser's session; here it is passed by hand); a taken
 * username may be named; a taken email must never be named. Each call commits, and results are read back from the
 * database. Codes and the welcome reach the notification queue (Moto) only at their transaction's commit.
 * The session itself is tested over HTTP in {@link RegistrationSessionTests}.
 */
@Import({TestcontainersConfiguration.class, AuthServiceRegisterTests.TestClock.class})
@SpringBootTest
class AuthServiceRegisterTests {
    private static final String PASSWORD = "correct horse battery";

    @TestConfiguration(proxyBeanMethods = false)
    static class TestClock {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @Autowired
    private AuthService auth;

    @Autowired
    private RegistrationService registrations;

    @Autowired
    private EmailVerificationService emailVerification;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private MutableClock clock;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private NotificationQueueProperties queueProperties;

    @Autowired
    private JsonMapper json;

    private NotificationQueue queue;

    @BeforeEach
    void cleanTables() {
        jdbc.execute("TRUNCATE oauth2_authorization, pending_registrations, users RESTART IDENTITY CASCADE");
        queue = new NotificationQueue(sqs, queueProperties, json);
        queue.clear();
        // The per-address email budget lives in memory for the whole context: a day later, every address has it back.
        clock.advance(Duration.ofDays(1));
    }

    // --- Signing up keeps the form; its code, with its id, creates the account ---

    @Test
    void aSignUpCreatesNoAccountAndEmailsOnlyAnIdAndACode() {
        long id = auth.register(request("Marko_92", "Marko@Example.test"), null);

        assertThat(users.count()).isZero();
        JsonNode payload = queue.awaitRegistrationCode(id).get("payload");
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("registrationId", "code");
        assertThat(payload.get("code").asString()).matches("\\d{6}");
        String storedCode = jdbc.queryForObject("SELECT code_hash FROM pending_registrations WHERE id = ?", String.class, id);
        assertThat(storedCode).doesNotContain(payload.get("code").asString());
        String storedPassword = jdbc.queryForObject(
                "SELECT password_hash FROM pending_registrations WHERE id = ?", String.class, id);
        assertThat(storedPassword).doesNotContain(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, storedPassword)).isTrue();
    }

    @Test
    void theRightCodeCreatesTheAccountAsTypedAndOnlyThenSendsTheWelcome() {
        long id = auth.register(request("Marko_92", "Marko@Example.test"), null);
        String code = codeFor(id);
        queue.assertNoEvent("USER_REGISTERED", "Marko_92", Duration.ofSeconds(1));

        assertThat(auth.verifyEmail("marko@example.test", code, id)).isTrue();

        User saved = users.findByUsernameIgnoringCase("marko_92").orElseThrow();
        assertThat(saved.getUsername()).isEqualTo("Marko_92");
        assertThat(saved.getEmail()).isEqualTo("Marko@Example.test");
        assertThat(saved.getFirstName()).isEqualTo("Marko");
        assertThat(saved.getLastName()).isEqualTo("Markovic");
        assertThat(saved.getRole()).isEqualTo(UserRole.USER);
        assertThat(saved.isVerified()).isTrue();
        assertThat(saved.isBanned()).isFalse();
        assertThat(saved.isDeleted()).isFalse();
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
        assertThat(pendingCount()).isZero();

        JsonNode welcome = queue.awaitEvent("USER_REGISTERED", "Marko_92").get("payload");
        assertThat(welcome.get("userId").asLong()).isEqualTo(saved.getId());
        assertThat(auth.verifyEmail("marko@example.test", code, id)).isFalse();
    }

    @Test
    void theRightCodeWithoutItsFormOrForAnotherAddressConfirmsNothing() {
        long id = auth.register(request("marko", "marko@example.test"), null);
        String code = codeFor(id);

        assertThat(auth.verifyEmail("marko@example.test", code, null)).isFalse();
        assertThat(auth.verifyEmail("other@example.test", code, id)).isFalse();
        assertThat(users.count()).isZero();
        assertThat(auth.verifyEmail("marko@example.test", code, id)).isTrue();
    }

    @Test
    void fiveWrongCodesBurnTheCodeAndResendIssuesANewOne() {
        long id = auth.register(request("verify_ana", "verify@example.test"), null);
        String first = codeFor(id);

        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(auth.verifyEmail("verify@example.test", wrong(first), id)).isFalse();
        }
        assertThat(auth.verifyEmail("verify@example.test", first, id)).isFalse();

        auth.resendVerification("verify@example.test", id);
        assertThat(auth.verifyEmail("verify@example.test", codeFor(id), id)).isTrue();
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void anExpiredCodeFailsButResendWorksUntilTheFormItselfExpires() {
        long id = auth.register(request("late_ana", "late@example.test"), null);
        String code = codeFor(id);

        clock.advance(Duration.ofMinutes(16));
        assertThat(auth.verifyEmail("late@example.test", code, id)).isFalse();
        auth.resendVerification("late@example.test", id);
        assertThat(auth.verifyEmail("late@example.test", codeFor(id), id)).isTrue();
    }

    @Test
    void anExpiredFormCannotBeConfirmedOrResent() {
        long id = auth.register(request("gone_ana", "gone@example.test"), null);
        queue.awaitRegistrationCode(id);

        clock.advance(Duration.ofHours(1));
        auth.resendVerification("gone@example.test", id);
        assertNoCode(id);
        assertThatThrownBy(() -> registrations.getForEmail(id)).isInstanceOf(NotFoundException.class);
    }

    // --- Nobody else's form is ever replaced, and one inbox gets a bounded number of codes ---

    @Test
    void anotherSignUpForTheSameAddressLeavesTheFirstFormAndItsCodeAlone() {
        long victim = auth.register(request("alice", "victim@example.test"), null);
        String victimCode = codeFor(victim);
        long attacker = auth.register(new RegisterDTO("mallory", "VICTIM@example.test", "attacker password", "M", "M"), null);
        String attackerCode = codeFor(attacker);

        assertThat(pendingCount()).isEqualTo(2);
        assertThat(auth.verifyEmail("victim@example.test", attackerCode, victim)).isFalse();
        assertThat(auth.verifyEmail("victim@example.test", victimCode, victim)).isTrue();

        User saved = users.findByUsernameIgnoringCase("alice").orElseThrow();
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
        assertThat(users.findByUsernameIgnoringCase("mallory")).isEmpty();
        assertThat(pendingCount()).isZero();
        assertThat(auth.verifyEmail("victim@example.test", attackerCode, attacker)).isFalse();
    }

    @Test
    void signingUpAgainFromTheSameBrowserReplacesItsOwnForm() {
        long id = auth.register(request("first_try", "same@example.test"), null);
        String firstCode = codeFor(id);
        long again = auth.register(new RegisterDTO("second_try", "same@example.test", "another long password", "A", "A"), id);
        String secondCode = codeFor(again);

        assertThat(again).isEqualTo(id);
        assertThat(pendingCount()).isEqualTo(1);
        assertThat(auth.verifyEmail("same@example.test", firstCode, id)).isFalse();
        assertThat(auth.verifyEmail("same@example.test", secondCode, id)).isTrue();
        User saved = users.findByUsernameIgnoringCase("second_try").orElseThrow();
        assertThat(passwordEncoder.matches("another long password", saved.getPasswordHash())).isTrue();
    }

    @Test
    void oneAddressGetsAtMostFiveCodesAnHourAcrossSignUpsAndResends() {
        long id = auth.register(request("busy_ana", "busy@example.test"), null);
        queue.awaitRegistrationCode(id);
        for (int resend = 0; resend < 4; resend++) {
            auth.resendVerification("busy@example.test", id);
            queue.awaitRegistrationCode(id);
        }

        auth.resendVerification("busy@example.test", id);
        assertNoCode(id);
        assertThatThrownBy(() -> auth.register(request("someone_else", "BUSY@example.test"), null))
                .isInstanceOf(TooManyRequestsException.class);

        clock.advance(Duration.ofMinutes(12));
        auth.resendVerification("busy@example.test", id);
        queue.awaitRegistrationCode(id);
    }

    // --- A pending username is held, but not for long ---

    @Test
    void aPendingUsernameIsHeldAgainstOtherForms() {
        auth.register(request("Marko", "marko@example.test"), null);

        assertThatThrownBy(() -> auth.register(request("mARKO", "other@example.test"), null))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getErrorType()).isEqualTo(ErrorType.USERNAME_TAKEN));
        assertThat(pendingCount()).isEqualTo(1);
    }

    @Test
    void anExpiredFormFreesItsUsername() {
        auth.register(request("marko", "marko@example.test"), null);
        clock.advance(Duration.ofHours(1));

        long id = auth.register(request("marko", "other@example.test"), null);

        assertThat(pendingCount()).isEqualTo(1);
        assertThat(auth.verifyEmail("other@example.test", codeFor(id), id)).isTrue();
    }

    @Test
    void theHourlyCleanupDeletesOnlyExpiredForms() {
        auth.register(request("old_one", "old@example.test"), null);
        clock.advance(Duration.ofMinutes(59));
        auth.register(request("new_one", "new@example.test"), null);
        clock.advance(Duration.ofMinutes(1));

        assertThat(registrations.purgeExpired()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT username FROM pending_registrations", String.class))
                .containsExactly("new_one");
    }

    @Test
    void aUsernameTakenBeforeTheCodeIsEnteredDropsTheForm() {
        long id = auth.register(request("marko", "marko@example.test"), null);
        String code = codeFor(id);
        auth.createByAdmin(request("MARKO", "admin-made@example.test"), UserRole.USER);

        assertThat(auth.verifyEmail("marko@example.test", code, id)).isFalse();

        assertThat(pendingCount()).isZero();
        assertThat(users.count()).isEqualTo(1);
        queue.assertNoEvent("USER_REGISTERED", "marko", Duration.ofSeconds(2));
    }

    // --- Taken by an existing account ---

    @Test
    void rejectsAUsernameOfAnAccountIgnoringCaseAndKeepsNothing() {
        auth.createByAdmin(request("Marko", "marko@example.test"), UserRole.USER);

        assertThatThrownBy(() -> auth.register(request("mARKO", "other@example.test"), null))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getErrorType()).isEqualTo(ErrorType.USERNAME_TAKEN));
        assertThat(pendingCount()).isZero();
    }

    @Test
    void rejectsAnEmailOfAnAccountIgnoringCaseWithoutRevealingIt() {
        auth.createByAdmin(request("marko", "marko@example.test"), UserRole.USER);

        assertThatThrownBy(() -> auth.register(request("ana", "MARKO@example.test"), null))
                .isInstanceOfSatisfying(ConflictException.class, e -> {
                    assertThat(e.getErrorType()).isEqualTo(ErrorType.REGISTRATION_FAILED);
                    assertThat(e.getMessage()).doesNotContainIgnoringCase("email")
                            .doesNotContainIgnoringCase("marko@example.test");
                });
        assertThat(pendingCount()).isZero();
    }

    @Test
    void namesTheUsernameWhenBothUsernameAndEmailAreTaken() {
        auth.createByAdmin(request("marko", "marko@example.test"), UserRole.USER);

        assertThatThrownBy(() -> auth.register(request("marko", "marko@example.test"), null))
                .isInstanceOfSatisfying(ConflictException.class,
                        e -> assertThat(e.getErrorType()).isEqualTo(ErrorType.USERNAME_TAKEN));
    }

    @Test
    void aChangedAddressIsStillConfirmedThroughTheSameEndpointWithoutAForm() {
        User marko = auth.createByAdmin(request("marko", "marko@example.test"), UserRole.USER);
        transaction.executeWithoutResult(status -> emailVerification.issue(users.findUserById(marko.getId()).orElseThrow()));
        String code = queue.awaitEvent("EMAIL_VERIFICATION", marko.getId()).get("payload").get("code").asString();

        assertThat(auth.verifyEmail("marko@example.test", code, null)).isTrue();
        assertThat(users.findById(marko.getId()).orElseThrow().isVerified()).isTrue();
        queue.assertNoEvent("USER_REGISTERED", "marko", Duration.ofSeconds(2));
    }

    // --- Admin creation is unchanged: an account at once, no code, no welcome ---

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
            assertThat(saved.isVerified()).isTrue();
        }
    }

    // --- Two sign-ups at the same moment ---

    @Test
    void twoSimultaneousSignUpsOfOneUsernameKeepOneAndNameTheConflict() throws Exception {
        List<Outcome> outcomes = registerAtTheSameMoment(
                request("marko", "first@example.test"), request("MARKO", "second@example.test"));

        assertThat(outcomes).containsExactlyInAnyOrder(Outcome.CREATED, Outcome.USERNAME_TAKEN);
        assertThat(pendingCount()).isEqualTo(1);
    }

    @Test
    void twoSimultaneousSignUpsOfOneEmailKeepBothForms() throws Exception {
        String email = "same-" + UUID.randomUUID() + "@example.test";
        List<Outcome> outcomes = registerAtTheSameMoment(request("marko", email), request("ana", email.toUpperCase()));

        assertThat(outcomes).containsExactly(Outcome.CREATED, Outcome.CREATED);
        assertThat(pendingCount()).isEqualTo(2);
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
                        auth.register(request, null);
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

    /** The newest code emailed for this form. */
    private String codeFor(long registrationId) {
        return queue.awaitRegistrationCode(registrationId).get("payload").get("code").asString();
    }

    private void assertNoCode(long registrationId) {
        assertThatThrownBy(() -> queue.awaitRegistrationCode(registrationId)).isInstanceOf(AssertionError.class);
    }

    private int pendingCount() {
        return jdbc.queryForObject("SELECT count(*) FROM pending_registrations", Integer.class);
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }

    private static RegisterDTO request(String username, String email) {
        return new RegisterDTO(username, email, PASSWORD, "Marko", "Markovic");
    }
}
