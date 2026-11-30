package td.tontinecredit.api.service;

import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.RegisterMfiRequest;
import td.tontinecredit.api.dto.response.MfiProfileResponse;
import td.tontinecredit.api.entity.Mfi;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MfiRepository;

@Service
@RequiredArgsConstructor
public class MfiService {

    private static final int MAX_REGISTRATIONS_PER_IP_PER_HOUR = 5;

    private final MfiRepository mfiRepository;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redis;

    @Transactional
    public void register(RegisterMfiRequest req, String ip) {
        String rateKey = "mfi:register:ip:" + ip;
        Long count = redis.opsForValue().increment(rateKey);
        if (count != null && count == 1L) {
            redis.expire(rateKey, Duration.ofHours(1));
        }
        if (count != null && count > MAX_REGISTRATIONS_PER_IP_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Trop de demandes. Réessayez plus tard.");
        }

        String email = req.email().trim().toLowerCase();
        String license = req.licenseNumber().trim().toUpperCase();

        // Already known: do nothing, and answer exactly as for a new request
        if (mfiRepository.existsByEmail(email) || mfiRepository.existsByLicenseNumber(license)) {
            return;
        }

        Mfi m = new Mfi();
        m.setInstitutionName(req.institutionName().trim());
        m.setLicenseNumber(license);
        m.setContactName(req.contactName().trim());
        m.setEmail(email);
        m.setPhoneNumber(req.phoneNumber().trim());
        m.setPasswordHash(passwordEncoder.encode(req.password()));
        mfiRepository.save(m);
    }

    @Transactional(readOnly = true)
    public MfiProfileResponse profile(UUID mfiId) {
        Mfi m = mfiRepository.findById(mfiId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MFI_NOT_FOUND",
                        "Institution introuvable"));
        return new MfiProfileResponse(m.getId(), m.getInstitutionName(), m.getLicenseNumber(),
                m.getContactName(), m.getEmail(), m.getStatus());
    }
}