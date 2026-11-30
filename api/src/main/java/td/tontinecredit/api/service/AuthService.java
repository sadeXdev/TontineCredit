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

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_WINDOW = Duration.ofMinutes(15);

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
    // Admin login (email + password)
    // ---------------------------------------------------------------
    @Transactional
    public AuthTokens adminLogin(AdminLoginRequest req) {
        String email = req.email().trim().toLowerCase();
        String failKey = "login:fail:admin:" + crypto.hash(email);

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

        redis.delete(failKey);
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