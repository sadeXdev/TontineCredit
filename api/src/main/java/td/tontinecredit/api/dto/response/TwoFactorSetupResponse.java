package td.tontinecredit.api.dto.response;

/** The secret to type into the authenticator app, and the link a QR code would hold. */
public record TwoFactorSetupResponse(String secret, String otpauthUri) {}