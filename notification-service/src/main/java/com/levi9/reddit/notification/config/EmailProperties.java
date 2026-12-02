package com.levi9.reddit.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

/**
 * The ban and welcome emails, bound from {@code app.email.*}. {@code endpoint} is set only for Moto (dev profile and
 * tests); on AWS it is empty and the SDK talks to real SES.
 */
@ConfigurationProperties(prefix = "app.email")
public record EmailProperties(String sender, URI endpoint) {
}
