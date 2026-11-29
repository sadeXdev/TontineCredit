package td.tontinecredit.api.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.PotDistribution;

public interface PotDistributionRepository extends JpaRepository<PotDistribution, UUID> {

    // The current payout of a cycle (voided attempts are ignored)
    Optional<PotDistribution> findByCycleIdAndStatusNot(UUID cycleId, String status);

    List<PotDistribution> findByRecipientIdAndStatus(UUID recipientId, String status);

    // Payouts where I am an eligible witness and have not answered yet
    @Query("select d from PotDistribution d, Cycle c, GroupMembership gm "
         + "where d.cycleId = c.id and gm.groupId = c.groupId and gm.memberId = :memberId "
         + "and gm.status = 'accepted' and d.status = 'awaiting_quorum' "
         + "and d.recipientId <> :memberId and d.recordedBy <> :memberId "
         + "and not exists (select 1 from DistributionConfirmation x "
         + "                where x.distributionId = d.id and x.memberId = :memberId)")
    List<PotDistribution> findWitnessTasks(@Param("memberId") UUID memberId);

    // Payouts whose 48-hour quorum deadline has passed
    @Query("select d.id from PotDistribution d "
         + "where d.status = 'awaiting_quorum' and d.quorumDeadline < :now")
    List<UUID> findStalledIds(@Param("now") LocalDateTime now);

    @Query("select c.groupId from PotDistribution d, Cycle c where d.id = :id and c.id = d.cycleId")
    Optional<UUID> findGroupIdById(@Param("id") UUID id);
}