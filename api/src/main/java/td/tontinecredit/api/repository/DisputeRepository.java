package td.tontinecredit.api.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.Dispute;

public interface DisputeRepository extends JpaRepository<Dispute, UUID> {

    Optional<Dispute> findByDistributionId(UUID distributionId);

    Page<Dispute> findByStatusOrderByOpenedAtAsc(String status, Pageable pageable);

    // The group a dispute belongs to, read without loading the dispute itself
    @Query("select c.groupId from Dispute x, PotDistribution d, Cycle c "
         + "where x.id = :id and d.id = x.distributionId and c.id = d.cycleId")
    Optional<UUID> findGroupIdById(@Param("id") UUID id);
}