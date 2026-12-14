package com.bpmengine.dto.application.response;

import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.constant.TriggeredBy;
import java.time.Instant;

public record AuditLogResponse(
  ApplicationStatus previousStatus,
  ApplicationStatus newStatus,
  TriggeredBy triggeredBy,
  String correlationId,
  String remarks,
  Instant createdAt
) {}
