package td.tontinecredit.api.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoginResponse(String accessToken, String tokenType,
                            long expiresInSeconds, String role,
                            String refreshToken) {}