package com.url.shortly.identity.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.url.shortly.identity.entity.EmailVerificationToken;
import com.url.shortly.identity.support.VerificationPurpose;

import jakarta.persistence.LockModeType;

public interface EmailVerificationTokenRepository
        extends JpaRepository<EmailVerificationToken, Long> {

    /** Serializes code checks for one account, like refresh rotation does. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from EmailVerificationToken t
             where t.userId = :userId and t.purpose = :purpose and t.consumedAt is null
             order by t.createdAt desc
            """)
    List<EmailVerificationToken> findActiveForUpdate(
            @Param("userId") Long userId, @Param("purpose") VerificationPurpose purpose);

    /** Non-locking read for verification and diagnostics. */
    List<EmailVerificationToken> findByUserIdAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
            Long userId, VerificationPurpose purpose);

    /** Public endpoints identify the account by the destination address. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from EmailVerificationToken t
             where t.email = :email and t.purpose = :purpose and t.consumedAt is null
             order by t.createdAt desc
            """)
    List<EmailVerificationToken> findActiveByEmailForUpdate(
            @Param("email") String email, @Param("purpose") VerificationPurpose purpose);

    /** Latest code for an address, used to enforce the resend cooldown. */
    @Query("""
            select t from EmailVerificationToken t
             where t.email = :email and t.purpose = :purpose
             order by t.createdAt desc
            """)
    List<EmailVerificationToken> findLatestByEmail(
            @Param("email") String email, @Param("purpose") VerificationPurpose purpose);

    /** Latest code for an account, independent of the destination address. */
    @Query("""
            select t from EmailVerificationToken t
             where t.userId = :userId and t.purpose = :purpose
             order by t.createdAt desc
            """)
    List<EmailVerificationToken> findLatestByUser(
            @Param("userId") Long userId, @Param("purpose") VerificationPurpose purpose);

    /** Invalidates every outstanding code for one account and flow. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update EmailVerificationToken t
               set t.consumedAt = :now
             where t.userId = :userId and t.purpose = :purpose and t.consumedAt is null
            """)
    int consumeActiveForUser(@Param("userId") Long userId,
                             @Param("purpose") VerificationPurpose purpose,
                             @Param("now") Instant now);
}
