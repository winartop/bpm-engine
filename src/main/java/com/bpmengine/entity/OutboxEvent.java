package com.bpmengine.entity;

import com.bpmengine.constant.EventType;
import com.bpmengine.constant.OutboxStatus;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    private static final String AGGREGATE_TYPE = "APPLICATION";

    @Id
    private UUID id;

    private UUID aggregateId;
    private String aggregateType;

    @Enumerated(EnumType.STRING)
    private EventType eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;

    @Enumerated(EnumType.STRING)
    private OutboxStatus status;

    private int publishAttempts;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    private Instant publishedAt;

    protected OutboxEvent() {
    }

    public static OutboxEvent pending(UUID applicationId, EventType eventType, String payloadJson) {
        OutboxEvent event = new OutboxEvent();
        event.id = UuidV7.generate();
        event.aggregateId = applicationId;
        event.aggregateType = AGGREGATE_TYPE;
        event.eventType = eventType;
        event.payload = payloadJson;
        event.status = OutboxStatus.PENDING;
        return event;
    }

    public UUID getId() { return id; }
    public UUID getAggregateId() { return aggregateId; }
    public String getAggregateType() { return aggregateType; }
    public EventType getEventType() { return eventType; }
    public String getPayload() { return payload; }
    public OutboxStatus getStatus() { return status; }
    public int getPublishAttempts() { return publishAttempts; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPublishedAt() { return publishedAt; }
}
