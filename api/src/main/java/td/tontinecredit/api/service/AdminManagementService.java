package td.tontinecredit.api.service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.CreateAdminRequest;
import td.tontinecredit.api.dto.response.AdminSummaryResponse;
import td.tontinecredit.api.dto.response.CreatedAdminResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.entity.Admin;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.AdminRepository;

@Service
@RequiredArgsConstructor
public class AdminManagementService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ";   // no look-alikes
    private static final String DIGITS = "23456789";
    private static final String SPECIALS = "#$%&*+-=?@";

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final RefreshTokenService refreshTokenService;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public CreatedAdminResponse create(UUID actorId, CreateAdminRequest req) {
        String email = req.email().trim().toLowerCase();
        if (adminRepository.findByEmail(email).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "Cet email est déjà utilisé");
        }
        String temporary = temporaryPassword();

        Admin a = new Admin();
        a.setFullName(req.fullName().trim());
        a.setEmail(email);
        a.setPhoneNumber((req.phoneNumber() == null || req.phoneNumber().isBlank()) ? null : req.phoneNumber().trim());
        a.setScope((req.scope() == null || req.scope().isBlank()) ? null : req.scope().trim());
        a.setPasswordHash(passwordEncoder.encode(temporary));
        a.setRole("admin");                          // Super Admins are never created through the API
        a.setCreatedBy(actorId);
        a.setMustChangePassword(true);
        adminRepository.save(a);

        auditService.record(actorId, "CREATED_ADMIN", "ADMIN", a.getId(), "Admin créé : " + email);
        return new CreatedAdminResponse(toSummary(a), temporary);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminSummaryResponse> list(int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Admin> result = adminRepository.findAllByOrderByCreatedAtAsc(PageRequest.of(safePage - 1, safeSize));
        return new PagedResponse<>(result.getContent().stream().map(this::toSummary).toList(),
                safePage, safeSize, result.getTotalPages(), result.getTotalElements());
    }

    @Transactional
    public AdminSummaryResponse setActive(UUID actorId, UUID adminId, boolean active) {
        Admin a = adminRepository.findById(adminId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ADMIN_NOT_FOUND", "Administrateur introuvable"));
        if (a.getId().equals(actorId)) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CHANGE_SELF", "Vous ne pouvez pas modifier votre propre compte");
        }
        if ("super_admin".equals(a.getRole())) {
            throw new ApiException(HttpStatus.CONFLICT, "SUPER_ADMIN_PROTECTED",
                    "Un Super Admin ne peut pas être désactivé par l'API");
        }
        if (a.isActive() != active) {
            a.setActive(active);
            adminRepository.save(a);
            auditService.record(actorId, active ? "REACTIVATED_ADMIN" : "DEACTIVATED_ADMIN",
                    "ADMIN", a.getId(), a.getEmail());
            if (!active) {
                refreshTokenService.revokeAllFor(a.getId());      // a deactivated admin is logged out everywhere
            }
        }
        return toSummary(a);
    }

    private AdminSummaryResponse toSummary(Admin a) {
        return new AdminSummaryResponse(a.getId(), a.getFullName(), a.getEmail(), a.getRole(), a.getScope(),
                a.isActive(), a.isMustChangePassword(), a.getCreatedAt(), a.getLastLoginAt());
    }

    /** 10 letters, 2 digits, 2 symbols, shuffled: always passes the password rules. */
    private String temporaryPassword() {
        List<Character> chars = new ArrayList<>();
        for (int i = 0; i < 10; i++) chars.add(LETTERS.charAt(random.nextInt(LETTERS.length())));
        for (int i = 0; i < 2; i++) chars.add(DIGITS.charAt(random.nextInt(DIGITS.length())));
        for (int i = 0; i < 2; i++) chars.add(SPECIALS.charAt(random.nextInt(SPECIALS.length())));
        Collections.shuffle(chars, random);
        StringBuilder b = new StringBuilder();
        chars.forEach(b::append);
        return b.toString();
    }
}