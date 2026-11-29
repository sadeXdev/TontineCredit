package td.tontinecredit.api.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import td.tontinecredit.api.entity.Admin;
import td.tontinecredit.api.repository.AdminRepository;

@Component
@RequiredArgsConstructor
@Slf4j
public class SuperAdminSeeder implements ApplicationRunner {

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.seed.super-admin.email:}")
    private String email;

    @Value("${app.seed.super-admin.password:}")
    private String password;

    @Override
    public void run(ApplicationArguments args) {

        // A Super Admin already exists: nothing to do
        if (adminRepository.existsByRole("super_admin")) {
            return;
        }

        // Nothing configured: warn and continue (the app still starts)
        if (email.isBlank() || password.isBlank()) {
            log.warn("No Super Admin exists and SUPERADMIN_EMAIL / SUPERADMIN_PASSWORD are not set. "
                    + "No admin account was created.");
            return;
        }

        // Configured but weak: stop, so the mistake is impossible to miss
        if (password.length() < 12
                || !password.matches(".*[0-9].*")
                || !password.matches(".*[^A-Za-z0-9].*")) {
            throw new IllegalStateException(
                    "SUPERADMIN_PASSWORD must have at least 12 characters, one digit and one special character");
        }

        Admin a = new Admin();
        a.setFullName("Super Admin");
        a.setEmail(email.trim().toLowerCase());
        a.setPasswordHash(passwordEncoder.encode(password));
        a.setRole("super_admin");
        adminRepository.save(a);

        log.info("Super Admin account created for {}", a.getEmail());
    }
}