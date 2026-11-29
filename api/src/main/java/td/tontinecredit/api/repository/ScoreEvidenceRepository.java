package td.tontinecredit.api.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import td.tontinecredit.api.scoring.EvidenceBuilder.CycleRow;
import td.tontinecredit.api.scoring.EvidenceBuilder.GroupRow;
import td.tontinecredit.api.scoring.EvidenceBuilder.PaymentRow;
import td.tontinecredit.api.scoring.EvidenceBuilder.PenaltyRow;
import td.tontinecredit.api.scoring.EvidenceBuilder.PotRow;

@Repository
public class ScoreEvidenceRepository {

    @PersistenceContext
    private EntityManager em;

    /** Contributions owed by the member in cycles that are completed (never disputed or locked). */
    public List<CycleRow> completedCycles(UUID memberId) {
        return em.createQuery(
                "select k.id, c.groupId, c.cycleNumber, k.amount, k.dueDate "
              + "from Contribution k, Cycle c "
              + "where k.cycleId = c.id and k.memberId = :m and c.status = 'completed'",
                Object[].class)
            .setParameter("m", memberId)
            .getResultList().stream()
            .map(r -> new CycleRow((UUID) r[0], (UUID) r[1], ((Number) r[2]).intValue(),
                                   (BigDecimal) r[3], (LocalDate) r[4]))
            .toList();
    }

    /** Only payments the member confirmed, and never voided ones. */
    public List<PaymentRow> confirmedPayments(Collection<UUID> contributionIds) {
        if (contributionIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(
                "select p.contributionId, p.amount, p.paidDate from ContributionPayment p "
              + "where p.contributionId in :ids and p.memberConfirmed = true and p.voided = false",
                Object[].class)
            .setParameter("ids", contributionIds)
            .getResultList().stream()
            .map(r -> new PaymentRow((UUID) r[0], (BigDecimal) r[1], (LocalDate) r[2]))
            .toList();
    }

    public List<GroupRow> groups(Collection<UUID> groupIds) {
        if (groupIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(
                "select g.id, g.createdAt, g.vouchingType from TontineGroup g where g.id in :ids",
                Object[].class)
            .setParameter("ids", groupIds)
            .getResultList().stream()
            .map(r -> new GroupRow((UUID) r[0], (LocalDateTime) r[1], "admin_verified".equals(r[2])))
            .toList();
    }

    /** Cycles of the member as beneficiary whose payout is completed. */
    public List<PotRow> potsReceived(UUID memberId) {
        return em.createQuery(
                "select c.groupId, c.cycleNumber from Cycle c "
              + "where c.beneficiaryId = :m and c.status = 'completed'",
                Object[].class)
            .setParameter("m", memberId)
            .getResultList().stream()
            .map(r -> new PotRow((UUID) r[0], ((Number) r[1]).intValue()))
            .toList();
    }

    public List<PenaltyRow> penalties(UUID memberId) {
        return em.createQuery(
                "select p.percent, p.createdAt from ScorePenalty p where p.memberId = :m",
                Object[].class)
            .setParameter("m", memberId)
            .getResultList().stream()
            .map(r -> new PenaltyRow(((Number) r[0]).intValue(), (LocalDateTime) r[1]))
            .toList();
    }

    /** Payouts this member recorded (as treasurer or manager) that ended completed, with no dispute. */
    public int cleanPayoutsRecorded(UUID memberId) {
        Long n = em.createQuery(
                "select count(d) from PotDistribution d where d.recordedBy = :m and d.status = 'completed'",
                Long.class)
            .setParameter("m", memberId)
            .getSingleResult();
        return n.intValue();
    }

    /** First day the member accepted to be in a group, or null if never. */
    public LocalDateTime firstAccepted(UUID memberId) {
        return em.createQuery(
                "select min(gm.invitationAcceptedAt) from GroupMembership gm "
              + "where gm.memberId = :m and gm.status = 'accepted'",
                LocalDateTime.class)
            .setParameter("m", memberId)
            .getSingleResult();
    }
}