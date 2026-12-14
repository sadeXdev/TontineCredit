package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.fasterxml.jackson.annotation.JsonProperty;

public record PostAnnouncementRequest(@NotBlank @Size(max = 120) String title,
                                      @NotBlank @Size(max = 2000) String body,
                                      @JsonProperty("notify") boolean notifyMembers) {}