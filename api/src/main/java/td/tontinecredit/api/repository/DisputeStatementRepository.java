package td.tontinecredit.api.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.DisputeStatement;

public interface DisputeStatementRepository extends JpaRepository<DisputeStatement, UUID> {
    List<DisputeStatement> findByDisputeIdOrderBySubmittedAtAsc(UUID disputeId);
    boolean existsByDisputeIdAndMemberId(UUID disputeId, UUID memberId);
}