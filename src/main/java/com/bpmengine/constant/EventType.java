package com.bpmengine.constant;

/** Outbox event types; each maps to one exchange/routing key in the relay (TRD §4.2). */
public enum EventType {
    SCORING_REQUESTED,
    SCORING_RETRY,
    SCORING_FAILED
}
