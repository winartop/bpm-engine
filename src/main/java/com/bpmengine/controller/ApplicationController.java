package com.bpmengine.controller;

import com.bpmengine.constant.ApiPathConstants;
import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.dto.application.request.CreateApplicationRequest;
import com.bpmengine.dto.application.response.ApplicationCreatedResponse;
import com.bpmengine.dto.application.response.ApplicationResponse;
import com.bpmengine.dto.common.response.PageResponse;
import com.bpmengine.service.ApplicationService;
import com.bpmengine.service.IdempotencyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPathConstants.APPLICATIONS)
@RequiredArgsConstructor
public class ApplicationController {

  private final IdempotencyService idempotency;
  private final ApplicationService applications;

  @PostMapping
  ResponseEntity<ApplicationCreatedResponse> submit(
    @RequestHeader("X-Idempotency-Key") UUID idempotencyKey,
    @Valid @RequestBody CreateApplicationRequest request
  ) {
    var result = idempotency.execute(
      idempotencyKey,
      ApiPathConstants.APPLICATIONS,
      request,
      ApplicationCreatedResponse.class,
      HttpStatus.ACCEPTED.value(),
      () -> applications.submit(request)
    );
    return ResponseEntity.status(result.status()).body(result.body());
  }

  @GetMapping(ApiPathConstants.BY_ID)
  ApplicationResponse find(@PathVariable UUID id) {
    return applications.find(id);
  }

  @GetMapping
  PageResponse<ApplicationResponse> list(
    @RequestParam(required = false) ApplicationStatus status,
    @RequestParam(required = false) Boolean isSlaBreached,
    // the upper bound keeps page * size within an int offset
    @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
  ) {
    return applications.list(status, isSlaBreached, page, size);
  }
}
