package com.levi9.reddit.auth;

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
import software.amazon.awssdk.services.sqs.SqsClient;

@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
	}

	/**
	 * A fake SQS, so tests that ban or register never reach real AWS. Same image as docker-compose, but without its
	 * init script, so the notification queue (default name and region) is created here before the app starts.
	 */
	@Bean
	GenericContainer<?> motoContainer() {
		var moto = new GenericContainer<>(DockerImageName.parse("motoserver/moto:5.2.5"))
				.withExposedPorts(5000);
		moto.start();
		try (var sqs = SqsClient.builder()
				.region(Region.EU_CENTRAL_1)
				.endpointOverride(URI.create(endpoint(moto)))
				.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
				.build()) {
			sqs.createQueue(request -> request.queueName("levddit-notifications"));
		}
		return moto;
	}

	/** Moto accepts any key pair; the base config has none, so tests set them along with the endpoint. */
	@Bean
	DynamicPropertyRegistrar notificationQueueEndpoint(GenericContainer<?> motoContainer) {
		return registry -> {
			registry.add("app.notifications.endpoint", () -> endpoint(motoContainer));
			registry.add("app.notifications.access-key", () -> "test");
			registry.add("app.notifications.secret-key", () -> "test");
		};
	}

	private static String endpoint(GenericContainer<?> moto) {
		return "http://" + moto.getHost() + ":" + moto.getMappedPort(5000);
	}

}
