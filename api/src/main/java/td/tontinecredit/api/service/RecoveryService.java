package td.tontinecredit.api.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.util.FieldCryptoService;

/** Member password recovery: SMS code, then a short-lived reset token, then the new password. */
@Service
@RequiredArgsConstructor
@Slf4j
public class RecoveryService {

    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final Duration SESSION_TTL = Duration.ofMinutes(10);
    private static final Duration RATE_WINDOW = Duration.ofHours(1);
    private static final int MAX_REQUESTS_PER_HOUR = 3;
    private static final int MAX_ATTEMPTS = 3;

    private final StringRedisTemplate redis;
    private final FieldCryptoService crypto;
    private final SmsService sms;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final SecureRandom random = new SecureRandom();

    /** Step 1. The answer is the same whether or not the phone has an account. */
    public void requestOtp(String phone) {
        String phoneKey = crypto.hash(phone);

        String rateKey = "rate:recover:request:" + phoneKey;
        Long count = redis.opsForValue().increment(rateKey);
        if (count != null && count == 1L) {
            redis.expire(rateKey, RATE_WINDOW);
        }
        if (count != null && count > MAX_REQUESTS_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Trop de demandes. Réessayez plus tard.");
        }

        if (memberRepository.findByPhoneHash(phoneKey).isEmpty()) {
            return;                                           // silent: nothing is sent, nothing is revealed
        }

        String otp = String.format("%06d", random.nextInt(1_000_000));
        String key = otpKey(phoneKey);
        redis.opsForHash().put(key, "otpHash", crypto.hash(otp));
        redis.opsForHash().put(key, "attempts", "0");
        redis.expire(key, OTP_TTL);

        sms.send(phone, "Votre code de récupération TontineCredit : " + otp
                + ". Valable 5 minutes. Ne le partagez avec personne.");
    }

    /** Step 2. Returns a reset token that is valid for 10 minutes and works once. */
    public String verifyOtp(String phone, String submittedOtp) {
        String phoneKey = crypto.hash(phone);
        String key = otpKey(phoneKey);

        Object stored = redis.opsForHash().get(key, "otpHash");
        if (stored == null) {
            throw invalidOtp();
        }
        Long attempts = redis.opsForHash().increment(key, "attempts", 1L);
        if (attempts != null && attempts > MAX_ATTEMPTS) {
            redis.delete(key);
            throw invalidOtp();
        }
        byte[] expected = stored.toString().getBytes(StandardCharsets.UTF_8);
        byte[] actual = crypto.hash(submittedOtp).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw invalidOtp();
        }
        redis.delete(key);                                    // the code works once

        Member member = memberRepository.findByPhoneHash(phoneKey).orElseThrow(this::invalidOtp);
        String token = UUID.randomUUID().toString();
        redis.opsForValue().set(sessionKey(token), member.getId().toString(), SESSION_TTL);
        return token;
    }

    /** Step 3. New password, every old session ends, the member is told by SMS. */
    @Transactional
    public void resetPassword(String token, String newPassword, String confirmPassword) {
        if (!newPassword.equals(confirmPassword)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORDS_DIFFER",
                    "Les deux mots de passe ne sont pas identiques");
        }
        String memberId = redis.opsForValue().get(sessionKey(token));
        if (memberId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN",
                    "Lien expiré. Recommencez la récupération.");
        }
        Member member = memberRepository.findById(UUID.fromString(memberId))
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN",
                        "Lien expiré. Recommencez la récupération."));

        member.setPasswordHash(passwordEncoder.encode(newPassword));
        memberRepository.save(member);

        redis.delete(sessionKey(token));                      // single use
        String phone = crypto.decrypt(member.getPhoneNumber());
        redis.delete("login:fail:" + crypto.hash(phone));     // a locked account is unlocked by a real reset
        refreshTokenService.revokeAllFor(member.getId());     // every old session ends
        log.info("Password reset by SMS for member {}", member.getId());

        sms.send(phone, "Votre mot de passe TontineCredit a été modifié. "
                + "Si ce n'était pas vous, contactez le support immédiatement.");
    }

    private String otpKey(String phoneKey) { return "otp:recover:" + phoneKey; }

    private String sessionKey(String token) { return "recover:session:" + crypto.hash(token); }

    private ApiException invalidOtp() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OTP", "Code incorrect ou expiré");
    }
}
