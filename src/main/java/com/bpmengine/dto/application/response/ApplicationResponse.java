package com.bpmengine.dto.application.response;

import com.bpmengine.constant.ApplicationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Detail view; list items are the same shape with {@code auditLogs} left out. */
public record ApplicationResponse(
  UUID applicationId,
  String applicationNumber,
  String processInstanceId,
  String currentActivityId,
  String applicantName,
  String nationalId,
  BigDecimal loanAmount,
  int tenorMonths,
  ApplicationStatus status,
  Integer creditScore,
  int retryCount,
  Instant slaDeadline,
  boolean isSlaBreached,
  Instant createdAt,
  @JsonInclude(JsonInclude.Include.NON_NULL) List<AuditLogResponse> auditLogs
) {}
