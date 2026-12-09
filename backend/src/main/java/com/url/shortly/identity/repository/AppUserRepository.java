package com.url.shortly.identity.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.url.shortly.identity.entity.AppUser;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    /** Emails are normalized before every lookup and insert. */
    Optional<AppUser> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<AppUser> findByPendingEmail(String pendingEmail);

    /** Guards against two accounts claiming the same pending address. */
    boolean existsByPendingEmail(String pendingEmail);

    long countByStatus(com.url.shortly.shared.domain.UserStatus status);
}
