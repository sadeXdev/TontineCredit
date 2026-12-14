package td.tontinecredit.api.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.LenderScoreView;
import td.tontinecredit.api.dto.response.VouchStatusResponse;
import td.tontinecredit.api.event.ScoreRecalcRequested;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.util.FieldCryptoService;

/**
 * Organic vouching: an experienced member vouches for a group. The voucher must have
 * 3 qualifying cycles (the same rule as lender visibility), must not be flagged or banned
 * as treasurer, and can back at most MAX_VOUCHED_GROUPS open or running groups.
 */
@Service
@RequiredArgsConstructor
public class VouchingService {

    static final int MAX_VOUCHED_GROUPS = 3;

    private final JdbcTemplate jdbc;
    private final ScoreService scoreService;
    private final SmsService sms;
    private final FieldCryptoService crypto;
    private final ApplicationEventPublisher events;

    // ---------------------------------------------------------------
    // The manager proposes a voucher
    // ---------------------------------------------------------------
    @Transactional
    public VouchStatusResponse propose(UUID managerId, UUID groupId, UUID voucherId) {
        Map<String, Object> g = lockGroup(groupId);
        if (!managerId.equals(g.get("manager_id"))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut proposer un garant.");
        }
        requireVouchable(g);

        if (voucherId.equals(managerId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MANAGER_CANNOT_VOUCH",
                    "Le manager ne peut pas se porter garant de son propre groupe.");
        }
        if (!isAcceptedMember(groupId, voucherId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_AN_ACCEPTED_MEMBER",
                    "Le garant doit être un membre accepté du groupe.");
        }
        String problem = eligibilityProblem(voucherId);
        if (problem != null) {
            throw new ApiException(HttpStatus.CONFLICT, "VOUCHER_NOT_ELIGIBLE", problem);
        }
        Integer open = jdbc.queryForObject(
                "select count(*) from vouch_request where group_id = ? and status = 'pending'",
                Integer.class, groupId);
        if (open != null && open > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "VOUCH_REQUEST_PENDING",
                    "Une demande de garantie est déjà en attente pour ce groupe.");
        }

        jdbc.update("insert into vouch_request (group_id, voucher_id, requested_by) values (?, ?, ?)",
                groupId, voucherId, managerId);

