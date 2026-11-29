package td.tontinecredit.api.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.ContributionPayment;

public interface ContributionPaymentRepository extends JpaRepository<ContributionPayment, UUID> {

    List<ContributionPayment> findByContributionId(UUID contributionId);

    List<ContributionPayment> findByContributionIdIn(Collection<UUID> contributionIds);

    List<ContributionPayment> findByContributionIdInAndMemberConfirmedFalseAndVoidedFalse(
            Collection<UUID> contributionIds);

    // Reads only the id of the parent contribution, without loading the payment itself
    @Query("select p.contributionId from ContributionPayment p where p.id = :id")
    Optional<UUID> findContributionIdById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ContributionPayment p where p.id = :id")
    Optional<ContributionPayment> lockById(@Param("id") UUID id);
}