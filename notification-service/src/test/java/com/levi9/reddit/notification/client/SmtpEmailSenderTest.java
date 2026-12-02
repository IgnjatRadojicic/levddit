package com.levi9.reddit.notification.client;

import com.levi9.reddit.notification.config.EmailProperties;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmtpEmailSenderTest {
    @Test
    void buildsAndSendsAPlainTextAndHtmlMessage() throws Exception {
        JavaMailSender mail = mock(JavaMailSender.class);
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        when(mail.createMimeMessage()).thenReturn(message);

        new SmtpEmailSender(mail, new EmailProperties("sender@example.test", "", null))
                .send("recipient@example.test", new Email("Subject", "<p>HTML</p>", "Text"));

        message.saveChanges();
        assertThat(message.getSubject()).isEqualTo("Subject");
        assertThat(message.getFrom()[0].toString()).contains("sender@example.test");
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("recipient@example.test");
        assertThat(message.getContentType()).contains("multipart/mixed");
        verify(mail).send(message);
    }
}
