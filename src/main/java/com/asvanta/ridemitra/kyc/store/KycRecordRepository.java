package com.asvanta.ridemitra.kyc.store;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KycRecordRepository extends JpaRepository<KycRecord, String> {

    List<KycRecord> findByUserIdAndStatusOrderByVerifiedAtDesc(String userId, KycRecord.Status status);
}
