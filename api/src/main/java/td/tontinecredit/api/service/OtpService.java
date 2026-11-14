package td.tontinecredit.api.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.util.FieldCryptoService;

@Service
@RequiredArgsConstructor
public class OtpService {

    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final Duration RATE_WINDOW = Duration.ofHours(1);
    private static final int MAX_REQUESTS_PER_HOUR = 3;
    private static final int MAX_ATTEMPTS = 3;

    private final StringRedisTemplate redis;
    private final FieldCryptoService crypto;
    private final SmsService sms;
    private final SecureRandom random = new SecureRandom();

    public void sendRegistrationOtp(String phone) {
        String phoneKey = crypto.hash(phone);

        // Limit: max 3 requests per hour for this phone number
        String rateKey = "rate:otp:request:" + phoneKey;
        Long count = redis.opsForValue().increment(rateKey);
        if (count != null && count == 1L) {
            redis.expire(rateKey, RATE_WINDOW);
        }
        if (count != null && count > MAX_REQUESTS_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Trop de demandes. Réessayez plus tard.");
        }

        // Create a 6-digit code and store only its fingerprint in Redis
        String otp = String.format("%06d", random.nextInt(1_000_000));
        String key = otpKey(phoneKey);
        redis.opsForHash().put(key, "otpHash", crypto.hash(otp));
        redis.opsForHash().put(key, "attempts", "0");
        redis.expire(key, OTP_TTL);

        sms.send(phone, "Votre code TontineCredit : " + otp
                + ". Valable 5 minutes. Ne le partagez avec personne.");
    }

    /** Checks the code. If correct, deletes it so it cannot be used twice. */
    public void verifyRegistrationOtp(String phone, String submittedOtp) {
        String key = otpKey(crypto.hash(phone));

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

        redis.delete(key);
    }

    private String otpKey(String phoneKey) {
        return "otp:register:" + phoneKey;
    }

    private ApiException invalidOtp() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_OTP", "Code incorrect ou expiré");
    }
}