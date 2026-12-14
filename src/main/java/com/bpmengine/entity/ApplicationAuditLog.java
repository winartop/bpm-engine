package com.bpmengine.entity;

import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.constant.TriggeredBy;
import com.bpmengine.utils.UuidV7;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

/** Append-only; previousStatus == newStatus for events without a transition (retry, escalation, SLA). */
@Entity
@Immutable
@Table(name = "application_audit_logs")
public class ApplicationAuditLog {

    @Id
    private UUID id;

    private UUID applicationId;

    @Enumerated(EnumType.STRING)
    private ApplicationStatus previousStatus;

    @Enumerated(EnumType.STRING)
    private ApplicationStatus newStatus;

    @Enumerated(EnumType.STRING)
    private TriggeredBy triggeredBy;

    private String correlationId;
    private String remarks;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    protected ApplicationAuditLog() {
    }

    public static ApplicationAuditLog record(UUID applicationId, ApplicationStatus previousStatus,
                                             ApplicationStatus newStatus, TriggeredBy triggeredBy,
                                             String correlationId, String remarks) {
        ApplicationAuditLog log = new ApplicationAuditLog();
        log.id = UuidV7.generate();
        log.applicationId = applicationId;
        log.previousStatus = previousStatus;
        log.newStatus = newStatus;
        log.triggeredBy = triggeredBy;
        log.correlationId = correlationId;
        log.remarks = remarks;
        return log;
    }

    public UUID getId() { return id; }
    public UUID getApplicationId() { return applicationId; }
    public ApplicationStatus getPreviousStatus() { return previousStatus; }
    public ApplicationStatus getNewStatus() { return newStatus; }
    public TriggeredBy getTriggeredBy() { return triggeredBy; }
    public String getCorrelationId() { return correlationId; }
    public String getRemarks() { return remarks; }
    public Instant getCreatedAt() { return createdAt; }
}
