package td.tontinecredit.api.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.TontineGroup;

public interface TontineGroupRepository extends JpaRepository<TontineGroup, UUID> {
    long countByCreatedByAndStatus(UUID createdBy, String status);
}