package com.levi9.reddit.auth.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.time.Duration;

/**
 * The SQS client for notification events, built like post-service's S3 client. Building it opens no connection,
 * so auth-service starts even when SQS is unreachable: a missing notification must never stop logins.
 * The queue itself is never created here: Terraform owns it on AWS, and Moto's init script creates it locally
 * (docker/moto/init-sqs.py).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NotificationQueueProperties.class)
class NotificationQueueConfig {

    // A ban or registration waits for the send after its commit; this caps that wait, retries included.
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    SqsClient sqsClient(NotificationQueueProperties props) {
        var builder = SqsClient.builder()
                .region(Region.of(props.region()))
                .overrideConfiguration(config -> config.apiCallTimeout(SEND_TIMEOUT));
        if (props.endpoint() != null) {
            builder.endpointOverride(props.endpoint());
        }
        if (props.accessKey() != null) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(props.accessKey(), props.secretKey())));
        }
        // Without keys the SDK finds its own credentials: the task role on ECS.
        return builder.build();
    }
}
