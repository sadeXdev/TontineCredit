package td.tontinecredit.api.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import td.tontinecredit.api.entity.ScoreReport;

public interface ScoreReportRepository extends JpaRepository<ScoreReport, UUID> {

    Optional<ScoreReport> findByTokenHash(String tokenHash);

    Optional<ScoreReport> findByIdAndMemberId(UUID id, UUID memberId);

    List<ScoreReport> findByMemberIdOrderByIssuedAtDesc(UUID memberId);

    long countByMemberIdAndRevokedAtIsNullAndExpiresAtAfter(UUID memberId, LocalDateTime now);

    @Modifying
    @Query("update ScoreReport r set r.viewCount = r.viewCount + 1, r.lastViewedAt = :now "
         + "where r.id = :id")
    int recordView(@Param("id") UUID id, @Param("now") LocalDateTime now);
}