package com.levi9.reddit.notification.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.levi9.reddit.notification.config.EmailProperties;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.BadRequestException;
import software.amazon.awssdk.services.sesv2.model.MessageRejectedException;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.TooManyRequestsException;

/** What goes to SES, and which SES failures are hopeless (rejected) and which must reach SQS for a retry. */
class SesEmailSenderTest {
    private static final Email EMAIL = new Email("Subject", "<p>html</p>", "text");

    private final SesV2Client ses = mock(SesV2Client.class);

    @Test
    void sendsFromTheSenderWithBothBodies() {
        new SesEmailSender(ses, new EmailProperties("levddit@gmail.com", "", null)).send("marko@example.test", EMAIL);

        SendEmailRequest request = captured();
        assertThat(request.fromEmailAddress()).isEqualTo("levddit@gmail.com");
        assertThat(request.destination().toAddresses()).containsExactly("marko@example.test");
        assertThat(request.content().simple().subject().data()).isEqualTo("Subject");
        assertThat(request.content().simple().body().html().data()).isEqualTo("<p>html</p>");
        assertThat(request.content().simple().body().text().data()).isEqualTo("text");
    }

    @Test
    void aDisplayNameGoesInFrontOfTheAddress() {
        new SesEmailSender(ses, new EmailProperties("levddit@gmail.com", "levddit", null)).send("marko@example.test", EMAIL);

        assertThat(captured().fromEmailAddress()).isEqualTo("\"levddit\" <levddit@gmail.com>");
    }

    @Test
    void aRejectedOrMalformedAddressIsHopeless() {
        var sender = new SesEmailSender(ses, new EmailProperties("levddit@gmail.com", "", null));

        failWith(MessageRejectedException.builder().message("Email address is not verified").build());
        assertThatThrownBy(() -> sender.send("x@example.test", EMAIL)).isInstanceOf(EmailRejectedException.class);

        failWith(BadRequestException.builder().message("Invalid address").build());
        assertThatThrownBy(() -> sender.send("not an address", EMAIL)).isInstanceOf(EmailRejectedException.class);
    }

    /** SES's message names the rejected identity, i.e. the recipient's address: it must not travel on to the logs. */
    @Test
    void aRejectionCarriesTheErrorCodeAndRequestIdButNeverTheAddress() {
        var sender = new SesEmailSender(ses, new EmailProperties("levddit@gmail.com", "", null));
        failWith(MessageRejectedException.builder()
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("MessageRejected")
                        .errorMessage("Email address is not verified. The following identities failed the check in "
                                + "region EU-CENTRAL-1: marko@example.test").build())
                .requestId("req-123")
                .build());

        assertThatThrownBy(() -> sender.send("marko@example.test", EMAIL))
                .isInstanceOfSatisfying(EmailRejectedException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo("MessageRejected");
                    assertThat(e.requestId()).isEqualTo("req-123");
                    assertThat(e.getMessage()).doesNotContain("marko@example.test");
                    assertThat(e.getCause()).isNull();
                });
    }

    @Test
    void throttlingAndNetworkFailuresAreLeftForARetry() {
        var sender = new SesEmailSender(ses, new EmailProperties("levddit@gmail.com", "", null));

        failWith(TooManyRequestsException.builder().message("slow down").build());
        assertThatThrownBy(() -> sender.send("x@example.test", EMAIL)).isInstanceOf(TooManyRequestsException.class);

        failWith(SdkClientException.create("connection refused"));
        assertThatThrownBy(() -> sender.send("x@example.test", EMAIL)).isInstanceOf(SdkClientException.class);
    }

    @SuppressWarnings("unchecked")
    private SendEmailRequest captured() {
        ArgumentCaptor<Consumer<SendEmailRequest.Builder>> request = ArgumentCaptor.forClass(Consumer.class);
        verify(ses).sendEmail(request.capture());
        SendEmailRequest.Builder builder = SendEmailRequest.builder();
        request.getValue().accept(builder);
        return builder.build();
    }

    @SuppressWarnings("unchecked")
    private void failWith(RuntimeException failure) {
        when(ses.sendEmail(any(Consumer.class))).thenThrow(failure);
    }
}
