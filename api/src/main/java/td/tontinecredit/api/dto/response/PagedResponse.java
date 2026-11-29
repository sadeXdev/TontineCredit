package td.tontinecredit.api.dto.response;

import java.util.List;

public record PagedResponse<T>(List<T> data, int page, int pageSize,
                               int totalPages, long totalElements) {}