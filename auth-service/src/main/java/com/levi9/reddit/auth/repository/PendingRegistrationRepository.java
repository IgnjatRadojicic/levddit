package com.levi9.reddit.auth.repository;

import com.levi9.reddit.auth.entity.PendingRegistration;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface PendingRegistrationRepository extends JpaRepository<PendingRegistration, Long> {

    /** Locks the sign-up while its code is checked, replaced or resent, so two requests never both use one code. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PendingRegistration p where lower(p.email) = lower(:email)")
    Optional<PendingRegistration> findForUpdateByEmail(@Param("email") String email);

    @Query("select p from PendingRegistration p where lower(p.username) = lower(:username)")
    Optional<PendingRegistration> findByUsernameIgnoringCase(@Param("username") String username);

    /** Frees a username or address whose sign-up ran out, before a new sign-up takes it. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from PendingRegistration p
            where p.expiresAt <= :now and (lower(p.username) = lower(:username) or lower(p.email) = lower(:email))
            """)
    int deleteExpiredFor(@Param("username") String username, @Param("email") String email, @Param("now") Instant now);

    @Modifying
    @Query("delete from PendingRegistration p where p.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);
}
