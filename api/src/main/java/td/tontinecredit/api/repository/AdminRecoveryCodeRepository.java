package td.tontinecredit.api.repository;

import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.AdminRecoveryCode;

public interface AdminRecoveryCodeRepository extends JpaRepository<AdminRecoveryCode, UUID> {

    void deleteByAdminId(UUID adminId);

    // Atomic: two requests with the same code cannot both succeed
    @Modifying
    @Query("update AdminRecoveryCode c set c.usedAt = :now "
         + "where c.adminId = :adminId and c.codeHash = :hash and c.usedAt is null")
    int markUsed(@Param("adminId") UUID adminId, @Param("hash") String hash,
                 @Param("now") LocalDateTime now);
}