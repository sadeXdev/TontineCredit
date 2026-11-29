package td.tontinecredit.api.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "cycle_swap")
@Getter
@Setter
@NoArgsConstructor
public class CycleSwap {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "cycle_a_id", nullable = false)
    private UUID cycleAId;

    @Column(name = "cycle_b_id", nullable = false)
    private UUID cycleBId;

    @Column(name = "member_a_id", nullable = false)
    private UUID memberAId;

    @Column(name = "member_b_id", nullable = false)
    private UUID memberBId;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(nullable = false)
    private String reason;

    @Column(name = "member_a_response", nullable = false)
    private String memberAResponse = "pending";

    @Column(name = "member_b_response", nullable = false)
    private String memberBResponse = "pending";

    @Column(nullable = false)
    private String status = "pending";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;
}