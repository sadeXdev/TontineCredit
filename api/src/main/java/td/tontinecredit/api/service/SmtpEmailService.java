package td.tontinecredit.api.service;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Real email through any SMTP provider. Sends in the background, 3 attempts, never throws to the caller. */
@Service
@ConditionalOnProperty(name = "app.email.provider", havingValue = "smtp")
@RequiredArgsConstructor
@Slf4j
public class SmtpEmailService implements EmailService {

    private static final int MAX_ATTEMPTS = 3;

    private final JavaMailSender mailSender;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Value("${app.email.from}")
    private String from;

    @PreDestroy
    void stop() {
        executor.shutdown();
    }

    @Override
    public void send(String to, String subject, String body) {
        executor.submit(() -> sendWithRetry(to, subject, body));
    }

    private void sendWithRetry(String to, String subject, String body) {
        String masked = mask(to);
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(to);
        mail.setSubject(subject);
        mail.setText(body);
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                mailSender.send(mail);
                log.info("Email sent to {}", masked);
                return;
            } catch (Exception e) {
                log.warn("Email to {} failed ({}), attempt {}/{}", masked, e.getClass().getSimpleName(), attempt, MAX_ATTEMPTS);
            }
            try {
                Thread.sleep(1000L * attempt);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        log.error("Email to {} could not be sent after {} attempts", masked, MAX_ATTEMPTS);
    }

    private static String mask(String email) {
        int at = email.indexOf('@');
        return at < 2 ? "****" : email.charAt(0) + "****" + email.substring(at);
    }
}
