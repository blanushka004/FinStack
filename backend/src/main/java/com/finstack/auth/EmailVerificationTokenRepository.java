package com.finstack.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, UUID> {
    @org.springframework.data.jpa.repository.Query("select token.user.id from EmailVerificationToken token where token.tokenHash = :hash")
    Optional<UUID> findUserIdByTokenHash(@org.springframework.data.repository.query.Param("hash") String hash);

    Optional<EmailVerificationToken> findByTokenHash(String tokenHash);
    void deleteByUserIdAndUsedAtIsNull(UUID userId);
}
