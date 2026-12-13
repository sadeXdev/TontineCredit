package td.tontinecredit.api.repository;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.MfiAccessLog;

public interface MfiAccessLogRepository extends JpaRepository<MfiAccessLog, UUID> {
    Page<MfiAccessLog> findByMemberIdOrderByCreatedAtDesc(UUID memberId, Pageable pageable);
}