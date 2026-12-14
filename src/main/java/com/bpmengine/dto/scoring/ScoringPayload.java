package com.bpmengine.dto.scoring;

import java.util.UUID;

public record ScoringPayload(
  UUID applicationId,
  String applicationNumber,
  String processInstanceId,
  int retryCount,
  String correlationId
) {}
