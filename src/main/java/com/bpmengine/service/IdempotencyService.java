package com.bpmengine.service;

import java.util.UUID;
import java.util.function.Supplier;

/** Runs a write action at most once per (key, path), in one transaction with the key row (TRD §6.3). */
public interface IdempotencyService {
  record Result<T>(int status, T body) {}

  <T> Result<T> execute(
    UUID key,
    String requestPath,
    Object request,
    Class<T> responseType,
    int successStatus,
    Supplier<T> action
  );
}
