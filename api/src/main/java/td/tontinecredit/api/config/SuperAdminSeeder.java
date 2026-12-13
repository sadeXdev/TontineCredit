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

    @Value("${app.seed.second-super-admin.email:}")
    private String email2;

    @Value("${app.seed.second-super-admin.password:}")
    private String password2;

    @Override
    public void run(ApplicationArguments args) {
        // First Super Admin: only when none exists yet
        if (!adminRepository.existsByRole("super_admin")) {
            if (email.isBlank() || password.isBlank()) {
                log.warn("No Super Admin exists and SUPERADMIN_EMAIL / SUPERADMIN_PASSWORD are not set. "
                        + "No admin account was created.");
            } else {
                create("Super Admin", email, password);
            }
        }
        // Second Super Admin: whenever configured and not there yet
        if (!email2.isBlank() && !password2.isBlank()
                && adminRepository.findByEmail(email2.trim().toLowerCase()).isEmpty()) {
            create("Super Admin 2", email2, password2);
        }
    }

    private void create(String name, String mail, String pass) {
        if (pass.length() < 12 || !pass.matches(".*[0-9].*") || !pass.matches(".*[^A-Za-z0-9].*")) {
            throw new IllegalStateException(
                    "A Super Admin password must have at least 12 characters, one digit and one special character");
        }
        Admin a = new Admin();
        a.setFullName(name);
        a.setEmail(mail.trim().toLowerCase());
        a.setPasswordHash(passwordEncoder.encode(pass));
        a.setRole("super_admin");
        adminRepository.save(a);
        log.info("Super Admin account created for {}", a.getEmail());
    }
}