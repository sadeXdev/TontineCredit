package td.tontinecredit.api.service;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AnomalyScanJob {

    private final AnomalyService anomalyService;

    // Every hour at minute 15. Single instance only, like the quorum job.
    @Scheduled(cron = "0 15 * * * *", zone = "Africa/Ndjamena")
    public void run() {
        try {
            Map<String, Integer> raised = anomalyService.scan();
            log.info("Anomaly scan finished: {}", raised);
        } catch (Exception e) {
            log.error("Anomaly scan failed", e);
        }
    }
}