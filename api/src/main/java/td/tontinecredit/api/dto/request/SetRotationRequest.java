package td.tontinecredit.api.dto.request;

import java.util.List;
import java.util.UUID;

/**
 * Either send "random": true (the system draws the order),
 * or send "memberIds": the full order, first recipient first.
 */
public record SetRotationRequest(List<UUID> memberIds, Boolean random) {}