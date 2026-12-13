package td.tontinecredit.api.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.AnomalyFlag;

public interface AnomalyFlagRepository extends JpaRepository<AnomalyFlag, UUID> {

    boolean existsByKindAndSubjectIdAndStatus(String kind, UUID subjectId, String status);

    boolean existsByKindAndSubjectIdAndCreatedAtAfter(String kind, UUID subjectId, LocalDateTime since);

    Page<AnomalyFlag> findByStatusOrderByCreatedAtAsc(String status, Pageable pageable);

    Page<AnomalyFlag> findByStatusAndKindOrderByCreatedAtAsc(String status, String kind, Pageable pageable);

    // Two admins reviewing the same flag at once cannot both win
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from AnomalyFlag f where f.id = :id")
    Optional<AnomalyFlag> findByIdForUpdate(@Param("id") UUID id);
}