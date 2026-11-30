package com.levi9.reddit.post.storage;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code endpoint}, {@code accessKey} and {@code secretKey} are set only for Moto (dev profile and tests). In
 * production all three are empty: the SDK talks to real S3 and signs with the ECS task role.
 */
@ConfigurationProperties(prefix = "app.s3")
public record S3Properties(String bucket, String region, URI endpoint, String accessKey, String secretKey) {
}
