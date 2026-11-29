package td.tontinecredit.api.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.Contribution;

public interface ContributionRepository extends JpaRepository<Contribution, UUID> {

    List<Contribution> findByCycleId(UUID cycleId);

    List<Contribution> findByMemberId(UUID memberId);

    // Locks the row so two requests cannot change the same contribution at once
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Contribution c where c.cycleId = :cycleId and c.memberId = :memberId")
    Optional<Contribution> findForUpdate(@Param("cycleId") UUID cycleId,
                                         @Param("memberId") UUID memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Contribution c where c.id = :id")
    Optional<Contribution> lockById(@Param("id") UUID id);
}