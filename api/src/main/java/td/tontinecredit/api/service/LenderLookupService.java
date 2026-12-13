package td.tontinecredit.api.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.LookupRequest;
import td.tontinecredit.api.dto.response.LenderScoreView;
import td.tontinecredit.api.dto.response.LookupResponse;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.Mfi;
import td.tontinecredit.api.entity.MfiAccessLog;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.MfiAccessLogRepository;
import td.tontinecredit.api.repository.MfiRepository;
import td.tontinecredit.api.util.FieldCryptoService;

@Slf4j
@Service
@RequiredArgsConstructor
public class LenderLookupService {

    private static final ZoneId CHAD = ZoneId.of("Africa/Ndjamena");
    private static final int DAILY_LIMIT_PER_MFI = 200;
    private static final int CODES_PER_MEMBER_PER_HOUR = 3;
    private static final int MAX_CODE_ATTEMPTS = 3;
    private static final int SESSION_SECONDS = 600;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final Map<String, String> PURPOSE_LABELS = Map.of(
            "personal_loan", "crédit personnel",
            "business_loan", "crédit professionnel",
            "agricultural_loan", "crédit agricole",
            "other", "autre motif");

    private final MfiRepository mfiRepository;
    private final MemberRepository memberRepository;
    private final MfiAccessLogRepository accessLogRepository;
    private final ScoreService scoreService;
    private final FieldCryptoService crypto;
    private final SmsService sms;
    private final StringRedisTemplate redis;
    private final AnomalyFlagWriter anomalyFlagWriter;

    // ---------------------------------------------------------------
    // Step 1: the lender types the phone number, the purpose and the loan reference
    // ---------------------------------------------------------------
    @Transactional
    public LookupResponse lookup(UUID mfiId, LookupRequest req) {
        Mfi mfi = approvedMfi(mfiId);
        enforceDailyLimit(mfi);

        String ref = req.loanReference().trim();
        Member member = memberRepository.findByPhoneHash(crypto.hash(req.phoneNumber().trim()))
                .orElse(null);

        // Path A: the member allowed partner MFIs to view the score
        if (member != null && member.isLenderConsent()) {
            return ready(mfi, member, "consent", req.purpose(), ref);
        }

        // Path B: a code goes to the member's phone. An unknown number gets the same answer.
        UUID lookupId = UUID.randomUUID();
        String code = null;
        if (member != null && codeAllowed(member)) {
            code = String.format("%06d", RANDOM.nextInt(1_000_000));
            sendCode(mfi, member, code, req.purpose());
        }

        Map<String, String> session = new HashMap<>();
        session.put("mfiId", mfiId.toString());
        session.put("memberId", member == null ? "" : member.getId().toString());
        session.put("codeHash", code == null ? "" : crypto.hash(code));
        session.put("purpose", req.purpose());
        session.put("ref", ref);
        String key = sessionKey(lookupId);
        redis.opsForHash().putAll(key, session);
        redis.expire(key, Duration.ofSeconds(SESSION_SECONDS));

        return new LookupResponse("code_sent", lookupId, SESSION_SECONDS, null);
    }

