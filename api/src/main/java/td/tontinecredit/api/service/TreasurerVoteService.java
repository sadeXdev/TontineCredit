package td.tontinecredit.api.service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.ProposeTreasurerRequest;
import td.tontinecredit.api.dto.response.TreasurerVoteResponse;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.util.FieldCryptoService;

/** Replacing a treasurer by a vote of the group. Plain SQL, so it does not depend on the group entity. */
@Service
@RequiredArgsConstructor
@Slf4j
public class TreasurerVoteService {

    private static final int VOTING_DAYS = 7;

    private final JdbcTemplate jdbc;
    private final MemberRepository memberRepository;
    private final SmsService sms;
    private final FieldCryptoService crypto;

    private record GroupRow(UUID managerId, UUID treasurerId, UUID secretaryId, String status) {}

    // ---------------------------------------------------------------
    // The manager proposes
    // ---------------------------------------------------------------
    @Transactional
    public TreasurerVoteResponse propose(UUID actorId, UUID groupId, ProposeTreasurerRequest req) {
        GroupRow g = group(groupId);
        if (!actorId.equals(g.managerId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager peut proposer un changement de trésorier");
        }
        if (!"active".equals(g.status())) {
            throw conflict("GROUP_NOT_ACTIVE", "Le groupe n'est pas actif");
        }
        expireOld(groupId);

        UUID nominee = req.newTreasurerId();
        if (nominee.equals(g.treasurerId())) {
            throw conflict("ALREADY_TREASURER", "Cette personne est déjà trésorière");
        }
        if (nominee.equals(g.managerId()) || nominee.equals(g.secretaryId())) {
            throw conflict("ROLE_CONFLICT", "Le trésorier doit être une personne différente du manager et du secrétaire");
        }
        List<UUID> accepted = acceptedMembers(groupId);
        if (!accepted.contains(nominee)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_AN_ACCEPTED_MEMBER",
                    "Cette personne n'est pas un membre accepté du groupe");
        }
        Boolean banned = jdbc.queryForObject("SELECT treasurer_banned FROM member WHERE id = ?", Boolean.class, nominee);
        if (Boolean.TRUE.equals(banned)) {
            throw conflict("TREASURER_BANNED", "Cette personne ne peut plus être trésorière");
        }
        if (payoutInProgress(groupId)) {
            throw conflict("PAYOUT_IN_PROGRESS", "Un versement est en cours. Attendez sa fin.");
        }
        List<UUID> voters = electorate(accepted, g.treasurerId(), nominee);
        if (voters.size() < 2) {
            throw conflict("NOT_ENOUGH_VOTERS", "Il faut au moins 2 votants pour changer de trésorier");
        }

        UUID voteId;
        try {
            voteId = jdbc.queryForObject(
                    "INSERT INTO treasurer_vote (group_id, proposed_by, old_treasurer_id, new_treasurer_id, reason, closes_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?) RETURNING id",
                    UUID.class, groupId, actorId, g.treasurerId(), nominee, req.reason().trim(),
                    LocalDateTime.now().plusDays(VOTING_DAYS));
        } catch (DuplicateKeyException e) {
            throw conflict("VOTE_ALREADY_OPEN", "Un vote est déjà en cours pour ce groupe");
        }

        for (UUID v : voters) {
            notify(v, "TontineCredit : le manager propose de changer le trésorier de votre groupe. "
                    + "Ouvrez l'application pour voter (7 jours).");
        }
        notify(g.treasurerId(), "TontineCredit : le manager propose de vous remplacer comme trésorier. "
                + "Le groupe va voter.");
        return view(voteId, actorId);
    }

