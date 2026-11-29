package td.tontinecredit.api.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.DistributionConfirmation;

public interface DistributionConfirmationRepository
        extends JpaRepository<DistributionConfirmation, UUID> {

    List<DistributionConfirmation> findByDistributionId(UUID distributionId);

    boolean existsByDistributionIdAndMemberId(UUID distributionId, UUID memberId);

    long countByDistributionIdAndResponse(UUID distributionId, String response);
}