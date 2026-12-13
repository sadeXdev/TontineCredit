package td.tontinecredit.api.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.ReportSummaryResponse;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.ScoreReport;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.ScoreReportRepository;
import td.tontinecredit.api.scoring.ScoreParameters;
import td.tontinecredit.api.scoring.ScoreResult;
import td.tontinecredit.api.util.FieldCryptoService;

@Service
public class ScoreReportService {

    private static final int VALID_DAYS = 30;
    private static final int MAX_ACTIVE_REPORTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Created(UUID reportId, byte[] pdf) {}

    private final ScoreReportRepository reportRepository;
    private final MemberRepository memberRepository;
    private final ScoreService scoreService;
    private final ScoreParameters params;
    private final ScorePdfRenderer pdfRenderer;
    private final FieldCryptoService crypto;
    private final String publicBaseUrl;

    public ScoreReportService(ScoreReportRepository reportRepository,
                              MemberRepository memberRepository,
                              ScoreService scoreService,
                              ScoreParameters params,
                              ScorePdfRenderer pdfRenderer,
                              FieldCryptoService crypto,
                              @Value("${app.public-base-url}") String publicBaseUrl) {
        this.reportRepository = reportRepository;
        this.memberRepository = memberRepository;
        this.scoreService = scoreService;
        this.params = params;
        this.pdfRenderer = pdfRenderer;
        this.crypto = crypto;
        this.publicBaseUrl = publicBaseUrl.endsWith("/")
                ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
    }

    @Transactional
    public Created create(UUID memberId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND",
                        "Membre introuvable"));

        LocalDateTime now = LocalDateTime.now();
        if (reportRepository.countByMemberIdAndRevokedAtIsNullAndExpiresAtAfter(memberId, now)
                >= MAX_ACTIVE_REPORTS) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_MANY_ACTIVE_REPORTS",
                    "Vous avez déjà " + MAX_ACTIVE_REPORTS
                    + " rapports actifs. Révoquez-en un avant d'en créer un autre.");
        }

        ScoreResult r = scoreService.compute(member);
        if (r.score() == null || !r.lenderVisible()) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_ENOUGH_HISTORY",
                    "Il faut au moins " + params.getLenderMinCycles()
                    + " cycles qualifiants pour créer un rapport (vous en avez "
                    + r.qualifyingCycles() + ").");
        }

        // The secret link: 256 random bits. Only its fingerprint is stored.
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        ScoreReport report = new ScoreReport();
        report.setMemberId(memberId);
        report.setTokenHash(crypto.hash(token));
        report.setSnapshotScore(r.score());
        report.setSnapshotBand(r.band());
        report.setSnapshotConfidence(r.confidence());
        report.setSnapshotCycles(r.qualifyingCycles());
        report.setIssuedAt(now);
        report.setExpiresAt(now.plusDays(VALID_DAYS));
        reportRepository.save(report);

        byte[] pdf = pdfRenderer.render(member.getFullName(), r.score(), r.band(), r.confidence(),
                r.qualifyingCycles(), report.getIssuedAt(), report.getExpiresAt(),
                publicBaseUrl + "/r/" + token, report.getId());
        return new Created(report.getId(), pdf);
    }

    @Transactional(readOnly = true)
    public List<ReportSummaryResponse> list(UUID memberId) {
        LocalDateTime now = LocalDateTime.now();
        return reportRepository.findByMemberIdOrderByIssuedAtDesc(memberId).stream()
                .map(x -> new ReportSummaryResponse(x.getId(), x.getIssuedAt(), x.getExpiresAt(),
                        x.getRevokedAt() != null, x.getExpiresAt().isBefore(now),
                        x.getSnapshotScore(), x.getViewCount(), x.getLastViewedAt()))
                .toList();
    }

    @Transactional
    public void revoke(UUID memberId, UUID reportId) {
        ScoreReport x = reportRepository.findByIdAndMemberId(reportId, memberId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND",
                        "Rapport introuvable"));
        if (x.getRevokedAt() == null) {
            x.setRevokedAt(LocalDateTime.now());
            reportRepository.save(x);
        }
    }
}