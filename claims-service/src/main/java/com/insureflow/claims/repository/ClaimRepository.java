package com.insureflow.claims.repository;

import com.insureflow.claims.domain.ClaimEntity;
import com.insureflow.claims.domain.ClaimStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ClaimRepository extends JpaRepository<ClaimEntity, Long> {
    List<ClaimEntity> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
    List<ClaimEntity> findByCustomerIdAndStatusOrderByCreatedAtDesc(Long customerId, ClaimStatus status);
    List<ClaimEntity> findAllByOrderByCreatedAtDesc();
    List<ClaimEntity> findByStatusOrderByCreatedAtDesc(ClaimStatus status);
    boolean existsByClaimNumber(String claimNumber);
}
