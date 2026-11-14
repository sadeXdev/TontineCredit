package td.tontinecredit.api.service;

import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import td.tontinecredit.api.dto.request.LoginRequest;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.security.JwtService;
import td.tontinecredit.api.util.FieldCryptoService;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_WINDOW = Duration.ofMinutes(15);

    private final MemberRepository memberRepository;
    private final FieldCryptoService crypto;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final StringRedisTemplate redis;
    private final SmsService sms;

    private String dummyHash;

    public AuthTokens login(LoginRequest req) {
        String phone = req.phoneNumber().trim();
        String phoneHash = crypto.hash(phone);
        String failKey = "login:fail:" + phoneHash;

        String failures = redis.opsForValue().get(failKey);
        if (failures != null && Integer.parseInt(failures) >= MAX_FAILED_ATTEMPTS) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_TEMPORARILY_LOCKED",
                    "Trop de tentatives. Réessayez dans 15 minutes.");
        }

        Member member = memberRepository.findByPhoneHash(phoneHash).orElse(null);
        String hashToCheck = (member != null) ? member.getPasswordHash() : getDummyHash();
        boolean passwordOk = passwordEncoder.matches(req.password(), hashToCheck);

        if (member == null || !passwordOk) {
            Long count = redis.opsForValue().increment(failKey);
            if (count != null && count == 1L) {
                redis.expire(failKey, LOCK_WINDOW);
            }
            if (member != null && count != null && count == MAX_FAILED_ATTEMPTS) {
                sms.send(phone, "TontineCredit : 5 tentatives de connexion échouées sur votre compte. "
                        + "Si ce n'était pas vous, changez votre mot de passe.");
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Téléphone ou mot de passe incorrect");
        }

        redis.delete(failKey);
        return issueTokens(member.getId(), "MEMBER");
    }

    /** Swaps a refresh token for a new access token AND a new refresh token. */
    public AuthTokens refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN",
                    "Session expirée. Veuillez vous reconnecter.");
        }
        RefreshTokenService.Session session = refreshTokenService.consume(rawRefreshToken);
        return issueTokens(session.userId(), session.role());
    }

    public void logout(String rawRefreshToken) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokenService.revoke(rawRefreshToken);
        }
    }

    private AuthTokens issueTokens(UUID userId, String role) {
        String access = jwtService.createAccessToken(userId, role);
        String refresh = refreshTokenService.create(userId, role);
        return new AuthTokens(access, refresh, jwtService.getAccessTokenSeconds(), role);
    }

    private String getDummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("dummy-password-for-timing");
        }
        return dummyHash;
    }
}