package com.levi9.reddit.post.notification;

import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

@Configuration(proxyBeanMethods = false)
class NotificationSqsConfig {
    private static final Duration API_CALL_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    SqsClient notificationSqsClient(
            @Value("${app.notifications.region}") String region,
            @Value("${app.notifications.endpoint:}") String endpoint,
            @Value("${app.notifications.access-key:}") String accessKey,
            @Value("${app.notifications.secret-key:}") String secretKey
    ) {
        var builder = SqsClient.builder()
                .region(Region.of(region))
                .overrideConfiguration(configuration -> configuration.apiCallTimeout(API_CALL_TIMEOUT));
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }
        if (!accessKey.isBlank() && !secretKey.isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(accessKey, secretKey)));
        }
        return builder.build();
    }
}
