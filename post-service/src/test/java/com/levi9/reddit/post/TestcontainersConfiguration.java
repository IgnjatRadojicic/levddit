package com.levi9.reddit.post;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import com.levi9.reddit.post.client.CommunityDirectory;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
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

	@Bean
	GenericContainer<?> motoContainer() {
		return new GenericContainer<>(DockerImageName.parse("motoserver/moto:5.2.5"))
				.withExposedPorts(5000);
	}

	/** Moto accepts any key pair; the base config has none, so tests set them along with the endpoint. */
	@Bean
	DynamicPropertyRegistrar s3Endpoint(GenericContainer<?> motoContainer) {
		return registry -> {
			registry.add("app.s3.endpoint",
					() -> "http://" + motoContainer.getHost() + ":" + motoContainer.getMappedPort(5000));
			registry.add("app.s3.access-key", () -> "test");
			registry.add("app.s3.secret-key", () -> "test");
		};
	}

	/**
	 * Stands in for community-service in tests that start the whole app (the HTTP client itself is tested in
	 * {@code HttpCommunityDirectoryTest}). Every community is active (named "community" plus its id) and every user a member, except
	 * {@link #UNAVAILABLE_COMMUNITY} and {@link #NON_MEMBER}.
	 */
	@Bean
	@Primary
	CommunityDirectory fakeCommunityDirectory() {
		return new CommunityDirectory() {
			@Override
			public Optional<String> findActiveName(long communityId) {
				return communityId == UNAVAILABLE_COMMUNITY ? Optional.empty() : Optional.of("community" + communityId);
			}

			@Override
			public boolean isMember(long communityId, long userId) {
				boolean member = findActiveName(communityId).isPresent() && userId != NON_MEMBER;
				awaitMembershipGate(communityId);
				return member;
			}
		};
	}

	/**
	 * One-shot gate for the shutdown/create race test. A test can park a membership check after the caller's checks
	 * have passed but before it writes, without replacing this bean — replacing it would create a second Spring
	 * context (and a second set of containers) in CI.
	 */
	static synchronized void blockMembershipCheck(long communityId, CountDownLatch passed, CountDownLatch release) {
		blockedCommunity = communityId;
		gatePassed = passed;
		gateRelease = release;
	}

	static synchronized void clearMembershipBlock() {
		blockedCommunity = null;
		gatePassed = null;
		gateRelease = null;
	}

	private static void awaitMembershipGate(long communityId) {
		Long blocked = blockedCommunity;
		CountDownLatch passed = gatePassed;
		CountDownLatch release = gateRelease;
		if (blocked == null || blocked != communityId || passed == null || release == null) {
			return;
		}
		clearMembershipBlock(); // only the first check is parked
		passed.countDown();
		try {
			if (!release.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("membership check was never released");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	private static volatile Long blockedCommunity;
	private static volatile CountDownLatch gatePassed;
	private static volatile CountDownLatch gateRelease;

	static final long UNAVAILABLE_COMMUNITY = 999L;
	static final long NON_MEMBER = 999L;

}