    // ---------------------------------------------------------------
    // Step 2 (path B only): the member reads the code out loud, the lender types it
    // ---------------------------------------------------------------
    @Transactional
    public LookupResponse verify(UUID mfiId, UUID lookupId, String code) {
        Mfi mfi = approvedMfi(mfiId);
        String key = sessionKey(lookupId);

        Map<Object, Object> s = redis.opsForHash().entries(key);
        if (s.isEmpty() || !mfiId.toString().equals(s.get("mfiId"))) {
            throw invalidCode();
        }

        Long attempts = redis.opsForHash().increment(key, "attempts", 1);
        if (attempts != null && attempts > MAX_CODE_ATTEMPTS) {
            redis.delete(key);
            throw invalidCode();
        }

        String storedHash = (String) s.get("codeHash");
        String memberId = (String) s.get("memberId");
        boolean ok = !storedHash.isEmpty() && !memberId.isEmpty()
                && MessageDigest.isEqual(storedHash.getBytes(StandardCharsets.UTF_8),
                        crypto.hash(code.trim()).getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw invalidCode();
        }

        redis.delete(key);   // a code works once
        Member member = memberRepository.findById(UUID.fromString(memberId))
                .orElseThrow(this::invalidCode);
        return ready(mfi, member, "code", (String) s.get("purpose"), (String) s.get("ref"));
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private LookupResponse ready(Mfi mfi, Member member, String path, String purpose, String ref) {
        LenderScoreView view = scoreService.lenderView(member.getId());

        MfiAccessLog entry = new MfiAccessLog();
        entry.setMfiId(mfi.getId());
        entry.setMemberId(member.getId());
        entry.setAccessPath(path);
        entry.setPurpose(purpose);
        entry.setLoanReference(ref);
        entry.setScoreVisible(view.visible());
        entry.setScoreShown(view.visible() ? view.score() : null);
        accessLogRepository.save(entry);

        // The member is told after every lookup. A failed SMS never blocks the lookup.
        try {
            sms.send(crypto.decrypt(member.getPhoneNumber()),
                    "TontineCredit : " + mfi.getInstitutionName() + " a consulté votre score ("
                    + PURPOSE_LABELS.getOrDefault(purpose, purpose) + ", réf. " + ref
                    + "). Ce n'était pas vous ? Désactivez l'accès dans l'application.");
        } catch (Exception e) {
            log.warn("Could not notify member {} of a lender lookup", member.getId(), e);
        }
        return new LookupResponse("ready", null, null, view);
    }

    private void sendCode(Mfi mfi, Member member, String code, String purpose) {
        try {
            sms.send(crypto.decrypt(member.getPhoneNumber()),
                    "TontineCredit : " + mfi.getInstitutionName() + " demande à voir votre score ("
                    + PURPOSE_LABELS.getOrDefault(purpose, purpose) + "). Code : " + code
                    + ". Ne le donnez que si vous êtes avec cet établissement.");
        } catch (Exception e) {
            log.warn("Could not send lender code to member {}", member.getId(), e);
        }
    }

    private boolean codeAllowed(Member member) {
        String key = "lender:code:member:" + member.getId();
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) {
            redis.expire(key, Duration.ofHours(1));
        }
        return n != null && n <= CODES_PER_MEMBER_PER_HOUR;
    }

    private void enforceDailyLimit(Mfi mfi) {
        String key = "lender:daily:" + mfi.getId() + ":" + LocalDate.now(CHAD);
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) {
            redis.expire(key, Duration.ofDays(2));
        }
        if (n != null && n > DAILY_LIMIT_PER_MFI) {
            log.warn("MFI {} ({}) reached the daily lookup limit", mfi.getId(), mfi.getInstitutionName());
            try {
                anomalyFlagWriter.raise("LOOKUP_BURST", "mfi", mfi.getId(),
                        "A atteint la limite de " + DAILY_LIMIT_PER_MFI + " consultations par jour.");
            } catch (Exception e) {
                log.warn("Could not raise the lookup flag for MFI {}", mfi.getId(), e);
            }
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DAILY_LIMIT_REACHED",
                    "Limite quotidienne de consultations atteinte.");
        }
    }

    // The token lives 15 minutes, so the database decides, not the token
    private Mfi approvedMfi(UUID mfiId) {
        Mfi mfi = mfiRepository.findById(mfiId)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "MFI_NOT_APPROVED",
                        "Accès refusé."));
        if (!"approved".equals(mfi.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "MFI_NOT_APPROVED", "Accès refusé.");
        }
        return mfi;
    }

    private String sessionKey(UUID lookupId) {
        return "lender:lookup:" + lookupId;
    }

    private ApiException invalidCode() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CODE", "Code incorrect ou expiré.");
    }
}