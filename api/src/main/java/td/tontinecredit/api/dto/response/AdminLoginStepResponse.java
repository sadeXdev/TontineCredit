package td.tontinecredit.api.dto.response;

/** status: "2fa_required" or "2fa_setup_required". */
public record AdminLoginStepResponse(String status, String challengeId) {}