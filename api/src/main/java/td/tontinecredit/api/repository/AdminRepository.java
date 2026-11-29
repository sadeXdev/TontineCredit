package td.tontinecredit.api.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.Admin;

public interface AdminRepository extends JpaRepository<Admin, UUID> {
    boolean existsByRole(String role);
    Optional<Admin> findByEmail(String email);
}