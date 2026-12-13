package td.tontinecredit.api.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.RegisterRequest;
import td.tontinecredit.api.dto.response.MemberProfileResponse;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.util.FieldCryptoService;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberRepository memberRepository;
    private final FieldCryptoService crypto;
    private final OtpService otpService;
    private final PasswordEncoder passwordEncoder;
    private final PhoneInvitationService phoneInvitationService;

    @Transactional
    public MemberProfileResponse register(RegisterRequest req) {
        String phone = req.phoneNumber().trim();
        String nationalId = normalizeNationalId(req.nationalId());

        // 1. Check the SMS code first: proves the person owns this phone number
        otpService.verifyRegistrationOtp(phone, req.otp());

        // 2. Make fingerprints so we can check duplicates without reading data
        String phoneHash = crypto.hash(phone);
        String nidHash = crypto.hash(nationalId);

        if (memberRepository.existsByPhoneHash(phoneHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_TAKEN",
                    "Ce numéro est déjà associé à un compte");
        }
        if (memberRepository.existsByNationalIdHash(nidHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_ID_TAKEN",
                    "Cette pièce d'identité est déjà associée à un compte");
        }

        // 3. Build the member: lock sensitive fields, hash the password
        Member m = new Member();
        m.setFullName(req.fullName().trim());
        m.setNationalId(crypto.encrypt(nationalId));
        m.setNationalIdHash(nidHash);
        m.setPhoneNumber(crypto.encrypt(phone));
        m.setPhoneHash(phoneHash);
        m.setPasswordHash(passwordEncoder.encode(req.password()));
        m.setDateOfBirth(req.dateOfBirth());
        m.setRegion(req.region());
        m.setDeviceFingerprint(req.deviceFingerprint());

        // 4. Save it in PostgreSQL
        memberRepository.save(m);

        // Invitations that were waiting for this phone number now appear in the new member's list
        phoneInvitationService.convertForNewMember(m);

        // 5. Answer with safe fields only
        return new MemberProfileResponse(m.getId(), m.getFullName(), m.getRegion(),
                m.getCreditScore(), m.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public MemberProfileResponse getProfile(UUID memberId) {
        Member m = memberRepository.findById(memberId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND",
                        "Membre introuvable"));
        return new MemberProfileResponse(m.getId(), m.getFullName(), m.getRegion(),
                m.getCreditScore(), m.getCreatedAt());
    }

    private String normalizeNationalId(String raw) {
        return raw.trim().toUpperCase().replace(" ", "").replace("-", "");
    }
}