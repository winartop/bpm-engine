package com.bpmengine.exception;

import java.util.UUID;

public class IdempotencyKeyReuseException extends RuntimeException {

    public IdempotencyKeyReuseException(UUID idempotencyKey) {
        super("Idempotency key " + idempotencyKey + " was already used with a different request body");
    }
}
