package td.tontinecredit.api.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import td.tontinecredit.api.entity.AdminAuditLog;
import td.tontinecredit.api.repository.AdminAuditLogRepository;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AdminAuditLogRepository repository;

    /** Writes one line in the audit log, in the same transaction as the action itself. */
    public void record(UUID adminId, String action, String targetType,
                       UUID targetId, String detail) {
        AdminAuditLog entry = new AdminAuditLog();
        entry.setAdminId(adminId);
        entry.setAction(action);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        entry.setDetail(detail);
        entry.setIpAddress(currentIp());
        repository.save(entry);
    }

    private String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getRemoteAddr();
        }
        return null;
    }
}