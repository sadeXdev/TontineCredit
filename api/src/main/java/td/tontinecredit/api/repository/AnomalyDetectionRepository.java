package td.tontinecredit.api.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class AnomalyDetectionRepository {

    @PersistenceContext
    private EntityManager em;

    public record Hit(UUID subjectId, String reason) {}

    /** Members who joined or created many groups in a short time. */
    public List<Hit> manyGroups(LocalDateTime since, int minCount, int days) {
        return em.createQuery(
                "select gm.memberId, count(gm) from GroupMembership gm "
              + "where gm.status = 'accepted' and gm.invitationAcceptedAt > :since "
              + "group by gm.memberId having count(gm) >= :n", Object[].class)
            .setParameter("since", since)
            .setParameter("n", (long) minCount)
            .getResultList().stream()
            .map(r -> new Hit((UUID) r[0],
                    "A créé ou rejoint " + r[1] + " groupes en " + days + " jours."))
            .toList();
    }

    /** Groups whose members (other than the creator) all accepted within minutes of each other. */
    public List<Hit> synchronizedGroups(int minMembers, int windowMinutes) {
        return em.createQuery(
                "select gm.groupId, count(gm), min(gm.invitationAcceptedAt), max(gm.invitationAcceptedAt) "
              + "from GroupMembership gm, TontineGroup g "
              + "where gm.groupId = g.id and gm.memberId <> g.createdBy and gm.status = 'accepted' "
              + "and g.status in ('pending', 'active') "
              + "group by gm.groupId having count(gm) >= :n", Object[].class)
            .setParameter("n", (long) minMembers)
            .getResultList().stream()
            .filter(r -> Duration.between((LocalDateTime) r[2], (LocalDateTime) r[3])
                    .toMinutes() <= windowMinutes)
            .map(r -> new Hit((UUID) r[0], r[1] + " membres ont accepté en moins de "
                    + windowMinutes + " minutes."))
            .toList();
    }

    /** Members whose device is used by many accounts (accounts declared "shared" are skipped). */
    public List<Hit> sharedDevices(int minAccounts) {
        Map<String, Long> counts = new HashMap<>();
        em.createQuery(
                "select m.deviceFingerprint, count(m) from Member m "
              + "where m.deviceFingerprint is not null and m.deviceFingerprint <> '' "
              + "group by m.deviceFingerprint having count(m) >= :n", Object[].class)
            .setParameter("n", (long) minAccounts)
            .getResultList()
            .forEach(r -> counts.put((String) r[0], (Long) r[1]));
        if (counts.isEmpty()) {
            return List.of();
        }
        return em.createQuery(
                "select m.id, m.deviceFingerprint from Member m "
              + "where m.deviceFingerprint in :fps and m.deviceType <> 'shared'", Object[].class)
            .setParameter("fps", counts.keySet())
            .getResultList().stream()
            .map(r -> new Hit((UUID) r[0],
                    "Cet appareil est utilisé par " + counts.get((String) r[1]) + " comptes."))
            .toList();
    }

    /** Members who recorded payouts that were disputed several times. */
    public List<Hit> treasurerDisputes(LocalDateTime since, int minCount, int days) {
        return em.createQuery(
                "select d.recordedBy, count(x) from Dispute x, PotDistribution d "
              + "where x.distributionId = d.id and x.openedAt > :since "
              + "group by d.recordedBy having count(x) >= :n", Object[].class)
            .setParameter("since", since)
            .setParameter("n", (long) minCount)
            .getResultList().stream()
            .map(r -> new Hit((UUID) r[0], r[1] + " litiges ouverts sur des versements enregistrés par ce membre en "
                    + days + " jours."))
            .toList();
    }

    /** Lenders with a burst of score lookups. */
    public List<Hit> lookupBursts(LocalDateTime since, int minLookups, int minutes) {
        return em.createQuery(
                "select a.mfiId, count(a) from MfiAccessLog a "
              + "where a.createdAt > :since group by a.mfiId having count(a) >= :n", Object[].class)
            .setParameter("since", since)
            .setParameter("n", (long) minLookups)
            .getResultList().stream()
            .map(r -> new Hit((UUID) r[0], r[1] + " consultations de score en " + minutes + " minutes."))
            .toList();
    }
}