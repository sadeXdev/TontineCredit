package td.tontinecredit.api.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.entity.Admin;
import td.tontinecredit.api.entity.Mfi;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.AdminRepository;
import td.tontinecredit.api.repository.MfiRepository;
import td.tontinecredit.api.util.FieldCryptoService;

/** Password recovery by email link, for lenders ("mfi") and admins ("admin"). */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailRecoveryService {

    private static final Duration TOKEN_TTL = Duration.ofMinutes(30);
    private static final Duration RATE_WINDOW = Duration.ofHours(1);
    private static final int MAX_REQUESTS_PER_HOUR = 3;
    private static final int MAX_CODE_ATTEMPTS = 5;

    private final StringRedisTemplate redis;
    private final FieldCryptoService crypto;
    private final EmailService emailService;
    private final MfiRepository mfiRepository;
    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final TwoFactorService twoFactorService;
    private final AuditService auditService;
    private final SecureRandom random = new SecureRandom();

    @Value("${app.public-base-url}")
    private String baseUrl;

    // ---------------------------------------------------------------
    // Step 1: ask for a link. The answer never reveals whether the email exists.
    // ---------------------------------------------------------------
    public void requestReset(String kind, String rawEmail) {
        String email = rawEmail.trim().toLowerCase();

        String rateKey = "rate:recover:email:" + crypto.hash(kind + ":" + email);
        Long count = redis.opsForValue().increment(rateKey);
        if (count != null && count == 1L) {
            redis.expire(rateKey, RATE_WINDOW);
        }
        if (count != null && count > MAX_REQUESTS_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Trop de demandes. Réessayez plus tard.");
        }

        UUID id = null;
        if ("mfi".equals(kind)) {
            id = mfiRepository.findByEmail(email).map(Mfi::getId).orElse(null);
        } else {
            id = adminRepository.findByEmail(email).filter(Admin::isActive).map(Admin::getId).orElse(null);
        }
        if (id == null) {
            return;                                           // silent
        }

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set(tokenKey(token), kind + ":" + id, TOKEN_TTL);

        emailService.send(email, "Réinitialisation de votre mot de passe TontineCredit",
                "Vous avez demandé la réinitialisation de votre mot de passe.\n"
                + "Cliquez sur ce lien (valable 30 minutes) : " + baseUrl + "/reset-password?token=" + token + "\n"
                + "Si vous n'êtes pas à l'origine de cette demande, ignorez cet email.");
    }

    // ---------------------------------------------------------------
    // Step 2: the new password
    // ---------------------------------------------------------------
    @Transactional
    public void resetPassword(String kind, String token, String newPassword, String confirm, String twoFactorCode) {
        if (!newPassword.equals(confirm)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORDS_DIFFER",
                    "Les deux mots de passe ne sont pas identiques");
        }
        String stored = redis.opsForValue().get(tokenKey(token));
        if (stored == null || !stored.startsWith(kind + ":")) {
            throw invalidToken();
        }
        UUID id = UUID.fromString(stored.substring(kind.length() + 1));

        if ("mfi".equals(kind)) {
            resetMfi(id, token, newPassword);
        } else {
            resetAdmin(id, token, newPassword, twoFactorCode);
        }
    }

    private void resetMfi(UUID id, String token, String newPassword) {
        if (newPassword.length() < 10) {
            throw weak("Le mot de passe doit avoir au moins 10 caractères");
        }
        Mfi mfi = mfiRepository.findById(id).orElseThrow(this::invalidToken);
        mfi.setPasswordHash(passwordEncoder.encode(newPassword));
        mfiRepository.save(mfi);

        redis.delete(tokenKey(token));
        redis.delete("login:fail:mfi:" + crypto.hash(mfi.getEmail()));
        refreshTokenService.revokeAllFor(mfi.getId());
        log.info("Password reset by email for lender {}", mfi.getId());
        emailService.send(mfi.getEmail(), "Votre mot de passe TontineCredit a été modifié",
                "Si vous n'êtes pas à l'origine de cette action, contactez le support immédiatement.");
    }

    private void resetAdmin(UUID id, String token, String newPassword, String code) {
        if (newPassword.length() < 12 || !newPassword.matches(".*[0-9].*")
                || !newPassword.matches(".*[^A-Za-z0-9].*")) {
            throw weak("Le mot de passe doit avoir au moins 12 caractères, un chiffre et un caractère spécial");
        }
        Admin admin = adminRepository.findById(id).filter(Admin::isActive).orElseThrow(this::invalidToken);

        // An admin with 2FA must also prove the phone: the mailbox alone is not enough
        if (twoFactorService.isEnabled() && admin.getTotpEnabledAt() != null) {
            String attemptsKey = "recover:email:attempts:" + crypto.hash(token);
            Long attempts = redis.opsForValue().increment(attemptsKey);
            if (attempts != null && attempts == 1L) {
                redis.expire(attemptsKey, TOKEN_TTL);
            }
            if (attempts != null && attempts > MAX_CODE_ATTEMPTS) {
                redis.delete(tokenKey(token));
                throw invalidToken();
            }
            twoFactorService.verifyCodeOnly(admin, code);
        }

        admin.setPasswordHash(passwordEncoder.encode(newPassword));
        admin.setMustChangePassword(false);
        adminRepository.save(admin);

        redis.delete(tokenKey(token));
        redis.delete("login:fail:admin:" + crypto.hash(admin.getEmail()));
        refreshTokenService.revokeAllFor(admin.getId());
        auditService.record(admin.getId(), "ADMIN_PASSWORD_RESET_BY_EMAIL", "ADMIN", admin.getId(), null);
        emailService.send(admin.getEmail(), "Votre mot de passe TontineCredit a été modifié",
                "Si vous n'êtes pas à l'origine de cette action, contactez le support immédiatement.");
    }

    private String tokenKey(String token) { return "recover:email:" + crypto.hash(token); }

    private ApiException invalidToken() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN",
                "Lien expiré ou invalide. Recommencez la récupération.");
    }

    private ApiException weak(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD", message);
    }
}