    // ---------------------------------------------------------------
    // A member votes (and can change his mind while the vote is open)
    // ---------------------------------------------------------------
    @Transactional
    public TreasurerVoteResponse ballot(UUID actorId, UUID groupId, UUID voteId, boolean approve) {
        Map<String, Object> v;
        try {
            v = jdbc.queryForMap("SELECT status, old_treasurer_id, new_treasurer_id, closes_at FROM treasurer_vote "
                    + "WHERE id = ? AND group_id = ? FOR UPDATE", voteId, groupId);
        } catch (EmptyResultDataAccessException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "VOTE_NOT_FOUND", "Vote introuvable");
        }
        if (!"open".equals(v.get("status"))) {
            throw conflict("VOTE_CLOSED", "Ce vote est terminé");
        }
        if (((Timestamp) v.get("closes_at")).toLocalDateTime().isBefore(LocalDateTime.now())) {
            throw conflict("VOTE_EXPIRED", "Ce vote a expiré");
        }
        UUID oldT = (UUID) v.get("old_treasurer_id");
        UUID nominee = (UUID) v.get("new_treasurer_id");
        GroupRow g = group(groupId);
        if (!oldT.equals(g.treasurerId())) {
            throw conflict("VOTE_OUTDATED", "Le trésorier a changé depuis l'ouverture de ce vote");
        }
        List<UUID> voters = electorate(acceptedMembers(groupId), oldT, nominee);
        if (!voters.contains(actorId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_ELIGIBLE",
                    "Vous ne pouvez pas voter sur ce changement");
        }

        jdbc.update("INSERT INTO treasurer_vote_ballot (vote_id, member_id, approve) VALUES (?, ?, ?) "
                + "ON CONFLICT (vote_id, member_id) DO UPDATE SET approve = EXCLUDED.approve, cast_at = now()",
                voteId, actorId, approve);

