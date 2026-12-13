package td.tontinecredit.api.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.AdminLoginRequest;
import td.tontinecredit.api.dto.request.LoginRequest;
import td.tontinecredit.api.entity.Admin;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.AdminRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.security.JwtService;
import td.tontinecredit.api.util.FieldCryptoService;
import td.tontinecredit.api.dto.request.MfiLoginRequest;
import td.tontinecredit.api.entity.Mfi;
import td.tontinecredit.api.repository.MfiRepository;
import java.util.List;
import td.tontinecredit.api.dto.response.TwoFactorSetupResponse;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_WINDOW = Duration.ofMinutes(15);
    private static final String PW_CHANGE_PREFIX = "admin:pwchange:";

    private final MemberRepository memberRepository;
    private final AdminRepository adminRepository;
    private final FieldCryptoService crypto;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final StringRedisTemplate redis;
    private final SmsService sms;
    private final AuditService auditService;
    private final MfiRepository mfiRepository;

    private String dummyHash;

    private final TwoFactorService twoFactorService;

    // ---------------------------------------------------------------
    // Member login (phone + password)
    // ---------------------------------------------------------------
    public AuthTokens login(LoginRequest req) {
        String phone = req.phoneNumber().trim();
        String phoneHash = crypto.hash(phone);
        String failKey = "login:fail:" + phoneHash;

        checkNotLocked(failKey);

        Member member = memberRepository.findByPhoneHash(phoneHash).orElse(null);
        String hashToCheck = (member != null) ? member.getPasswordHash() : getDummyHash();
        boolean passwordOk = passwordEncoder.matches(req.password(), hashToCheck);

        if (member == null || !passwordOk) {
            Long count = registerFailure(failKey);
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

    // ---------------------------------------------------------------
    // Admin login, step 1: email + password. Gives a challenge, not a token.
    // ---------------------------------------------------------------
    public record AdminLoginOutcome(AuthTokens tokens, String status, String challengeId) {}

    public record EnrollmentResult(AuthTokens tokens, List<String> recoveryCodes) {}

    @Transactional
    public AdminLoginOutcome adminLogin(AdminLoginRequest req) {
        String email = req.email().trim().toLowerCase();
        String failKey = adminFailKey(email);

        checkNotLocked(failKey);

        Admin admin = adminRepository.findByEmail(email).orElse(null);
        String hashToCheck = (admin != null) ? admin.getPasswordHash() : getDummyHash();
        boolean passwordOk = passwordEncoder.matches(req.password(), hashToCheck);

        // Unknown email, wrong password and deactivated account all look identical
        if (admin == null || !passwordOk || !admin.isActive()) {
            registerFailure(failKey);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Email ou mot de passe incorrect");
        }

        // A new admin must replace the temporary password before anything else
        if (admin.isMustChangePassword()) {
            String token = UUID.randomUUID().toString();
            redis.opsForValue().set(PW_CHANGE_PREFIX + token, admin.getId().toString(), Duration.ofMinutes(10));
            return new AdminLoginOutcome(null, "password_change_required", token);
        }

        if (!twoFactorService.isEnabled()) {
            redis.delete(failKey);
            return new AdminLoginOutcome(finishAdminLogin(admin), null, null);
        }

        // The failure counter stays until the second step succeeds, so wrong codes count too
        TwoFactorService.Challenge c = twoFactorService.openChallenge(admin);
        return new AdminLoginOutcome(null, c.status(), c.id());
    }

    // ---------------------------------------------------------------
    // Admin login, when the password is only a temporary one
    // ---------------------------------------------------------------
    @Transactional
    public AdminLoginOutcome adminChangeTemporaryPassword(String token, String newPassword) {
        String adminId = redis.opsForValue().get(PW_CHANGE_PREFIX + token);
        if (adminId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHALLENGE",
                    "Session expirée. Reconnectez-vous.");
        }
        Admin admin = adminRepository.findById(UUID.fromString(adminId))
                .filter(Admin::isActive)
                .filter(Admin::isMustChangePassword)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHALLENGE",
                        "Session expirée. Reconnectez-vous."));

        if (newPassword.length() < 12 || !newPassword.matches(".*[0-9].*")
                || !newPassword.matches(".*[^A-Za-z0-9].*")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD",
                    "Le mot de passe doit avoir au moins 12 caractères, un chiffre et un caractère spécial");
        }
        if (passwordEncoder.matches(newPassword, admin.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SAME_PASSWORD",
                    "Choisissez un mot de passe différent du mot de passe temporaire");
        }

        admin.setPasswordHash(passwordEncoder.encode(newPassword));
        admin.setMustChangePassword(false);
        adminRepository.save(admin);
        redis.delete(PW_CHANGE_PREFIX + token);                  // single use
        redis.delete(adminFailKey(admin.getEmail()));
        auditService.record(admin.getId(), "ADMIN_PASSWORD_CHANGED", "ADMIN", admin.getId(),
                "Mot de passe temporaire remplacé");

        // The login continues exactly as if the password had just been entered
        if (!twoFactorService.isEnabled()) {
            return new AdminLoginOutcome(finishAdminLogin(admin), null, null);
        }
        TwoFactorService.Challenge c = twoFactorService.openChallenge(admin);
        return new AdminLoginOutcome(null, c.status(), c.id());
    }

    // ---------------------------------------------------------------
    // Admin login, step 2 (already enrolled): the code from the app, or a recovery code
    // ---------------------------------------------------------------
    @Transactional
    public AuthTokens adminVerify2fa(String challengeId, String code) {
        Admin admin = adminOfChallenge(challengeId);
        String failKey = adminFailKey(admin.getEmail());
        checkNotLocked(failKey);
        try {
            twoFactorService.verifyLogin(challengeId, admin, code);
        } catch (ApiException e) {
            registerFailure(failKey);
            throw e;
        }
        redis.delete(failKey);
        return finishAdminLogin(admin);
    }

    // ---------------------------------------------------------------
    // Admin login, first time: show the secret, then confirm with a first code
    // ---------------------------------------------------------------
    public TwoFactorSetupResponse adminSetupStart(String challengeId) {
        Admin admin = adminOfChallenge(challengeId);
        checkNotLocked(adminFailKey(admin.getEmail()));
        return twoFactorService.startSetup(challengeId, admin);
    }

    @Transactional
    public EnrollmentResult adminSetupConfirm(String challengeId, String code) {
        Admin admin = adminOfChallenge(challengeId);
        String failKey = adminFailKey(admin.getEmail());
        checkNotLocked(failKey);
        List<String> recoveryCodes;
        try {
            recoveryCodes = twoFactorService.confirmSetup(challengeId, admin, code);
        } catch (ApiException e) {
            registerFailure(failKey);
            throw e;
        }
        redis.delete(failKey);
        return new EnrollmentResult(finishAdminLogin(admin), recoveryCodes);
    }

    private Admin adminOfChallenge(String challengeId) {
        UUID adminId = twoFactorService.adminOf(challengeId);
        return adminRepository.findById(adminId)
                .filter(Admin::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CHALLENGE",
                        "Session de connexion expirée. Reconnectez-vous."));
    }

    private String adminFailKey(String email) {
        return "login:fail:admin:" + crypto.hash(email.trim().toLowerCase());
    }

    /** The login is complete only here: record it and hand out the tokens. */
    private AuthTokens finishAdminLogin(Admin admin) {
        admin.setLastLoginAt(LocalDateTime.now());
        adminRepository.save(admin);
        auditService.record(admin.getId(), "ADMIN_LOGIN", "ADMIN", admin.getId(), null);
        return issueTokens(admin.getId(), toTokenRole(admin.getRole()));
    }

    // ---------------------------------------------------------------
    // Lender (MFI) login: email + password, only once approved by an admin
    // ---------------------------------------------------------------
    @Transactional
    public AuthTokens mfiLogin(MfiLoginRequest req) {
        String email = req.email().trim().toLowerCase();
        String failKey = "login:fail:mfi:" + crypto.hash(email);

        checkNotLocked(failKey);

        Mfi mfi = mfiRepository.findByEmail(email).orElse(null);
        String hashToCheck = (mfi != null) ? mfi.getPasswordHash() : getDummyHash();
        boolean passwordOk = passwordEncoder.matches(req.password(), hashToCheck);

        if (mfi == null || !passwordOk) {
            registerFailure(failKey);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Email ou mot de passe incorrect");
        }
        redis.delete(failKey);

        // The password is right, so telling the status leaks nothing
        if (!"approved".equals(mfi.getStatus())) {
            String message = switch (mfi.getStatus()) {
                case "pending" -> "Votre demande est en cours d'examen par l'administration.";
                case "suspended" -> "Ce compte est suspendu.";
                default -> "Votre demande n'a pas été acceptée.";
            };
            throw new ApiException(HttpStatus.FORBIDDEN, "MFI_NOT_APPROVED", message);
        }

        mfi.setLastLoginAt(LocalDateTime.now());
        mfiRepository.save(mfi);
        return issueTokens(mfi.getId(), "LENDER");
    }

    // ---------------------------------------------------------------
    // Refresh and logout (shared by members and admins)
    // ---------------------------------------------------------------
    public AuthTokens refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw invalidRefresh();
        }
        RefreshTokenService.Session session = refreshTokenService.consume(rawRefreshToken);

        // A deactivated admin cannot renew a session
        if (isAdminRole(session.role())) {
            Admin admin = adminRepository.findById(session.userId()).orElse(null);
            if (admin == null || !admin.isActive()) {
                throw invalidRefresh();
            }
        }

        // A suspended lender cannot renew a session
        if ("LENDER".equals(session.role())) {
            Mfi mfi = mfiRepository.findById(session.userId()).orElse(null);
            if (mfi == null || !"approved".equals(mfi.getStatus())) {
                throw invalidRefresh();
            }
        }
        return issueTokens(session.userId(), session.role());
    }

    public void logout(String rawRefreshToken) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokenService.revoke(rawRefreshToken);
        }
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private void checkNotLocked(String failKey) {
        String failures = redis.opsForValue().get(failKey);
        if (failures != null && Integer.parseInt(failures) >= MAX_FAILED_ATTEMPTS) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_TEMPORARILY_LOCKED",
                    "Trop de tentatives. Réessayez dans 15 minutes.");
        }
    }

    private Long registerFailure(String failKey) {
        Long count = redis.opsForValue().increment(failKey);
        if (count != null && count == 1L) {
            redis.expire(failKey, LOCK_WINDOW);
        }
        return count;
    }

    private AuthTokens issueTokens(UUID userId, String role) {
        String access = jwtService.createAccessToken(userId, role);
        String refresh = refreshTokenService.create(userId, role);
        return new AuthTokens(access, refresh, jwtService.getAccessTokenSeconds(), role);
    }

    private String toTokenRole(String dbRole) {
        return "super_admin".equals(dbRole) ? "SUPER_ADMIN" : "ADMIN";
    }

    private boolean isAdminRole(String role) {
        return "ADMIN".equals(role) || "SUPER_ADMIN".equals(role);
    }

    private ApiException invalidRefresh() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN",
                "Session expirée. Veuillez vous reconnecter.");
    }

    private String getDummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("dummy-password-for-timing");
        }
        return dummyHash;
    }
}