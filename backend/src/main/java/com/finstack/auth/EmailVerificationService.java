package com.finstack.auth;

import com.finstack.user.User;
import com.finstack.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;

@Service
public class EmailVerificationService {
    private final EmailVerificationTokenRepository tokens;
    private final UserRepository users;
    private final EmailDeliveryService delivery;
    private final EmailVerificationProperties properties;
    private final PasswordResetRateLimiter limiter;
    private final SecureRandom random = new SecureRandom();

    public EmailVerificationService(EmailVerificationTokenRepository tokens, UserRepository users,
                                    EmailDeliveryService delivery, EmailVerificationProperties properties,
                                    PasswordResetRateLimiter limiter) {
        this.tokens = tokens;
        this.users = users;
        this.delivery = delivery;
        this.properties = properties;
        this.limiter = limiter;
    }

    boolean allowResend(String email, String ipAddress) {
        return limiter.allow("verify", email, ipAddress == null ? "unknown" : ipAddress);
    }

    @Transactional
    public void issueFor(User user) {
        if (user.isEmailVerified()) {
            return;
        }
        tokens.deleteByUserIdAndUsedAtIsNull(user.getId());
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new EmailVerificationToken(user, PasswordResetService.hash(raw),
                OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(properties.expirationMinutes())));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                delivery.sendVerification(user, raw);
            }
        });
    }

    @Transactional
    public boolean verify(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 256) {
            return false;
        }
        String hash = PasswordResetService.hash(rawToken);
        return tokens.findUserIdByTokenHash(hash)
                .flatMap(users::findByIdForUpdate)
                .filter(user -> !user.isEmailVerified())
                .flatMap(user -> tokens.findByTokenHash(hash)
                        .filter(token -> token.isUsable(OffsetDateTime.now(ZoneOffset.UTC)))
                        .map(token -> {
                            token.consume();
                            user.verifyEmail();
                            return true;
                        }))
                .orElse(false);
    }
}
