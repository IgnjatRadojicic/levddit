package com.levi9.reddit.notification.client;

public interface EmailSender {
    void send(String to, Email email);
}
