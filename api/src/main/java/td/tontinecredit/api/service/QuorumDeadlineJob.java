package td.tontinecredit.api.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class QuorumDeadlineJob {

    private final PayoutService payoutService;

    // Every 5 minutes. One payout at a time, each in its own transaction.
    @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
    public void run() {
        for (UUID id : payoutService.findStalledIds()) {
            try {
                payoutService.expireOne(id);
            } catch (Exception e) {
                log.error("quorum_expiry_failed distribution={}", id, e);
            }
        }
    }
}