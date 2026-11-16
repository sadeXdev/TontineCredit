package td.tontinecredit.api.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "tontine_group")
@Getter
@Setter
@NoArgsConstructor
public class TontineGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "manager_id", nullable = false)
    private UUID managerId;

    @Column(name = "treasurer_id")
    private UUID treasurerId;

    @Column(name = "secretary_id")
    private UUID secretaryId;

    @Column(name = "contribution_amount", nullable = false)
    private BigDecimal contributionAmount;

    @Column(nullable = false)
    private String frequency;

    @Column(name = "max_members", nullable = false)
    private int maxMembers;

    @Column(name = "whatsapp_link")
    private String whatsappLink;

    @Column(name = "vouching_type")
    private String vouchingType;

    @Column(name = "voucher_id")
    private UUID voucherId;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    @Column(name = "compliance_rate", nullable = false)
    private BigDecimal complianceRate = BigDecimal.ZERO;

    @Column(nullable = false)
    private String status = "pending";

    @Column(name = "is_flagged", nullable = false)
    private boolean flagged = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}