package com.mka.repository;

import com.mka.entity.PulseAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PulseAuditLogRepository extends JpaRepository<PulseAuditLog, Long> {

    List<PulseAuditLog> findByPulseItemIdOrderByCreatedAtDesc(Long pulseItemId);

    Page<PulseAuditLog> findByPulseItemId(Long pulseItemId, Pageable pageable);

    Page<PulseAuditLog> findByAdminEmail(String adminEmail, Pageable pageable);
}
