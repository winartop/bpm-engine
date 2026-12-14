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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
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
}
