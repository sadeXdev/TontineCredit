package td.tontinecredit.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import td.tontinecredit.api.dto.response.PublicReportResponse;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.scoring.ScoreLabels;
import td.tontinecredit.api.service.PublicReportService;

@RestController
@RequiredArgsConstructor
public class PublicReportController {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final String PAGE = """
            <!DOCTYPE html>
            <html lang="fr"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <meta name="robots" content="noindex">
            <title>TontineCredit - Vérification de score</title>
            <style>
            body{font-family:Arial,Helvetica,sans-serif;margin:0;padding:24px 16px;background:#fff;color:#111}
            main{max-width:480px;margin:0 auto}
            h1{font-size:18px;margin:0 0 20px}
            .label{font-size:12px;color:#555;margin:16px 0 2px}
            .name{font-size:18px;font-weight:bold}
            .score{font-size:56px;font-weight:bold;margin:4px 0}
            .box{border:1px solid #111;padding:12px;margin-top:20px;font-size:14px}
            .small{font-size:12px;color:#555;margin-top:24px}
            </style></head><body><main>
            <h1>TontineCredit · Vérification de score</h1>
            {{body}}
            <p class="small">Ce document n'est pas une garantie de crédit.</p>
            </main></body></html>
            """;

    private final PublicReportService reportService;

    @GetMapping("/api/v1/public/reports/{token}")
    public ResponseEntity<PublicReportResponse> json(@PathVariable String token,
                                                     HttpServletRequest http) {
        PublicReportResponse r = reportService.view(token, http.getRemoteAddr());
        return secured(ResponseEntity.ok()).body(r);
    }

    @GetMapping(value = "/r/{token}", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> page(@PathVariable String token, HttpServletRequest http) {
        try {
            PublicReportResponse r = reportService.view(token, http.getRemoteAddr());
            return secured(ResponseEntity.ok()).body(PAGE.replace("{{body}}", successBody(r)));
        } catch (ApiException e) {
            String body = "<div class=\"box\">" + HtmlUtils.htmlEscape(e.getMessage()) + "</div>";
            return secured(ResponseEntity.status(e.getStatus())).body(PAGE.replace("{{body}}", body));
        }
    }

    private String successBody(PublicReportResponse r) {
        StringBuilder b = new StringBuilder();
        b.append("<div class=\"label\">Titulaire</div><div class=\"name\">")
         .append(HtmlUtils.htmlEscape(r.holderName())).append("</div>");

        if (r.liveScore() != null) {
            b.append("<div class=\"label\">Score actuel (vérifié le ")
             .append(r.checkedAt().format(DATE_TIME)).append(")</div>")
             .append("<div class=\"score\">").append(r.liveScore()).append(" / 850</div>")
             .append("<div>Niveau : ").append(HtmlUtils.htmlEscape(r.liveBandLabel()))
             .append(" · Fiabilité : ").append(HtmlUtils.htmlEscape(r.liveConfidenceLabel()))
             .append(" · Cycles qualifiants : ").append(r.qualifyingCycles()).append("</div>");
        } else {
            b.append("<div class=\"box\">Le score actuel n'est pas disponible.</div>");
        }

        b.append("<div class=\"box\">Score sur le rapport imprimé : <b>").append(r.printedScore())
         .append("</b> (calculé le ").append(r.issuedAt().format(DATE_TIME)).append(").<br>")
         .append("Ce lien est valable jusqu'au ").append(r.expiresAt().format(DATE)).append(".</div>");
        return b.toString();
    }

    private <T extends ResponseEntity.HeadersBuilder<T>> T secured(T builder) {
        return builder
                .cacheControl(CacheControl.noStore())
                .header("X-Robots-Tag", "noindex, nofollow")
                .header("Referrer-Policy", "no-referrer")
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'");
    }
}