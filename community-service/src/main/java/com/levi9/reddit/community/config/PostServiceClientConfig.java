package com.levi9.reddit.community.config;

import com.levi9.reddit.community.client.HttpPostServiceClient;
import com.levi9.reddit.community.client.PostServiceClient;
import com.levi9.reddit.community.client.PostServiceProperties;
import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * The post-service client. Short timeouts: an admin waits for the shutdown, and a slow post-service should turn into
 * a quick error instead of a hanging request.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PostServiceProperties.class)
class PostServiceClientConfig {

    @Bean
    PostServiceClient postServiceClient(PostServiceProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        RestClient http = RestClient.builder()
                .baseUrl(properties.url().toString())
                .requestFactory(requestFactory)
                .build();
        return new HttpPostServiceClient(http);
    }
}
