package td.tontinecredit.api.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.CycleSwap;

public interface CycleSwapRepository extends JpaRepository<CycleSwap, UUID> {

    List<CycleSwap> findByGroupIdOrderByCreatedAtDesc(UUID groupId);

    @Query("select count(s) from CycleSwap s where s.status = 'pending' "
         + "and (s.cycleAId in :ids or s.cycleBId in :ids)")
    long countPendingInvolving(@Param("ids") Collection<UUID> ids);

    @Query("select s from CycleSwap s where s.status = 'pending' and "
         + "((s.memberAId = :memberId and s.memberAResponse = 'pending') "
         + "or (s.memberBId = :memberId and s.memberBResponse = 'pending')) "
         + "order by s.createdAt desc")
    List<CycleSwap> findAwaitingResponseFrom(@Param("memberId") UUID memberId);
}