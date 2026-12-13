package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.dto.response.PendingMfiResponse;
import td.tontinecredit.api.entity.Mfi;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MfiRepository;

@Service
@RequiredArgsConstructor
public class MfiAdminService {

    private static final int MAX_PAGE_SIZE = 100;

    private final MfiRepository mfiRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PagedResponse<PendingMfiResponse> listPending(int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Mfi> result = mfiRepository.findByStatusOrderByCreatedAtAsc(
                "pending", PageRequest.of(safePage - 1, safeSize));
        return new PagedResponse<>(
                result.getContent().stream()
                        .map(m -> new PendingMfiResponse(m.getId(), m.getInstitutionName(),
                                m.getLicenseNumber(), m.getContactName(), m.getEmail(),
                                m.getPhoneNumber(), m.getCreatedAt()))
                        .toList(),
                safePage, safeSize, result.getTotalPages(), result.getTotalElements());
    }

    @Transactional
    public void approve(UUID adminId, UUID mfiId, String note) {
        decide(adminId, mfiId, "approved", "APPROVED_MFI",
                (note == null || note.isBlank()) ? "Approuvé" : note.trim());
    }

    @Transactional
    public void reject(UUID adminId, UUID mfiId, String note) {
        if (note == null || note.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOTE_REQUIRED",
                    "Un motif est obligatoire pour refuser une demande.");
        }
        decide(adminId, mfiId, "rejected", "REJECTED_MFI", note.trim());
    }

    private void decide(UUID adminId, UUID mfiId, String newStatus, String action, String note) {
        Mfi m = mfiRepository.findByIdForUpdate(mfiId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MFI_NOT_FOUND",
                        "Institution introuvable"));
        if (!"pending".equals(m.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "MFI_ALREADY_DECIDED",
                    "Cette demande a déjà été traitée.");
        }
        m.setStatus(newStatus);
        m.setDecidedBy(adminId);
        m.setDecidedAt(LocalDateTime.now());
        m.setDecisionNote(note);
        mfiRepository.save(m);
        auditService.record(adminId, action, "MFI", mfiId,
                m.getInstitutionName() + " (" + m.getLicenseNumber() + ") : " + note);
    }

    @Transactional
    public void suspend(UUID adminId, UUID mfiId, String note) {
        if (note == null || note.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOTE_REQUIRED",
                    "Un motif est obligatoire pour suspendre une institution.");
        }
        Mfi m = mfiRepository.findByIdForUpdate(mfiId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MFI_NOT_FOUND",
                        "Institution introuvable"));
        if (!"approved".equals(m.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "MFI_NOT_APPROVED",
                    "Seule une institution approuvée peut être suspendue.");
        }
        m.setStatus("suspended");
        m.setDecidedBy(adminId);
        m.setDecidedAt(LocalDateTime.now());
        m.setDecisionNote(note.trim());
        mfiRepository.save(m);
        auditService.record(adminId, "SUSPENDED_MFI", "MFI", mfiId,
                m.getInstitutionName() + " (" + m.getLicenseNumber() + ") : " + note.trim());
    }
}