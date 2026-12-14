package com.bpmengine.entity;

import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.exception.IllegalStateTransitionException;
import com.bpmengine.utils.UuidV7;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "applications")
public class Application {

    @Id
    private UUID id;

    @Column(updatable = false)
    private String applicationNumber;

    private String processInstanceId;
    private String applicantName;
    private String nationalId;
    private BigDecimal loanAmount;
    private int tenorMonths;

    @Enumerated(EnumType.STRING)
    private ApplicationStatus status;

    private Integer creditScore;
    private int retryCount;
    private Instant slaDeadline;

    @Column(name = "is_sla_breached")
    private boolean slaBreached;

    @Version
    private Long version; // wrapper: null means "new", so save() persists without a SELECT

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    protected Application() {
    }

    public static Application submit(String applicationNumber, String applicantName, String nationalId,
                                     BigDecimal loanAmount, int tenorMonths, Instant slaDeadline) {
        Application app = new Application();
        app.id = UuidV7.generate();
        app.applicationNumber = applicationNumber;
        app.applicantName = applicantName;
        app.nationalId = nationalId;
        app.loanAmount = loanAmount;
        app.tenorMonths = tenorMonths;
        app.slaDeadline = slaDeadline;
        app.status = ApplicationStatus.SUBMITTED;
        return app;
    }

    /** @return the previous status, for the audit log */
    public ApplicationStatus transitionTo(ApplicationStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateTransitionException(status, target);
        }
        ApplicationStatus previous = status;
        status = target;
        return previous;
    }

    /** Manual requeue from the DLQ (US-05); the SLA deadline is intentionally kept. */
    public ApplicationStatus recoverFromDlq() {
        ApplicationStatus previous = transitionTo(ApplicationStatus.SUBMITTED);
        retryCount = 0;
        return previous;
    }

    public void incrementRetryCount() {
        retryCount++;
    }

    public void assignProcessInstance(String processInstanceId) {
        this.processInstanceId = processInstanceId;
    }

    public void recordCreditScore(int creditScore) {
        this.creditScore = creditScore;
    }

    public void markSlaBreached() {
        slaBreached = true;
    }

    public UUID getId() { return id; }
    public String getApplicationNumber() { return applicationNumber; }
    public String getProcessInstanceId() { return processInstanceId; }
    public String getApplicantName() { return applicantName; }
    public String getNationalId() { return nationalId; }
    public BigDecimal getLoanAmount() { return loanAmount; }
    public int getTenorMonths() { return tenorMonths; }
    public ApplicationStatus getStatus() { return status; }
    public Integer getCreditScore() { return creditScore; }
    public int getRetryCount() { return retryCount; }
    public Instant getSlaDeadline() { return slaDeadline; }
    public boolean isSlaBreached() { return slaBreached; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
