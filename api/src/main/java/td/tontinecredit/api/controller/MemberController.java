package td.tontinecredit.api.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.response.MemberProfileResponse;
import td.tontinecredit.api.service.MemberService;

@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @GetMapping("/me")
    public MemberProfileResponse me(Authentication authentication) {
        UUID memberId = (UUID) authentication.getPrincipal();
        return memberService.getProfile(memberId);
    }
}