package com.bpmengine.repository;

import com.bpmengine.entity.ApplicationAuditLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<ApplicationAuditLog, UUID> {
  List<ApplicationAuditLog> findByApplicationIdOrderByCreatedAtAscIdAsc(UUID applicationId);
}