        notify(voucherId, "TontineCredit : le manager du groupe « " + g.get("name")
                + " » vous demande de vous porter garant du groupe. Ouvrez l'application pour répondre.");
        return latest(groupId, (String) g.get("vouching_type"));
    }

    // ---------------------------------------------------------------
    // The voucher answers
    // ---------------------------------------------------------------
    @Transactional
    public VouchStatusResponse respond(UUID callerId, UUID groupId, boolean accept) {
        Map<String, Object> g = lockGroup(groupId);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, voucher_id, requested_by from vouch_request "
              + "where group_id = ? and status = 'pending'", groupId);
        if (rows.isEmpty() || !callerId.equals(rows.get(0).get("voucher_id"))) {
            // A stranger and a missing request look the same
            throw new ApiException(HttpStatus.NOT_FOUND, "VOUCH_REQUEST_NOT_FOUND",
                    "Aucune demande de garantie en attente pour vous.");
        }
        UUID requestId = (UUID) rows.get(0).get("id");
        UUID managerId = (UUID) rows.get(0).get("requested_by");

        if (!accept) {
            jdbc.update("update vouch_request set status = 'declined', decided_at = now() where id = ?",
                    requestId);
            notify(managerId, "TontineCredit : le garant proposé pour le groupe « " + g.get("name")
                    + " » a décliné. Vous pouvez en proposer un autre.");
            return latest(groupId, (String) g.get("vouching_type"));
        }

        // Everything is checked again: time has passed since the proposal
        requireVouchable(g);
        if (!isAcceptedMember(groupId, callerId)) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_AN_ACCEPTED_MEMBER",
                    "Vous n'êtes plus membre de ce groupe.");
        }
        String problem = eligibilityProblem(callerId);
        if (problem != null) {
            throw new ApiException(HttpStatus.CONFLICT, "VOUCHER_NOT_ELIGIBLE", problem);
        }

        jdbc.update("update tontine_group set vouching_type = 'organic', voucher_id = ? where id = ?",
                callerId, groupId);
        jdbc.update("update vouch_request set status = 'accepted', decided_at = now() where id = ?",
                requestId);

        // The group's data may now count at full weight (an admin-verified group was capped)
        Set<UUID> members = jdbc.queryForList(
                "select member_id from group_membership where group_id = ? and status = 'accepted'",
                UUID.class, groupId).stream().collect(Collectors.toSet());
        events.publishEvent(new ScoreRecalcRequested(members));

        notify(managerId, "TontineCredit : votre groupe « " + g.get("name")
                + " » a maintenant un garant. Il peut être activé sans validation de l'administration.");
        return latest(groupId, "organic");
    }

    // ---------------------------------------------------------------
    // The manager withdraws the proposal
    // ---------------------------------------------------------------
    @Transactional
    public VouchStatusResponse cancel(UUID managerId, UUID groupId) {
        Map<String, Object> g = lockGroup(groupId);
        if (!managerId.equals(g.get("manager_id"))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut annuler la demande.");
        }
        int n = jdbc.update("update vouch_request set status = 'cancelled', decided_at = now() "
                + "where group_id = ? and status = 'pending'", groupId);
        if (n == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "VOUCH_REQUEST_NOT_FOUND",
                    "Aucune demande en attente.");
        }
        return latest(groupId, (String) g.get("vouching_type"));
    }

    // ---------------------------------------------------------------
    // Anyone in the group, or the voucher, can see where it stands
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public VouchStatusResponse status(UUID callerId, UUID groupId) {
        List<Map<String, Object>> gs = jdbc.queryForList(
                "select manager_id, vouching_type from tontine_group where id = ?", groupId);
        if (gs.isEmpty()) {
            throw notFound();
        }
        boolean allowed = callerId.equals(gs.get(0).get("manager_id")) || isAcceptedMember(groupId, callerId);
        if (!allowed) {
            throw notFound();
        }
        return latest(groupId, (String) gs.get(0).get("vouching_type"));
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    /** Returns a French sentence explaining why the member cannot vouch, or null if they can. */
    private String eligibilityProblem(UUID memberId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select is_flagged, treasurer_banned from member where id = ?", memberId);
        if (rows.isEmpty()) {
            return "Membre introuvable.";
        }
        if (Boolean.TRUE.equals(rows.get(0).get("is_flagged"))
                || Boolean.TRUE.equals(rows.get(0).get("treasurer_banned"))) {
            return "Ce membre ne peut pas se porter garant.";
        }
        LenderScoreView v = scoreService.lenderView(memberId);
        if (!v.visible()) {
            return "Un garant doit avoir au moins " + v.requiredCycles()
                    + " cycles qualifiants (actuellement " + v.qualifyingCycles() + ").";
        }
        Integer groups = jdbc.queryForObject(
                "select count(*) from tontine_group where voucher_id = ? and status in ('pending','active')",
                Integer.class, memberId);
        if (groups != null && groups >= MAX_VOUCHED_GROUPS) {
            return "Ce membre garantit déjà " + MAX_VOUCHED_GROUPS + " groupes, le maximum autorisé.";
        }
        return null;
    }

    /** A group can get a voucher while pending, or later to replace the capped admin approval. */
    private void requireVouchable(Map<String, Object> g) {
        String status = (String) g.get("status");
        String type = (String) g.get("vouching_type");
        if (!"pending".equals(status) && !"active".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_VOUCHABLE",
                    "Ce groupe est suspendu ou fermé.");
        }
        if ("organic".equals(type)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_VOUCHED",
                    "Ce groupe a déjà un garant.");
        }
    }

    private Map<String, Object> lockGroup(UUID groupId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select manager_id, name, status, vouching_type from tontine_group where id = ? for update",
                groupId);
        if (rows.isEmpty()) {
            throw notFound();
        }
        return rows.get(0);
    }

    private boolean isAcceptedMember(UUID groupId, UUID memberId) {
        Integer n = jdbc.queryForObject(
                "select count(*) from group_membership where group_id = ? and member_id = ? "
              + "and status = 'accepted'", Integer.class, groupId, memberId);
        return n != null && n > 0;
    }

    private VouchStatusResponse latest(UUID groupId, String groupVouching) {
        List<VouchStatusResponse> rows = jdbc.query(
                "select r.id, r.voucher_id, m.full_name, r.status, r.created_at, r.decided_at "
              + "from vouch_request r join member m on m.id = r.voucher_id "
              + "where r.group_id = ? order by r.created_at desc limit 1",
                (rs, i) -> new VouchStatusResponse(rs.getString("status"), (UUID) rs.getObject("id"),
                        (UUID) rs.getObject("voucher_id"), rs.getString("full_name"), groupVouching,
                        rs.getTimestamp("created_at").toLocalDateTime(),
                        rs.getTimestamp("decided_at") == null ? null
                                : rs.getTimestamp("decided_at").toLocalDateTime()),
                groupId);
        return rows.isEmpty()
                ? new VouchStatusResponse("none", null, null, null, groupVouching, null, null)
                : rows.get(0);
    }

    private void notify(UUID memberId, String text) {
        List<String> phones = jdbc.queryForList(
                "select phone_number from member where id = ?", String.class, memberId);
        if (!phones.isEmpty()) {
            sms.send(crypto.decrypt(phones.get(0)), text);
        }
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
    }
}
