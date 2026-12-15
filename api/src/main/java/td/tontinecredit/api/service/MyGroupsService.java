package td.tontinecredit.api.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.MyGroupResponse;

@Service
@RequiredArgsConstructor
public class MyGroupsService {

    private final JdbcTemplate jdbc;

    /** Groups where I am the manager or an accepted member, newest first. */
    @Transactional(readOnly = true)
    public List<MyGroupResponse> list(UUID memberId) {
        return jdbc.query(
                "select g.id, g.name, g.contribution_amount, g.frequency, g.status, g.max_members, "
              + "  case when g.manager_id = ? then 'manager' "
              + "       when g.treasurer_id = ? then 'treasurer' "
              + "       when g.secretary_id = ? then 'secretary' else 'member' end as my_role, "
              + "  (select count(*) from group_membership x where x.group_id = g.id and x.status = 'accepted') as accepted, "
              + "  (select min(c.cycle_number) from cycle c where c.group_id = g.id "
              + "     and c.status in ('active', 'locked', 'disputed')) as current_cycle, "
              + "  (select count(*) from cycle c where c.group_id = g.id) as total_cycles "
              + "from tontine_group g "
              + "where g.manager_id = ? or exists (select 1 from group_membership gm "
              + "   where gm.group_id = g.id and gm.member_id = ? and gm.status = 'accepted') "
              + "order by g.created_at desc",
                (rs, i) -> new MyGroupResponse(
                        (UUID) rs.getObject("id"), rs.getString("name"),
                        rs.getBigDecimal("contribution_amount"), rs.getString("frequency"),
                        rs.getString("status"), rs.getString("my_role"),
                        rs.getInt("accepted"), rs.getInt("max_members"),
                        (Integer) rs.getObject("current_cycle"), rs.getInt("total_cycles")),
                memberId, memberId, memberId, memberId, memberId);
    }
}