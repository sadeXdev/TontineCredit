package td.tontinecredit.api.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.TontineGroup;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface TontineGroupRepository extends JpaRepository<TontineGroup, UUID> {

    long countByCreatedByAndStatus(UUID createdBy, String status);

    // Loads the group and locks its row until the transaction ends
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from TontineGroup g where g.id = :id")
    Optional<TontineGroup> findByIdForUpdate(@Param("id") UUID id);

    Page<TontineGroup> findByStatusAndVouchingTypeIsNullOrderByCreatedAtAsc(
        String status, Pageable pageable);
}