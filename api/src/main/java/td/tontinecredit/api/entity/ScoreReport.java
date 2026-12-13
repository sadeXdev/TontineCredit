package td.tontinecredit.api.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "score_report")
@Getter
@Setter
@NoArgsConstructor
public class ScoreReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    @Column(name = "token_hash", nullable = false)
    private String tokenHash;

    @Column(name = "snapshot_score", nullable = false)
    private int snapshotScore;

    @Column(name = "snapshot_band", nullable = false)
    private String snapshotBand;

    @Column(name = "snapshot_confidence", nullable = false)
    private String snapshotConfidence;

    @Column(name = "snapshot_cycles", nullable = false)
    private int snapshotCycles;

    @Column(name = "issued_at", nullable = false)
    private LocalDateTime issuedAt = LocalDateTime.now();

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "view_count", nullable = false)
    private int viewCount = 0;

    @Column(name = "last_viewed_at")
    private LocalDateTime lastViewedAt;
}