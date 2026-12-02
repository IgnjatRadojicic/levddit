package com.levi9.reddit.notification.config;

import com.levi9.reddit.notification.client.AuthServiceProperties;
import com.levi9.reddit.notification.client.HttpUserDirectory;
import com.levi9.reddit.notification.client.UserDirectory;
import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * The auth-service client, built like post-service's community-service client. Short timeouts: the lookup runs while
 * the listener holds the message (60 s), and a slow auth-service should become a quick retry, not a stuck message.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthServiceProperties.class)
class AuthClientConfig {

    @Bean
    UserDirectory userDirectory(AuthServiceProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        RestClient http = RestClient.builder()
                .baseUrl(properties.url().toString())
                .requestFactory(requestFactory)
                .build();
        return new HttpUserDirectory(http);
    }
}
