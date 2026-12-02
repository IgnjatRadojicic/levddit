package com.levi9.reddit.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

/**
 * The ban and welcome emails, bound from {@code app.email.*}. {@code senderName} is an optional display name for the
 * From header (empty: the plain address). {@code endpoint} is set only for Moto (dev profile and tests); on AWS it is
 * empty and the SDK talks to real SES.
 */
@ConfigurationProperties(prefix = "app.email")
public record EmailProperties(String sender, String senderName, URI endpoint) {

    /** The From header: {@code "name" <address>} with a display name, the plain address without one. */
    public String from() {
        return senderName == null || senderName.isBlank() ? sender : "\"" + senderName + "\" <" + sender + ">";
    }
}
