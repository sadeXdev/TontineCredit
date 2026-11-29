package td.tontinecredit.api.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.ScorePenalty;

public interface ScorePenaltyRepository extends JpaRepository<ScorePenalty, UUID> {
    List<ScorePenalty> findByMemberId(UUID memberId);
}