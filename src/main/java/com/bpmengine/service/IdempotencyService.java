package com.bpmengine.service;

import com.bpmengine.entity.IdempotencyKey;
import com.bpmengine.exception.IdempotencyKeyReuseException;
import com.bpmengine.repository.IdempotencyKeyRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a write action at most once per (key, path). This class owns the transaction: the key row and the
 * business changes commit or roll back together (TRD §6.3).
 */
@Service
public class IdempotencyService {

    public record Result<T>(int status, T body) {
    }

    private final IdempotencyKeyRepository keys;
    private final TransactionTemplate transaction;
    private final ObjectMapper json;

    public IdempotencyService(IdempotencyKeyRepository keys, TransactionTemplate transaction, ObjectMapper json) {
        this.keys = keys;
        this.transaction = transaction;
        this.json = json;
    }

    public <T> Result<T> execute(UUID key, String requestPath, Object request, Class<T> responseType,
                                 int successStatus, Supplier<T> action) {
        IdempotencyKey.Id id = new IdempotencyKey.Id(key, requestPath);
        String hash = sha256(write(request));
        Optional<IdempotencyKey> stored = keys.findById(id);
        if (stored.isPresent()) {
            return replay(stored.get(), hash, responseType);
        }
        try {
            return transaction.execute(tx -> {
                IdempotencyKey row = IdempotencyKey.start(key, requestPath, hash);
                // Flush first: a parallel request with the same key blocks here, before any side effect.
                keys.saveAndFlush(row);
                T body = action.get();
                row.complete(successStatus, write(body));
                return new Result<>(successStatus, body);
            });
        } catch (DataIntegrityViolationException e) {
            // Outside the rolled-back transaction: if another request won the key, replay its response.
            return replay(keys.findById(id).orElseThrow(() -> e), hash, responseType);
        }
    }

    private <T> Result<T> replay(IdempotencyKey row, String hash, Class<T> responseType) {
        if (!row.getRequestHash().equals(hash)) {
            throw new IdempotencyKeyReuseException(row.getId().idempotencyKey());
        }
        try {
            return new Result<>(row.getResponseStatus(), json.readValue(row.getResponseBody(), responseType));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored idempotent response is unreadable", e);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize " + value.getClass().getSimpleName(), e);
        }
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
