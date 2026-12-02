package com.levi9.reddit.notification;

import java.net.URI;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * Real Postgres, and a fake AWS (Moto) with the notification queue and the email sender in it, for tests that start the
 * whole app.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {
    static final String QUEUE = "levddit-notifications";
    static final String SENDER = "levddit@gmail.com";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
    }

    /**
     * The queue is created before the app starts: the listener refuses a missing queue
     * (queue-not-found-strategy: fail), as it would on AWS, where Terraform creates it.
     */
    @Bean
    GenericContainer<?> moto() {
        var moto = new GenericContainer<>(DockerImageName.parse("motoserver/moto:5.2.5")).withExposedPorts(5000);
        moto.start();
        var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"));
        try (var sqs = SqsClient.builder().region(Region.EU_CENTRAL_1).endpointOverride(URI.create(endpoint(moto)))
                .credentialsProvider(credentials).build();
             var ses = SesV2Client.builder().region(Region.EU_CENTRAL_1).endpointOverride(URI.create(endpoint(moto)))
                .credentialsProvider(credentials).build()) {
            sqs.createQueue(request -> request.queueName(QUEUE));
            // Moto, like SES, refuses to send from an address it doesn't know.
            ses.createEmailIdentity(request -> request.emailIdentity(SENDER));
        }
        return moto;
    }

    @Bean
    DynamicPropertyRegistrar sqsProperties(GenericContainer<?> moto) {
        return registry -> {
            registry.add("spring.cloud.aws.sqs.endpoint", () -> endpoint(moto));
            registry.add("spring.cloud.aws.region.static", () -> "eu-central-1");
            registry.add("spring.cloud.aws.credentials.access-key", () -> "test");
            registry.add("spring.cloud.aws.credentials.secret-key", () -> "test");
            registry.add("app.notifications.queue-name", () -> QUEUE);
            registry.add("app.email.endpoint", () -> endpoint(moto));
            registry.add("app.email.sender", () -> SENDER);
            // No test reaches auth-service: tests that send emails replace the UserDirectory with a fake.
            registry.add("app.auth-service.url", () -> "http://auth-service.invalid:8081");
        };
    }

    private static String endpoint(GenericContainer<?> moto) {
        return "http://" + moto.getHost() + ":" + moto.getMappedPort(5000);
    }
}
