package td.tontinecredit.api.anomaly;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AnomalyConfig {

    @Bean
    @ConfigurationProperties(prefix = "app.anomaly")
    public AnomalyParameters anomalyParameters() {
        return new AnomalyParameters();
    }
}