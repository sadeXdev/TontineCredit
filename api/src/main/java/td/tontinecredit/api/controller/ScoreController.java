package td.tontinecredit.api.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.response.ScoreResponse;
import td.tontinecredit.api.scoring.ScoreTips;
import td.tontinecredit.api.service.ScoreService;

@RestController
@RequestMapping("/api/v1/members/me/score")
@RequiredArgsConstructor
public class ScoreController {

    private final ScoreService scoreService;

    @GetMapping
    @PreAuthorize("hasRole('MEMBER')")
    public ScoreResponse myScore(Authentication authentication,
                                 @RequestParam(required = false) String lang,
                                 @RequestHeader(value = "Accept-Language", required = false) String acceptLanguage) {
        return scoreService.myScore((UUID) authentication.getPrincipal(),
                ScoreTips.resolve(lang, acceptLanguage));
    }
}