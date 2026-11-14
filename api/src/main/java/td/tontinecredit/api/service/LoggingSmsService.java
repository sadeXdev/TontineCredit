package td.tontinecredit.api.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("dev")
@Slf4j
public class LoggingSmsService implements SmsService {

    @Override
    public void send(String phoneNumber, String message) {
        log.info("SMS (dev, NOT sent) to={} body={}", phoneNumber, message);
    }
}