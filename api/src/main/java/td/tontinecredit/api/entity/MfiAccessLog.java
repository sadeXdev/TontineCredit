package td.tontinecredit.api.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "mfi_access_log")
@Getter
@Setter
@NoArgsConstructor
public class MfiAccessLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "mfi_id", nullable = false)
    private UUID mfiId;

    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    @Column(name = "access_path", nullable = false)
    private String accessPath;               // "consent" or "code"

    @Column(nullable = false)
    private String purpose;

    @Column(name = "loan_reference", nullable = false)
    private String loanReference;

    @Column(name = "score_visible", nullable = false)
    private boolean scoreVisible;

    @Column(name = "score_shown")
    private Integer scoreShown;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}