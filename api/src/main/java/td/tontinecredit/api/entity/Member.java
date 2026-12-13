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
@Table(name = "member")
@Getter
@Setter
@NoArgsConstructor
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "national_id", nullable = false)
    private String nationalId;              // stored locked (encrypted)

    @Column(name = "national_id_hash", nullable = false, unique = true)
    private String nationalIdHash;          // fingerprint, used to check duplicates

    @Column(name = "phone_number", nullable = false)
    private String phoneNumber;             // stored locked (encrypted)

    @Column(name = "phone_hash", nullable = false, unique = true)
    private String phoneHash;               // fingerprint, used to check duplicates

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    private String region;

    @Column(name = "device_fingerprint")
    private String deviceFingerprint;

    @Column(name = "device_type", nullable = false)
    private String deviceType = "personal";

    @Column(name = "credit_score", nullable = false)
    private BigDecimal creditScore = BigDecimal.ZERO;

    @Column(name = "score_updated_at")
    private LocalDateTime scoreUpdatedAt;

    @Column(name = "is_flagged", nullable = false)
    private boolean flagged = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "treasurer_warnings", nullable = false)
    private int treasurerWarnings = 0;

    @Column(name = "treasurer_banned", nullable = false)
    private boolean treasurerBanned = false;

    @Column(name = "lender_consent", nullable = false)
    private boolean lenderConsent = false;

    @Column(name = "lender_consent_at")
    private LocalDateTime lenderConsentAt;
}