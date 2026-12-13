package td.tontinecredit.api.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.Admin;

public interface AdminRepository extends JpaRepository<Admin, UUID> {
    boolean existsByRole(String role);
    Optional<Admin> findByEmail(String email);
    Page<Admin> findAllByOrderByCreatedAtAsc(Pageable pageable);
}