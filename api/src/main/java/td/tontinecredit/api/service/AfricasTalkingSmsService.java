package td.tontinecredit.api.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Real SMS through Africa's Talking. Sends in the background, 3 attempts, never throws to the caller. */
@Service
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "africastalking")
@Slf4j
public class AfricasTalkingSmsService implements SmsService {

    private static final int MAX_ATTEMPTS = 3;

    @Value("${app.sms.africastalking.username:}")
    private String username;

    @Value("${app.sms.africastalking.api-key:}")
    private String apiKey;

    @Value("${app.sms.africastalking.sender-id:}")
    private String senderId;

    @Value("${app.sms.africastalking.base-url:https://api.africastalking.com}")
    private String baseUrl;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @PostConstruct
    void check() {
        if (username.isBlank() || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "SMS_PROVIDER=africastalking needs AT_USERNAME and AT_API_KEY");
        }
        log.info("SMS sender: Africa's Talking ({})", baseUrl);
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
    }

    @Override
    public void send(String phoneNumber, String message) {
        executor.submit(() -> sendWithRetry(phoneNumber, message));
    }

    private void sendWithRetry(String phone, String message) {
        String masked = mask(phone);
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                HttpResponse<String> r = http.send(buildRequest(phone, message), HttpResponse.BodyHandlers.ofString());
                int code = r.statusCode();
                if (code / 100 == 2) {
                    if (r.body() != null && r.body().contains("\"Success\"")) {
                        log.info("SMS sent to {}", masked);
                    } else {
                        log.warn("SMS to {} accepted but not confirmed as sent: {}", masked, r.body());
                    }
                    return;
                }
                if (code / 100 == 4 && code != 429) {          // our request is wrong: retrying will not help
                    log.error("SMS to {} refused by the provider (HTTP {}): {}", masked, code, r.body());
                    return;
                }
                log.warn("SMS to {} failed (HTTP {}), attempt {}/{}", masked, code, attempt, MAX_ATTEMPTS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("SMS to {} failed ({}), attempt {}/{}", masked, e.getClass().getSimpleName(), attempt, MAX_ATTEMPTS);
            }
            try {
                Thread.sleep(1000L * attempt);                  // 1 s, then 2 s
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        log.error("SMS to {} could not be sent after {} attempts", masked, MAX_ATTEMPTS);
    }

    private HttpRequest buildRequest(String phone, String message) {
        StringBuilder form = new StringBuilder()
                .append("username=").append(enc(username))
                .append("&to=").append(enc(phone))
                .append("&message=").append(enc(message));
        if (!senderId.isBlank()) {
            form.append("&from=").append(enc(senderId));
        }
        return HttpRequest.newBuilder(URI.create(baseUrl + "/version1/messaging"))
                .timeout(Duration.ofSeconds(15))
                .header("apiKey", apiKey)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form.toString()))
                .build();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return "****";
        }
        return phone.substring(0, 4) + "****" + phone.substring(phone.length() - 2);
    }
}
