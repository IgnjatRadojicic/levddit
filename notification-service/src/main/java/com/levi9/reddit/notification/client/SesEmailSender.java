package com.levi9.reddit.notification.client;

import com.levi9.reddit.notification.config.EmailProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.BadRequestException;
import software.amazon.awssdk.services.sesv2.model.Content;
import software.amazon.awssdk.services.sesv2.model.MessageRejectedException;

/**
 * Sends one finished email through SES from the configured sender. SES refusing the address or the request itself
 * (MessageRejected, BadRequest) becomes {@link EmailRejectedException}: hopeless. Every other failure (throttling, SES
 * down, network, timeout) is left as it is, so it reaches the listener and SQS retries.
 */
@Component
@ConditionalOnProperty(prefix = "app.email", name = "transport", havingValue = "ses", matchIfMissing = true)
@RequiredArgsConstructor
public class SesEmailSender implements EmailSender {
    private final SesV2Client ses;
    private final EmailProperties props;

    @Override
    public void send(String to, Email email) {
        try {
            ses.sendEmail(request -> request
                    .fromEmailAddress(props.from())
                    .destination(destination -> destination.toAddresses(to))
                    .content(content -> content.simple(message -> message
                            .subject(utf8(email.subject()))
                            .body(body -> body.html(utf8(email.html())).text(utf8(email.text()))))));
        } catch (MessageRejectedException | BadRequestException e) {
            // Only the code and request id travel on: SES's message lists the rejected address.
            String code = e.awsErrorDetails() == null ? e.getClass().getSimpleName() : e.awsErrorDetails().errorCode();
            throw new EmailRejectedException(code, e.requestId());
        }
    }

    private static Content utf8(String data) {
        return Content.builder().data(data).charset("UTF-8").build();
    }
}
