package com.bpmengine.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey implements Persistable<IdempotencyKey.Id> {

    @Embeddable
    public record Id(UUID idempotencyKey, String requestPath) implements Serializable {
    }

    @EmbeddedId
    private Id id;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String requestHash;

    private Integer responseStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    private String responseBody;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    // Without Persistable, save() would merge an assigned id and could overwrite a concurrent winner's row.
    @Transient
    private boolean isNew = true;

    protected IdempotencyKey() {
    }

    /** Inserted inside the business transaction; the response is stored before commit. */
    public static IdempotencyKey start(UUID idempotencyKey, String requestPath, String requestHash) {
        IdempotencyKey key = new IdempotencyKey();
        key.id = new Id(idempotencyKey, requestPath);
        key.requestHash = requestHash;
        return key;
    }

    public void complete(int status, String body) {
        responseStatus = status;
        responseBody = body;
    }

    @PostLoad
    @PostPersist
    void markPersisted() {
        isNew = false;
    }

    @Override
    public Id getId() { return id; }

    @Override
    public boolean isNew() { return isNew; }

    public String getRequestHash() { return requestHash; }
    public Integer getResponseStatus() { return responseStatus; }
    public String getResponseBody() { return responseBody; }
    public Instant getCreatedAt() { return createdAt; }
}
