package com.levi9.reddit.auth;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
	}

	/** A fake SQS, so tests that ban or register never reach real AWS. Same image as docker-compose. */
	@Bean
	GenericContainer<?> motoContainer() {
		return new GenericContainer<>(DockerImageName.parse("motoserver/moto:5.2.5"))
				.withExposedPorts(5000);
	}

	/** Moto accepts any key pair; the base config has none, so tests set them along with the endpoint. */
	@Bean
	DynamicPropertyRegistrar notificationQueueEndpoint(GenericContainer<?> motoContainer) {
		return registry -> {
			registry.add("app.notifications.endpoint",
					() -> "http://" + motoContainer.getHost() + ":" + motoContainer.getMappedPort(5000));
			registry.add("app.notifications.access-key", () -> "test");
			registry.add("app.notifications.secret-key", () -> "test");
		};
	}

}
