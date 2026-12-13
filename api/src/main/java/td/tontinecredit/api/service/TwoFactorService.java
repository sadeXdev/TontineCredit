package td.tontinecredit.api.service;

import jakarta.annotation.PostConstruct;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.TwoFactorSetupResponse;
import td.tontinecredit.api.entity.Admin;
import td.tontinecredit.api.entity.AdminRecoveryCode;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.AdminRecoveryCodeRepository;
import td.tontinecredit.api.repository.AdminRepository;
import td.tontinecredit.api.security.Totp;
import td.tontinecredit.api.util.FieldCryptoService;

@Slf4j
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);
    private static final int MAX_CHALLENGE_ATTEMPTS = 5;
    private static final int RECOVERY_CODE_COUNT = 8;
    private static final String ISSUER = "TontineCredit";
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // no 0/O/1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AdminRepository adminRepository;
    private final AdminRecoveryCodeRepository recoveryRepository;
    private final FieldCryptoService crypto;
    private final StringRedisTemplate redis;
    private final AuditService auditService;
    private final RefreshTokenService refreshTokenService;

    @Value("${app.admin-2fa-enabled:true}")
    private boolean enabled;

    public record Challenge(String id, String status) {}

    @PostConstruct
    void warnIfDisabled() {
        if (!enabled) {
            log.warn("##### ADMIN TWO-FACTOR AUTHENTICATION IS DISABLED (app.admin-2fa-enabled=false). "
                    + "Never run like this in production. #####");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    // ---------------------------------------------------------------
    // Step 1 done (password is right): open a challenge
    // ---------------------------------------------------------------
    public Challenge openChallenge(Admin admin) {
        boolean enrolled = admin.getTotpEnabledAt() != null;
        String id = UUID.randomUUID().toString();
        String key = key(id);
        redis.opsForHash().putAll(key, Map.of(
                "adminId", admin.getId().toString(),
                "mode", enrolled ? "verify" : "setup"));
        redis.expire(key, CHALLENGE_TTL);
        return new Challenge(id, enrolled ? "2fa_required" : "2fa_setup_required");
    }

    public UUID adminOf(String challengeId) {
        Object adminId = redis.opsForHash().entries(key(challengeId)).get("adminId");
        if (adminId == null) {
            throw invalidChallenge();
        }
        return UUID.fromString((String) adminId);
    }

    // ---------------------------------------------------------------
    // Already enrolled: the 6-digit code, or a recovery code
    // ---------------------------------------------------------------
    @Transactional
    public void verifyLogin(String challengeId, Admin admin, String code) {
        load(challengeId, admin.getId(), "verify");
        bumpAttempts(challengeId);

        String submitted = code.trim();
        if (submitted.matches("^[0-9]{6}$")) {
            long step = Totp.verify(crypto.decrypt(admin.getTotpSecret()), submitted,
                    System.currentTimeMillis(), admin.getTotpLastStep());
            if (step < 0) {
                throw invalidCode();
            }
            admin.setTotpLastStep(step);
            adminRepository.save(admin);
        } else {
            if (!consumeRecoveryCode(admin, submitted)) {
                throw invalidCode();
            }
            auditService.record(admin.getId(), "ADMIN_2FA_RECOVERY_USED", "ADMIN", admin.getId(),
                    "Code de secours utilisé");
        }
        redis.delete(key(challengeId));
    }

    // ---------------------------------------------------------------
    // First login: show the secret, then confirm with a first code
    // ---------------------------------------------------------------
    public TwoFactorSetupResponse startSetup(String challengeId, Admin admin) {
        load(challengeId, admin.getId(), "setup");
        String secret = Totp.newSecret();
        redis.opsForHash().put(key(challengeId), "pendingSecret", crypto.encrypt(secret));
        return new TwoFactorSetupResponse(secret, Totp.otpauthUri(ISSUER, admin.getEmail(), secret));
    }

    /** Returns the recovery codes. They are shown once and never stored in clear. */
    @Transactional
    public List<String> confirmSetup(String challengeId, Admin admin, String code) {
        Map<Object, Object> c = load(challengeId, admin.getId(), "setup");
        bumpAttempts(challengeId);

        Object pending = c.get("pendingSecret");
        if (pending == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SETUP_NOT_STARTED",
                    "Démarrez d'abord la configuration.");
        }
        String secret = crypto.decrypt((String) pending);
        long step = Totp.verify(secret, code.trim(), System.currentTimeMillis(), 0);
        if (step < 0) {
            throw invalidCode();
        }

        admin.setTotpSecret(crypto.encrypt(secret));
        admin.setTotpEnabledAt(LocalDateTime.now());
        admin.setTotpLastStep(step);
        adminRepository.save(admin);

        List<String> codes = generateRecoveryCodes(admin.getId());
        auditService.record(admin.getId(), "ADMIN_2FA_ENROLLED", "ADMIN", admin.getId(), null);
        redis.delete(key(challengeId));
        return codes;
    }

    // ---------------------------------------------------------------
    // A Super Admin resets someone else's 2FA (lost phone)
    // ---------------------------------------------------------------
    @Transactional
    public void resetFor(UUID superAdminId, UUID targetId) {
        if (superAdminId.equals(targetId)) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_RESET_SELF",
                    "Un autre Super Admin doit réinitialiser votre double authentification.");
        }
        Admin target = adminRepository.findById(targetId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ADMIN_NOT_FOUND",
                        "Administrateur introuvable"));
        target.setTotpSecret(null);
        target.setTotpEnabledAt(null);
        target.setTotpLastStep(0);
        adminRepository.save(target);
        recoveryRepository.deleteByAdminId(targetId);
        refreshTokenService.revokeAllFor(targetId);              // old sessions end with the 2FA reset
        auditService.record(superAdminId, "ADMIN_2FA_RESET", "ADMIN", targetId, target.getEmail());
    }

    /** Checks an authenticator code or a recovery code outside the login flow (password reset). */
    @Transactional
    public void verifyCodeOnly(Admin admin, String code) {
        if (code == null || code.isBlank()) {
            throw invalidCode();
        }
        String submitted = code.trim();
        if (submitted.matches("^[0-9]{6}$")) {
            long step = Totp.verify(crypto.decrypt(admin.getTotpSecret()), submitted,
                    System.currentTimeMillis(), admin.getTotpLastStep());
            if (step < 0) {
                throw invalidCode();
            }
            admin.setTotpLastStep(step);
            adminRepository.save(admin);
        } else {
            if (!consumeRecoveryCode(admin, submitted)) {
                throw invalidCode();
            }
            auditService.record(admin.getId(), "ADMIN_2FA_RECOVERY_USED", "ADMIN", admin.getId(),
                    "Code de secours utilisé pour une réinitialisation");
        }
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private List<String> generateRecoveryCodes(UUID adminId) {
        recoveryRepository.deleteByAdminId(adminId);
        List<String> shown = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            StringBuilder raw = new StringBuilder();
            for (int j = 0; j < 10; j++) {
                raw.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            AdminRecoveryCode r = new AdminRecoveryCode();
            r.setAdminId(adminId);
            r.setCodeHash(crypto.hash(raw.toString()));
            recoveryRepository.save(r);
            shown.add(raw.substring(0, 5) + "-" + raw.substring(5));
        }
        return shown;
    }

    private boolean consumeRecoveryCode(Admin admin, String submitted) {
        String normalized = submitted.toUpperCase().replace("-", "").replace(" ", "");
        if (normalized.length() != 10) {
            return false;
        }
        return recoveryRepository.markUsed(admin.getId(), crypto.hash(normalized), LocalDateTime.now()) > 0;
    }

    private Map<Object, Object> load(String challengeId, UUID adminId, String mode) {
        Map<Object, Object> c = redis.opsForHash().entries(key(challengeId));
        if (c.isEmpty() || !adminId.toString().equals(c.get("adminId")) || !mode.equals(c.get("mode"))) {
            throw invalidChallenge();
        }
        return c;
    }

    private void bumpAttempts(String challengeId) {
        Long n = redis.opsForHash().increment(key(challengeId), "attempts", 1);
        if (n != null && n > MAX_CHALLENGE_ATTEMPTS) {
            redis.delete(key(challengeId));
            throw invalidChallenge();
        }
    }

    private String key(String challengeId) {
        return "admin2fa:challenge:" + challengeId;
    }

    private ApiException invalidChallenge() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHALLENGE",
                "Session de connexion expirée. Reconnectez-vous.");
    }

    private ApiException invalidCode() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CODE", "Code incorrect.");
    }
}