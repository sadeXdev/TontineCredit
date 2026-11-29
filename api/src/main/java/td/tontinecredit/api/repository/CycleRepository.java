package td.tontinecredit.api.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.Cycle;
import java.util.Optional;

public interface CycleRepository extends JpaRepository<Cycle, UUID> {
    List<Cycle> findByGroupIdOrderByCycleNumberAsc(UUID groupId);
        
    Optional<Cycle> findByGroupIdAndCycleNumber(UUID groupId, int cycleNumber);
}