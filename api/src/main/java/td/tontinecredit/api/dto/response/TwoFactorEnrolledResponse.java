package td.tontinecredit.api.dto.response;

import java.util.List;

/** The recovery codes are shown once, here, and never again. */
public record TwoFactorEnrolledResponse(LoginResponse login, List<String> recoveryCodes) {}