        int[] t = tally(voteId);
        int needed = voters.size() / 2 + 1;
        if (t[0] >= needed) {
            if (payoutInProgress(groupId)) {
                throw conflict("PAYOUT_IN_PROGRESS", "Un versement est en cours. Votez de nouveau après sa fin.");
            }
            jdbc.update("UPDATE tontine_group SET treasurer_id = ? WHERE id = ?", nominee, groupId);
            jdbc.update("UPDATE group_membership SET has_been_treasurer = TRUE WHERE group_id = ? AND member_id = ?",
                    groupId, nominee);
            close(voteId, "approved");
            log.info("Treasurer of group {} changed by vote: {} -> {}", groupId, oldT, nominee);
            notify(nominee, "TontineCredit : le groupe vous a choisi comme nouveau trésorier.");
            notify(oldT, "TontineCredit : le groupe a voté un nouveau trésorier. Vous n'êtes plus trésorier.");
        } else if (t[1] > voters.size() - needed) {
            close(voteId, "rejected");
            notify(g.managerId(), "TontineCredit : le groupe a refusé le changement de trésorier.");
        }
        return view(voteId, actorId);
    }

    // ---------------------------------------------------------------
    // The manager withdraws the proposal
    // ---------------------------------------------------------------
    @Transactional
    public TreasurerVoteResponse cancel(UUID actorId, UUID groupId, UUID voteId) {
        GroupRow g = group(groupId);
        if (!actorId.equals(g.managerId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager peut annuler ce vote");
        }
        int n = jdbc.update("UPDATE treasurer_vote SET status = 'cancelled', resolved_at = now() "
                + "WHERE id = ? AND group_id = ? AND status = 'open'", voteId, groupId);
        if (n == 0) {
            throw conflict("VOTE_CLOSED", "Ce vote n'est pas ouvert");
        }
        return view(voteId, actorId);
    }

    // ---------------------------------------------------------------
    // Any accepted member reads the latest votes
    // ---------------------------------------------------------------
    @Transactional
    public List<TreasurerVoteResponse> list(UUID actorId, UUID groupId) {
        group(groupId);
        if (!acceptedMembers(groupId).contains(actorId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_A_MEMBER", "Vous n'êtes pas membre de ce groupe");
        }
        expireOld(groupId);
        List<UUID> ids = jdbc.queryForList(
                "SELECT id FROM treasurer_vote WHERE group_id = ? ORDER BY created_at DESC LIMIT 20",
                UUID.class, groupId);
        List<TreasurerVoteResponse> out = new ArrayList<>();
        for (UUID id : ids) {
            out.add(view(id, actorId));
        }
        return out;
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private GroupRow group(UUID groupId) {
        try {
            return jdbc.queryForObject(
                    "SELECT manager_id, treasurer_id, secretary_id, status FROM tontine_group WHERE id = ?",
                    (rs, i) -> new GroupRow((UUID) rs.getObject("manager_id"), (UUID) rs.getObject("treasurer_id"),
                            (UUID) rs.getObject("secretary_id"), rs.getString("status")),
                    groupId);
        } catch (EmptyResultDataAccessException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }
    }

    private List<UUID> acceptedMembers(UUID groupId) {
        return jdbc.queryForList("SELECT member_id FROM group_membership WHERE group_id = ? AND status = 'accepted'",
                UUID.class, groupId);
    }

    /** Everyone accepted, except the treasurer being replaced and the nominee. */
    private List<UUID> electorate(List<UUID> accepted, UUID oldTreasurer, UUID nominee) {
        List<UUID> out = new ArrayList<>(accepted);
        out.remove(oldTreasurer);
        out.remove(nominee);
        return out;
    }

    private boolean payoutInProgress(UUID groupId) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM \"cycle\" WHERE group_id = ? AND status IN ('locked', 'disputed')",
                Integer.class, groupId);
        return n != null && n > 0;
    }

    /** returns {approvals, rejections} */
    private int[] tally(UUID voteId) {
        Map<String, Object> m = jdbc.queryForMap(
                "SELECT count(*) FILTER (WHERE approve) AS yes, count(*) FILTER (WHERE NOT approve) AS no "
                        + "FROM treasurer_vote_ballot WHERE vote_id = ?", voteId);
        return new int[] {((Number) m.get("yes")).intValue(), ((Number) m.get("no")).intValue()};
    }

    private void close(UUID voteId, String status) {
        jdbc.update("UPDATE treasurer_vote SET status = ?, resolved_at = now() WHERE id = ?", status, voteId);
    }

    private void expireOld(UUID groupId) {
        jdbc.update("UPDATE treasurer_vote SET status = 'expired', resolved_at = now() "
                + "WHERE group_id = ? AND status = 'open' AND closes_at < ?", groupId, LocalDateTime.now());
    }

    private TreasurerVoteResponse view(UUID voteId, UUID viewer) {
        Map<String, Object> v = jdbc.queryForMap(
                "SELECT v.group_id, v.status, v.reason, v.old_treasurer_id, v.new_treasurer_id, v.created_at, "
                        + "v.closes_at, v.resolved_at, m.full_name AS new_name "
                        + "FROM treasurer_vote v JOIN member m ON m.id = v.new_treasurer_id WHERE v.id = ?", voteId);
        UUID groupId = (UUID) v.get("group_id");
        UUID oldT = (UUID) v.get("old_treasurer_id");
        UUID nominee = (UUID) v.get("new_treasurer_id");
        String status = (String) v.get("status");
        List<UUID> voters = electorate(acceptedMembers(groupId), oldT, nominee);
        int[] t = tally(voteId);
        Boolean mine = jdbc.query("SELECT approve FROM treasurer_vote_ballot WHERE vote_id = ? AND member_id = ?",
                (ResultSetExtractor<Boolean>) rs -> rs.next() ? rs.getBoolean(1) : null, voteId, viewer);
        Timestamp resolved = (Timestamp) v.get("resolved_at");
        return new TreasurerVoteResponse(voteId, status, nominee, (String) v.get("new_name"), oldT,
                (String) v.get("reason"), t[0], t[1], voters.size(), voters.size() / 2 + 1,
                ((Timestamp) v.get("created_at")).toLocalDateTime(),
                ((Timestamp) v.get("closes_at")).toLocalDateTime(),
                resolved == null ? null : resolved.toLocalDateTime(),
                mine, "open".equals(status) && voters.contains(viewer));
    }

    private void notify(UUID memberId, String text) {
        try {
            memberRepository.findById(memberId)
                    .ifPresent(m -> sms.send(crypto.decrypt(m.getPhoneNumber()), text));
        } catch (Exception e) {
            log.warn("Could not notify member {}", memberId, e);
        }
    }

    private ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
