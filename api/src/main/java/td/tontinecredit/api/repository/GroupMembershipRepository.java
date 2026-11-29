package td.tontinecredit.api.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.GroupMembership;

public interface GroupMembershipRepository extends JpaRepository<GroupMembership, UUID> {

    boolean existsByGroupIdAndMemberId(UUID groupId, UUID memberId);

    Optional<GroupMembership> findByGroupIdAndMemberId(UUID groupId, UUID memberId);

    long countByGroupIdAndStatus(UUID groupId, String status);

    long countByGroupIdAndStatusIn(UUID groupId, Collection<String> statuses);

    List<GroupMembership> findByMemberIdAndStatus(UUID memberId, String status);
    
    List<GroupMembership> findByGroupIdAndStatusIn(UUID groupId, Collection<String> statuses);

    List<GroupMembership> findByGroupIdAndStatus(UUID groupId, String status);
}