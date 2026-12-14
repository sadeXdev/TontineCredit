package td.tontinecredit.api.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** In production, a sender that only prints to the console is a mistake: stop at startup. */
@Component
@RequiredArgsConstructor
public class NotificationGuard {

    private final Environment env;

    @Value("${app.sms.provider:log}")
    private String smsProvider;

    @Value("${app.email.provider:log}")
    private String emailProvider;

    @PostConstruct
    void check() {
        if (env.acceptsProfiles(Profiles.of("prod"))
                && ("log".equals(smsProvider) || "log".equals(emailProvider))) {
            throw new IllegalStateException(
                    "In production, SMS_PROVIDER and EMAIL_PROVIDER must not be 'log' (codes would never reach users)");
        }
    }
}
