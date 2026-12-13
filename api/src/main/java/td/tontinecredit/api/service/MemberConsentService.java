package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.AccessLogEntryResponse;
import td.tontinecredit.api.dto.response.ConsentResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.Mfi;
import td.tontinecredit.api.entity.MfiAccessLog;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.MfiAccessLogRepository;
import td.tontinecredit.api.repository.MfiRepository;

@Service
@RequiredArgsConstructor
public class MemberConsentService {

    private static final int MAX_PAGE_SIZE = 100;

    private final MemberRepository memberRepository;
    private final MfiAccessLogRepository accessLogRepository;
    private final MfiRepository mfiRepository;

    @Transactional(readOnly = true)
    public ConsentResponse get(UUID memberId) {
        Member m = find(memberId);
        return new ConsentResponse(m.isLenderConsent(), m.getLenderConsentAt());
    }

    @Transactional
    public ConsentResponse set(UUID memberId, boolean enabled) {
        Member m = find(memberId);
        if (m.isLenderConsent() != enabled) {
            m.setLenderConsent(enabled);
            m.setLenderConsentAt(LocalDateTime.now());
            memberRepository.save(m);
        }
        return new ConsentResponse(m.isLenderConsent(), m.getLenderConsentAt());
    }

    @Transactional(readOnly = true)
    public PagedResponse<AccessLogEntryResponse> accessLog(UUID memberId, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<MfiAccessLog> result = accessLogRepository
                .findByMemberIdOrderByCreatedAtDesc(memberId, PageRequest.of(safePage - 1, safeSize));

        Map<UUID, String> names = mfiRepository
                .findAllById(result.getContent().stream().map(MfiAccessLog::getMfiId).distinct().toList())
                .stream().collect(Collectors.toMap(Mfi::getId, Mfi::getInstitutionName));

        List<AccessLogEntryResponse> items = result.getContent().stream()
                .map(e -> new AccessLogEntryResponse(names.getOrDefault(e.getMfiId(), "?"),
                        e.getPurpose(), e.getLoanReference(), e.getAccessPath(),
                        e.isScoreVisible(), e.getCreatedAt()))
                .toList();
        return new PagedResponse<>(items, safePage, safeSize,
                result.getTotalPages(), result.getTotalElements());
    }

    private Member find(UUID memberId) {
        return memberRepository.findById(memberId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND",
                        "Membre introuvable"));
    }
}