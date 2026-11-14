package td.tontinecredit.api.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.Member;

public interface MemberRepository extends JpaRepository<Member, UUID> {
    boolean existsByPhoneHash(String phoneHash);
    boolean existsByNationalIdHash(String nationalIdHash);
    Optional<Member> findByPhoneHash(String phoneHash);
}