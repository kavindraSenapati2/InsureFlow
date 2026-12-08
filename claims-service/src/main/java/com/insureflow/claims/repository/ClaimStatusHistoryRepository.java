package com.insureflow.claims.repository;

import com.insureflow.claims.domain.ClaimStatusHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ClaimStatusHistoryRepository extends JpaRepository<ClaimStatusHistoryEntity, Long> {
    List<ClaimStatusHistoryEntity> findByClaimIdOrderByChangedAtAsc(Long claimId);
}
