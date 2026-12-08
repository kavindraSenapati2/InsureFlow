package com.insureflow.policy.repository;

import com.insureflow.policy.domain.PolicyEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PolicyRepository extends JpaRepository<PolicyEntity, Long> {
    List<PolicyEntity> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
    List<PolicyEntity> findAllByOrderByCreatedAtDesc();
    Optional<PolicyEntity> findByPolicyNumber(String policyNumber);
    boolean existsByPolicyNumber(String policyNumber);
}
