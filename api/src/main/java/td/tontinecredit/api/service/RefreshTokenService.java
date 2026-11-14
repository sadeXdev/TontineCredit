package td.tontinecredit.api.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.util.FieldCryptoService;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    /** Who a refresh token belongs to. */
    public record Session(UUID userId, String role) {}

    private final StringRedisTemplate redis;
    private final FieldCryptoService crypto;
    private final SecureRandom random = new SecureRandom();

    @Value("${app.jwt.refresh-token-days}")
    private long refreshTokenDays;

    /** Creates a new random refresh token and remembers it in Redis. */
    public String create(UUID userId, String role) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        redis.opsForValue().set(
                key(rawToken),
                userId + ":" + role,
                Duration.ofDays(refreshTokenDays));

        return rawToken;
    }

    /**
     * Uses up a refresh token: finds it AND deletes it in one atomic step.
     * Two requests using the same token at the same time cannot both succeed.
     */
    public Session consume(String rawToken) {
        String value = redis.opsForValue().getAndDelete(key(rawToken));
        if (value == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN",
                    "Session expirée. Veuillez vous reconnecter.");
        }
        String[] parts = value.split(":", 2);
        return new Session(UUID.fromString(parts[0]), parts[1]);
    }

    /** Cancels a refresh token (used at logout). Does nothing if it doesn't exist. */
    public void revoke(String rawToken) {
        redis.delete(key(rawToken));
    }

    private String key(String rawToken) {
        return "refresh:" + crypto.hash(rawToken);
    }
}