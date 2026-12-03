package com.levi9.reddit.notification.client;

import java.util.Optional;

/** Who to email: auth-service's address book, read over its {@code /internal} endpoint. */
public interface UserDirectory {

    /**
     * The user's username and address; empty if the user doesn't exist or was deleted (nobody to write to).
     *
     * @throws AuthServiceUnavailableException if auth-service couldn't answer: worth retrying
     */
    Optional<Recipient> findForEmail(long userId);

    /**
     * A pending sign-up's username and address; empty once it was confirmed, replaced or expired (its code is useless).
     *
     * @throws AuthServiceUnavailableException if auth-service couldn't answer: worth retrying
     */
    Optional<Recipient> findRegistration(long registrationId);
}
