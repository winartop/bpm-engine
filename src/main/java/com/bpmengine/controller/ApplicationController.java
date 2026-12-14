package com.bpmengine.controller;

import com.bpmengine.dto.ApplicationCreatedResponse;
import com.bpmengine.dto.CreateApplicationRequest;
import com.bpmengine.service.ApplicationService;
import com.bpmengine.service.IdempotencyService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ApplicationController {

    private static final String APPLICATIONS = "/api/v1/applications";

    private final IdempotencyService idempotency;
    private final ApplicationService applications;

    public ApplicationController(IdempotencyService idempotency, ApplicationService applications) {
        this.idempotency = idempotency;
        this.applications = applications;
    }

    @PostMapping(APPLICATIONS)
    ResponseEntity<ApplicationCreatedResponse> submit(@RequestHeader("X-Idempotency-Key") UUID idempotencyKey,
                                                      @Valid @RequestBody CreateApplicationRequest request) {
        var result = idempotency.execute(idempotencyKey, APPLICATIONS, request, ApplicationCreatedResponse.class,
                HttpStatus.ACCEPTED.value(), () -> applications.submit(request));
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
