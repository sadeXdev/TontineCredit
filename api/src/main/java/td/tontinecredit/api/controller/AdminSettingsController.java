package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.GroupVerificationToggleRequest;
import td.tontinecredit.api.service.AuditService;

@RestController
@RequestMapping("/api/v1/admin/settings")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class AdminSettingsController {

    private static final String KEY = "admin_group_verification_enabled";

    private final JdbcTemplate jdbc;
    private final AuditService auditService;

    @GetMapping("/group-verification")
    public Map<String, Object> get() {
        return Map.of("enabled", current());
    }

    @PutMapping("/group-verification")
    public Map<String, Object> set(Authentication authentication,
                                   @Valid @RequestBody GroupVerificationToggleRequest req) {
        UUID adminId = (UUID) authentication.getPrincipal();
        jdbc.update("insert into platform_settings (key, value, updated_by, updated_at) "
                  + "values (?, ?, ?, now()) "
                  + "on conflict (key) do update set value = excluded.value, "
                  + "updated_by = excluded.updated_by, updated_at = now()",
                KEY, String.valueOf(req.enabled()), adminId);
        auditService.record(adminId, "TOGGLED_GROUP_VERIFICATION", "SETTING", null,
                "admin_group_verification_enabled = " + req.enabled());
        return Map.of("enabled", req.enabled());
    }

    private boolean current() {
        return jdbc.queryForList("select value from platform_settings where key = ?", String.class, KEY)
                .stream().findFirst().map("true"::equals).orElse(false);
    }
}
