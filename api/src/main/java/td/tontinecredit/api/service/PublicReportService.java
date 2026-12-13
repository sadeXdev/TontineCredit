package td.tontinecredit.api.service;

import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.LenderScoreView;
import td.tontinecredit.api.dto.response.PublicReportResponse;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.ScoreReport;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.ScoreReportRepository;
import td.tontinecredit.api.scoring.ScoreLabels;
import td.tontinecredit.api.util.FieldCryptoService;

@Service
@RequiredArgsConstructor
public class PublicReportService {

    private static final int MAX_REQUESTS_PER_MINUTE_PER_IP = 30;
    private static final int MAX_TOKEN_LENGTH = 64;

    private final ScoreReportRepository reportRepository;
    private final MemberRepository memberRepository;
    private final ScoreService scoreService;
    private final FieldCryptoService crypto;
    private final StringRedisTemplate redis;

    @Transactional
    public PublicReportResponse view(String token, String ip) {
        limitByIp(ip);

        if (token == null || token.length() > MAX_TOKEN_LENGTH) {
            throw notFound();
        }
        ScoreReport report = reportRepository.findByTokenHash(crypto.hash(token))
                .orElseThrow(this::notFound);

        LocalDateTime now = LocalDateTime.now();
        if (report.getRevokedAt() != null) {
            throw new ApiException(HttpStatus.GONE, "REPORT_REVOKED",
                    "Ce rapport a été révoqué par son titulaire.");
        }
        if (report.getExpiresAt().isBefore(now)) {
            throw new ApiException(HttpStatus.GONE, "REPORT_EXPIRED",
                    "Ce rapport a expiré. Demandez-en un nouveau au titulaire.");
        }

        Member member = memberRepository.findById(report.getMemberId()).orElseThrow(this::notFound);
        LenderScoreView live = scoreService.lenderView(member.getId());

        reportRepository.recordView(report.getId(), now);

        return new PublicReportResponse(
                member.getFullName(),
                live.visible() ? live.score() : null,
                live.visible() ? live.band() : null,
                live.visible() ? ScoreLabels.band(live.band()) : null,
                ScoreLabels.confidence(live.confidence()),
                live.qualifyingCycles(),
                now,
                report.getSnapshotScore(),
                report.getSnapshotBand(),
                report.getIssuedAt(),
                report.getExpiresAt());
    }

    private void limitByIp(String ip) {
        String key = "public:report:ip:" + ip;
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) {
            redis.expire(key, Duration.ofMinutes(1));
        }
        if (n != null && n > MAX_REQUESTS_PER_MINUTE_PER_IP) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Trop de requêtes. Réessayez dans une minute.");
        }
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND", "Rapport introuvable.");
    }
}