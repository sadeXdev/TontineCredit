package td.tontinecredit.api.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.PostAnnouncementRequest;
import td.tontinecredit.api.dto.response.AnnouncementResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.util.FieldCryptoService;

/** Read-only board for a group. Manager, treasurer and secretary post; everyone accepted reads. */
@Service
@RequiredArgsConstructor
public class AnnouncementService {

    private static final int MAX_PAGE_SIZE = 50;

    private final JdbcTemplate jdbc;
    private final SmsService sms;
    private final FieldCryptoService crypto;

    @Transactional
    public AnnouncementResponse post(UUID callerId, UUID groupId, PostAnnouncementRequest req) {
        Map<String, Object> g = group(groupId);
        String role = roleOf(g, callerId);
        if (role == null) {
            throw notFound();                       // outsiders learn nothing
        }
        if ("closed".equals(g.get("status"))) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_CLOSED",
                    "Ce groupe est fermé.");
        }
        if ("member".equals(role)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_ALLOWED_TO_POST",
                    "Seuls le manager, le trésorier et le secrétaire peuvent publier une annonce.");
        }

        String title = req.title().trim();
        String body = req.body().trim();
        if (title.isEmpty() || body.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_ANNOUNCEMENT",
                    "Le titre et le message ne peuvent pas être vides.");
        }

        UUID id = jdbc.queryForObject(
                "insert into announcement (group_id, author_id, title, body) values (?, ?, ?, ?) returning id",
                UUID.class, groupId, callerId, title, body);

        if (req.notifyMembers()) {
            String text = "TontineCredit - « " + g.get("name") + " » : " + title
                    + ". Ouvrez l'application pour lire.";
            for (String phone : jdbc.queryForList(
                    "select m.phone_number from group_membership gm join member m on m.id = gm.member_id "
                  + "where gm.group_id = ? and gm.status = 'accepted' and gm.member_id <> ?",
                    String.class, groupId, callerId)) {
                sms.send(crypto.decrypt(phone), text);
            }
        }
        return one(id);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AnnouncementResponse> list(UUID callerId, UUID groupId, int page, int pageSize) {
        Map<String, Object> g = group(groupId);
        if (roleOf(g, callerId) == null) {
            throw notFound();
        }
        int size = Math.max(1, Math.min(pageSize, MAX_PAGE_SIZE));
        int p = Math.max(0, page);

        Long total = jdbc.queryForObject(
                "select count(*) from announcement where group_id = ?", Long.class, groupId);
        long count = total == null ? 0 : total;

        List<AnnouncementResponse> rows = jdbc.query(BASE + "where a.group_id = ? "
                + "order by a.created_at desc limit ? offset ?",
                (rs, i) -> map(rs, g), groupId, size, (long) p * size);

        return new PagedResponse<>(rows, p, size, (int) Math.ceil(count / (double) size), count);
    }

    /** The author retracts their own post; the manager can retract any. The text is then hidden. */
    @Transactional
    public AnnouncementResponse retract(UUID callerId, UUID groupId, UUID announcementId) {
        Map<String, Object> g = group(groupId);
        if (roleOf(g, callerId) == null) {
            throw notFound();
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select author_id, retracted_at from announcement where id = ? and group_id = ? for update",
                announcementId, groupId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "ANNOUNCEMENT_NOT_FOUND", "Annonce introuvable.");
        }
        boolean isAuthor = callerId.equals(rows.get(0).get("author_id"));
        boolean isManager = callerId.equals(g.get("manager_id"));
        if (!isAuthor && !isManager) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_ALLOWED_TO_RETRACT",
                    "Seul l'auteur ou le manager peut retirer cette annonce.");
        }
        if (rows.get(0).get("retracted_at") != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_RETRACTED",
                    "Cette annonce a déjà été retirée.");
        }
        jdbc.update("update announcement set retracted_at = now(), retracted_by = ? where id = ?",
                callerId, announcementId);
        return one(announcementId);
    }

    // ---------------------------------------------------------------
    private static final String BASE =
            "select a.id, a.title, a.body, a.author_id, m.full_name, a.created_at, a.retracted_at "
          + "from announcement a join member m on m.id = a.author_id ";

    private AnnouncementResponse one(UUID id) {
        Map<String, Object> g = group(jdbc.queryForObject(
                "select group_id from announcement where id = ?", UUID.class, id));
        return jdbc.query(BASE + "where a.id = ?", (rs, i) -> map(rs, g), id).get(0);
    }

    private AnnouncementResponse map(java.sql.ResultSet rs, Map<String, Object> g)
            throws java.sql.SQLException {
        boolean retracted = rs.getTimestamp("retracted_at") != null;
        return new AnnouncementResponse(
                (UUID) rs.getObject("id"), rs.getString("title"),
                retracted ? null : rs.getString("body"),
                rs.getString("full_name"), roleLabel(g, (UUID) rs.getObject("author_id")),
                rs.getTimestamp("created_at").toLocalDateTime(), retracted,
                retracted ? rs.getTimestamp("retracted_at").toLocalDateTime() : null);
    }

    private Map<String, Object> group(UUID groupId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, name, status, manager_id, treasurer_id, secretary_id "
              + "from tontine_group where id = ?", groupId);
        if (rows.isEmpty()) {
            throw notFound();
        }
        return rows.get(0);
    }

    /** manager, treasurer, secretary, member, or null for a stranger. */
    private String roleOf(Map<String, Object> g, UUID memberId) {
        String label = roleLabel(g, memberId);
        if (!"member".equals(label)) {
            return label;
        }
        Integer n = jdbc.queryForObject(
                "select count(*) from group_membership where group_id = ? and member_id = ? "
              + "and status = 'accepted'", Integer.class, g.get("id"), memberId);
        return n != null && n > 0 ? "member" : null;
    }

    private String roleLabel(Map<String, Object> g, UUID memberId) {
        if (memberId.equals(g.get("manager_id"))) return "manager";
        if (memberId.equals(g.get("treasurer_id"))) return "treasurer";
        if (memberId.equals(g.get("secretary_id"))) return "secretary";
        return "member";
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
    }
}