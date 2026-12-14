package com.bpmengine.constant;

/** Application lifecycle; the allowed transitions are the matrix in TRD §2. */
public enum ApplicationStatus {
    SUBMITTED,
    SCORING,
    MANUAL_REVIEW,
    APPROVED,
    REJECTED,
    FAILED_DLQ;

    public boolean canTransitionTo(ApplicationStatus target) {
        return switch (this) {
            case SUBMITTED -> target == SCORING;
            case SCORING -> target == APPROVED || target == REJECTED || target == MANUAL_REVIEW || target == FAILED_DLQ;
            case MANUAL_REVIEW -> target == APPROVED || target == REJECTED;
            case FAILED_DLQ -> target == SUBMITTED;
            case APPROVED, REJECTED -> false;
        };
    }
}
