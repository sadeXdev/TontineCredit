package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.anomaly.AnomalyParameters;
import td.tontinecredit.api.entity.AnomalyFlag;
import td.tontinecredit.api.repository.AnomalyFlagRepository;

@Service
@RequiredArgsConstructor
public class AnomalyFlagWriter {

    private final AnomalyFlagRepository repository;
    private final AnomalyParameters params;

    /** Returns true if a new flag was raised, false if one is open or was raised recently. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean raise(String kind, String subjectType, UUID subjectId, String reason) {
        if (repository.existsByKindAndSubjectIdAndStatus(kind, subjectId, "open")
                || repository.existsByKindAndSubjectIdAndCreatedAtAfter(
                        kind, subjectId, LocalDateTime.now().minusDays(params.getCooldownDays()))) {
            return false;
        }
        AnomalyFlag f = new AnomalyFlag();
        f.setKind(kind);
        f.setSubjectType(subjectType);
        f.setSubjectId(subjectId);
        f.setReason(reason);
        repository.save(f);
        return true;
    }
}