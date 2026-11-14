package td.tontinecredit.api.service;

public record AuthTokens(String accessToken, String refreshToken,
                         long expiresInSeconds, String role) {}