package td.tontinecredit.api.scoring;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ScoreConfig {

    // Reads "app.score.*" from application.yml, field by field. Missing values keep their default.
    @Bean
    @ConfigurationProperties(prefix = "app.score")
    public ScoreParameters scoreParameters() {
        return new ScoreParameters();
    }

    @Bean
    public ScoreEngine scoreEngine(ScoreParameters parameters) {
        return new ScoreEngine(parameters);
    }
}