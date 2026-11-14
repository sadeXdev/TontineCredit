package td.tontinecredit.api.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.GroupMembership;

public interface GroupMembershipRepository extends JpaRepository<GroupMembership, UUID> {
    boolean existsByGroupIdAndMemberId(UUID groupId, UUID memberId);
    long countByGroupIdAndStatus(UUID groupId, String status);
    List<GroupMembership> findByMemberIdAndStatus(UUID memberId, String status);
}