package td.tontinecredit.api.dto.response;

/** The temporary password is shown here once and is never stored in clear. */
public record CreatedAdminResponse(AdminSummaryResponse admin, String temporaryPassword) {}