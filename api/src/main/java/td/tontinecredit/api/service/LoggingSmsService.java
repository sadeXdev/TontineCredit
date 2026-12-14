package td.tontinecredit.api.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.sms.provider", havingValue = "log", matchIfMissing = true)
@Slf4j
public class LoggingSmsService implements SmsService {

    @Override
    public void send(String phoneNumber, String message) {
        log.info("SMS (dev, NOT sent) to={} body={}", phoneNumber, message);
    }
}
