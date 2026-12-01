package com.levi9.reddit.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

/**
 * Where ban and registration events go, bound from {@code app.notifications.*}. {@code endpoint}, {@code accessKey}
 * and {@code secretKey} are set only for Moto (dev profile). In production all three are empty: the SDK talks to
 * real SQS and signs with the ECS task role.
 */
@ConfigurationProperties(prefix = "app.notifications")
public record NotificationQueueProperties(String queueName, String region, URI endpoint, String accessKey,
                                          String secretKey) {
}
