package td.tontinecredit.api.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.GroupPhoneInvitation;

public interface GroupPhoneInvitationRepository extends JpaRepository<GroupPhoneInvitation, UUID> {

    Optional<GroupPhoneInvitation> findByGroupIdAndPhoneHashAndStatus(UUID groupId, String phoneHash,
                                                                      String status);

    List<GroupPhoneInvitation> findByPhoneHashAndStatus(String phoneHash, String status);

    List<GroupPhoneInvitation> findByGroupIdAndStatusAndExpiresAtAfterOrderByCreatedAtAsc(
            UUID groupId, String status, LocalDateTime now);

    long countByGroupIdAndStatusAndExpiresAtAfter(UUID groupId, String status, LocalDateTime now);

    Optional<GroupPhoneInvitation> findByIdAndGroupId(UUID id, UUID groupId);
}