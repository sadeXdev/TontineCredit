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
@Table(name = "cycle")
@Getter
@Setter
@NoArgsConstructor
public class Cycle {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "round_number", nullable = false)
    private int roundNumber = 1;

    @Column(name = "cycle_number", nullable = false)
    private int cycleNumber;

    @Column(name = "beneficiary_id", nullable = false)
    private UUID beneficiaryId;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "pot_amount", nullable = false)
    private BigDecimal potAmount;

    @Column(nullable = false)
    private String status = "upcoming";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}