package com.levi9.reddit.community;

import com.levi9.reddit.community.client.PostServiceClient;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfiguration {

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
	}

	/**
	 * Stands in for post-service in tests that start the whole app (the HTTP client itself is tested in
	 * {@code HttpPostServiceClientTest}). Calls are recorded so the shutdown integration test can assert them.
	 */
	@Bean
	@Primary
	PostServiceClient fakePostServiceClient() {
		return new RecordingPostServiceClient();
	}

	static final class RecordingPostServiceClient implements PostServiceClient {
		private static final List<Call> CALLS = new CopyOnWriteArrayList<>();

		@Override
		public void removePosts(long communityId, long actorId) {
			CALLS.add(new Call(communityId, actorId));
		}

		static void clear() {
			CALLS.clear();
		}

		static List<Call> calls() {
			return List.copyOf(CALLS);
		}

		record Call(long communityId, long actorId) {}
	}
}
