package td.tontinecredit.api.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.Mfi;

public interface MfiRepository extends JpaRepository<Mfi, UUID> {

    Optional<Mfi> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByLicenseNumber(String licenseNumber);

    Page<Mfi> findByStatusOrderByCreatedAtAsc(String status, Pageable pageable);

    // Two admins deciding on the same request at once cannot both win
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Mfi m where m.id = :id")
    Optional<Mfi> findByIdForUpdate(@Param("id") UUID id);
}