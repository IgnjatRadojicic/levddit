package com.levi9.reddit.notification.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.regions.providers.AwsRegionProvider;
import software.amazon.awssdk.services.sesv2.SesV2Client;

import java.time.Duration;

/**
 * The SES client used in production. A rejected address arrives as its own exception, separating a hopeless failure
 * from a temporary one. Building it opens no connection, so the service starts even when SES is unreachable.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EmailProperties.class)
class EmailConfig {

    // Lookup and send happen while the listener holds the message (60 s visibility); this keeps one send well inside.
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);

    /** Same region and credentials as the SQS listener: Moto's fake keys locally, the task role on AWS. */
    @Bean
    @ConditionalOnProperty(prefix = "app.email", name = "transport", havingValue = "ses", matchIfMissing = true)
    SesV2Client sesClient(AwsCredentialsProvider credentials, AwsRegionProvider region, EmailProperties props) {
        var builder = SesV2Client.builder()
                .credentialsProvider(credentials)
                .region(region.getRegion())
                .overrideConfiguration(config -> config.apiCallTimeout(SEND_TIMEOUT));
        if (props.endpoint() != null) {
            builder.endpointOverride(props.endpoint());
        }
        return builder.build();
    }
}
