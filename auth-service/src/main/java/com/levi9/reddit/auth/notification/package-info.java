/**
 * Events auth-service reports to notification-service through SQS: the message shape (envelope and payloads)
 * and the publisher that sends them.
 * Messages state facts only and never carry an email address.
 */
package com.levi9.reddit.auth.notification;
