package com.bpmengine.dto;

import com.bpmengine.constant.ApplicationStatus;
import java.time.Instant;
import java.util.UUID;

public record ApplicationCreatedResponse(UUID applicationId, String applicationNumber, String processInstanceId,
                                         ApplicationStatus status, Instant slaDeadline) {
}
