package td.tontinecredit.api.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import td.tontinecredit.api.dto.request.ProposeVoucherRequest;
import td.tontinecredit.api.dto.request.VouchResponseRequest;
import td.tontinecredit.api.dto.response.VouchStatusResponse;
import td.tontinecredit.api.service.VouchingService;

@RestController
@RequestMapping("/api/v1/groups/{groupId}/vouching")
@RequiredArgsConstructor
public class VouchingController {

    private final VouchingService vouchingService;

    @PostMapping
    public VouchStatusResponse propose(Authentication authentication, @PathVariable UUID groupId,
                                       @Valid @RequestBody ProposeVoucherRequest req) {
        return vouchingService.propose((UUID) authentication.getPrincipal(), groupId, req.voucherId());
    }

    @GetMapping
    public VouchStatusResponse status(Authentication authentication, @PathVariable UUID groupId) {
        return vouchingService.status((UUID) authentication.getPrincipal(), groupId);
    }

    @PostMapping("/respond")
    public VouchStatusResponse respond(Authentication authentication, @PathVariable UUID groupId,
                                       @Valid @RequestBody VouchResponseRequest req) {
        return vouchingService.respond((UUID) authentication.getPrincipal(), groupId, req.accept());
    }

    @PostMapping("/cancel")
    public VouchStatusResponse cancel(Authentication authentication, @PathVariable UUID groupId) {
        return vouchingService.cancel((UUID) authentication.getPrincipal(), groupId);
    }
}
