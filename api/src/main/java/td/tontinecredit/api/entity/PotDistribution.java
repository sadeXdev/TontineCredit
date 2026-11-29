package td.tontinecredit.api.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "pot_distribution")
@Getter
@Setter
@NoArgsConstructor
public class PotDistribution {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "cycle_id", nullable = false)
    private UUID cycleId;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(name = "expected_amount", nullable = false)
    private BigDecimal expectedAmount;

    @Column(name = "confirmed_collected", nullable = false)
    private BigDecimal confirmedCollected;

    @Column(name = "distribution_date", nullable = false)
    private LocalDate distributionDate;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt = LocalDateTime.now();

    @Column(nullable = false)
    private String status = "awaiting_recipient";

    @Column(name = "recipient_confirmed", nullable = false)
    private boolean recipientConfirmed = false;

    @Column(name = "recipient_confirmed_at")
    private LocalDateTime recipientConfirmedAt;

    @Column(name = "recipient_comment")
    private String recipientComment;

    @Column(name = "quorum_required", nullable = false)
    private int quorumRequired;

    @Column(name = "quorum_eligible", nullable = false)
    private int quorumEligible;

    @Column(name = "quorum_deadline")
    private LocalDateTime quorumDeadline;

    @Column(name = "quorum_reached", nullable = false)
    private boolean quorumReached = false;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;
}