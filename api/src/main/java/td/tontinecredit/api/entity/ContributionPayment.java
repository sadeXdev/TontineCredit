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
@Table(name = "contribution_payment")
@Getter
@Setter
@NoArgsConstructor
public class ContributionPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "contribution_id", nullable = false)
    private UUID contributionId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(name = "paid_date", nullable = false)
    private LocalDate paidDate;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt = LocalDateTime.now();

    @Column(name = "member_confirmed", nullable = false)
    private boolean memberConfirmed = false;

    @Column(name = "member_confirmed_at")
    private LocalDateTime memberConfirmedAt;

    @Column(nullable = false)
    private boolean voided = false;

    @Column(name = "voided_at")
    private LocalDateTime voidedAt;
}