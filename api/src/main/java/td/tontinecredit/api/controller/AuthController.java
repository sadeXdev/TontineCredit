package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.LoginRequest;
import td.tontinecredit.api.dto.request.RefreshRequest;
import td.tontinecredit.api.dto.request.RegisterRequest;
import td.tontinecredit.api.dto.request.RequestOtpRequest;
import td.tontinecredit.api.dto.response.LoginResponse;
import td.tontinecredit.api.dto.response.MemberProfileResponse;
import td.tontinecredit.api.service.AuthService;
import td.tontinecredit.api.service.AuthTokens;
import td.tontinecredit.api.service.MemberService;
import td.tontinecredit.api.service.OtpService;
import td.tontinecredit.api.dto.request.AdminLoginRequest;
import jakarta.servlet.http.HttpServletRequest;
import td.tontinecredit.api.dto.request.MfiLoginRequest;
import td.tontinecredit.api.dto.request.RegisterMfiRequest;
import td.tontinecredit.api.service.MfiService;
import td.tontinecredit.api.dto.request.ChallengeRequest;
import td.tontinecredit.api.dto.request.TwoFactorCodeRequest;
import td.tontinecredit.api.dto.response.AdminLoginStepResponse;
import td.tontinecredit.api.dto.response.TwoFactorEnrolledResponse;
import td.tontinecredit.api.dto.response.TwoFactorSetupResponse;
import td.tontinecredit.api.dto.request.AdminPasswordChangeRequest;


@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final String REFRESH_COOKIE = "refresh_token";

    private final OtpService otpService;
    private final MemberService memberService;
    private final AuthService authService;
    private final MfiService mfiService;

    @Value("${app.cookie.secure}")
    private boolean cookieSecure;

    @Value("${app.jwt.refresh-token-days}")
    private long refreshDays;

    @PostMapping("/register/request-otp")
    public Map<String, String> requestOtp(@Valid @RequestBody RequestOtpRequest req) {
        otpService.sendRegistrationOtp(req.phoneNumber().trim());
        return Map.of("message",
                "Si ce numéro est valide, vous recevrez un code dans quelques instants.");
    }

    @PostMapping("/register")
    public ResponseEntity<MemberProfileResponse> register(@Valid @RequestBody RegisterRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(memberService.register(req));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest req,
            @RequestHeader(value = "X-Client-Type", required = false) String clientType) {
        return respond(authService.login(req), isMobile(clientType));
    }

    @PostMapping("/admin/login")
    public ResponseEntity<?> adminLogin(@Valid @RequestBody AdminLoginRequest req) {
        AuthService.AdminLoginOutcome o = authService.adminLogin(req);
        if (o.tokens() != null) {                       // only when 2FA is switched off in dev
            return respond(o.tokens(), false);
        }
        return ResponseEntity.ok(new AdminLoginStepResponse(o.status(), o.challengeId()));
    }

    @PostMapping("/admin/2fa/verify")
    public ResponseEntity<LoginResponse> adminVerify(@Valid @RequestBody TwoFactorCodeRequest req) {
        return respond(authService.adminVerify2fa(req.challengeId(), req.code()), false);
    }

    @PostMapping("/admin/2fa/setup")
    public TwoFactorSetupResponse adminSetup(@Valid @RequestBody ChallengeRequest req) {
        return authService.adminSetupStart(req.challengeId());
    }

    @PostMapping("/admin/2fa/setup/confirm")
    public ResponseEntity<TwoFactorEnrolledResponse> adminSetupConfirm(
            @Valid @RequestBody TwoFactorCodeRequest req) {
        AuthService.EnrollmentResult r = authService.adminSetupConfirm(req.challengeId(), req.code());
        ResponseEntity<LoginResponse> login = respond(r.tokens(), false);   // also sets the cookie
        return ResponseEntity.ok().headers(login.getHeaders())
                .body(new TwoFactorEnrolledResponse(login.getBody(), r.recoveryCodes()));
    }

    @PostMapping("/admin/password/change")
    public ResponseEntity<?> adminPasswordChange(@Valid @RequestBody AdminPasswordChangeRequest req) {
        AuthService.AdminLoginOutcome o = authService.adminChangeTemporaryPassword(req.challengeId(), req.newPassword());
        if (o.tokens() != null) {                       // only when 2FA is switched off in dev
            return respond(o.tokens(), false);
        }
        return ResponseEntity.ok(new AdminLoginStepResponse(o.status(), o.challengeId()));
    }

    @PostMapping("/mfi/register")
    public Map<String, String> mfiRegister(@Valid @RequestBody RegisterMfiRequest req,
                                           HttpServletRequest http) {
        mfiService.register(req, http.getRemoteAddr());
        // Same answer whether the institution is new or already known
        return Map.of("message", "Demande reçue. Elle sera examinée par l'administration.");
    }

    @PostMapping("/mfi/login")
    public ResponseEntity<LoginResponse> mfiLogin(@Valid @RequestBody MfiLoginRequest req) {
        // Lenders use the web portal only: refresh token travels in the cookie
        return respond(authService.mfiLogin(req), false);
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
            @RequestHeader(value = "X-Client-Type", required = false) String clientType,
            @CookieValue(name = REFRESH_COOKIE, required = false) String cookieToken,
            @RequestBody(required = false) RefreshRequest body) {
        boolean mobile = isMobile(clientType);
        String raw = mobile ? (body != null ? body.refreshToken() : null) : cookieToken;
        return respond(authService.refresh(raw), mobile);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = "X-Client-Type", required = false) String clientType,
            @CookieValue(name = REFRESH_COOKIE, required = false) String cookieToken,
            @RequestBody(required = false) RefreshRequest body) {
        boolean mobile = isMobile(clientType);
        authService.logout(mobile ? (body != null ? body.refreshToken() : null) : cookieToken);

        if (mobile) {
            return ResponseEntity.noContent().build();
        }
        // Web: tell the browser to delete the cookie
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, buildCookie("", Duration.ZERO).toString())
                .build();
    }

    private ResponseEntity<LoginResponse> respond(AuthTokens t, boolean mobile) {
        LoginResponse body = new LoginResponse(t.accessToken(), "Bearer",
                t.expiresInSeconds(), t.role(), mobile ? t.refreshToken() : null);

        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        if (!mobile) {
            response.header(HttpHeaders.SET_COOKIE,
                    buildCookie(t.refreshToken(), Duration.ofDays(refreshDays)).toString());
        }
        return response.body(body);
    }

    private ResponseCookie buildCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build();
    }

    private boolean isMobile(String clientType) {
        return "mobile".equalsIgnoreCase(clientType);
    }
}