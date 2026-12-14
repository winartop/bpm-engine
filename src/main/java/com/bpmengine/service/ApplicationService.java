package com.bpmengine.service;

import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.dto.application.request.CreateApplicationRequest;
import com.bpmengine.dto.application.response.ApplicationCreatedResponse;
import com.bpmengine.dto.application.response.ApplicationResponse;
import com.bpmengine.dto.common.response.PageResponse;
import java.util.UUID;

public interface ApplicationService {
  /** Must run inside the idempotency transaction, so application, process, outbox and audit are atomic. */
  ApplicationCreatedResponse submit(CreateApplicationRequest request);

  ApplicationResponse find(UUID applicationId);

  PageResponse<ApplicationResponse> list(ApplicationStatus status, Boolean slaBreached, int page, int size);
}
