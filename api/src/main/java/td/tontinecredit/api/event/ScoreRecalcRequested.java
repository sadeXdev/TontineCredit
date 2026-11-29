package td.tontinecredit.api.event;

import java.util.Set;
import java.util.UUID;

/** Published inside a transaction; the scores are recalculated only after it commits. */
public record ScoreRecalcRequested(Set<UUID> memberIds) {}