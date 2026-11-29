package td.tontinecredit.api.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import td.tontinecredit.api.entity.PlatformSetting;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, String> {}