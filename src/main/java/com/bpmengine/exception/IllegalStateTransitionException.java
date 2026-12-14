package com.bpmengine.exception;

import com.bpmengine.constant.ApplicationStatus;

public class IllegalStateTransitionException extends RuntimeException {

    public IllegalStateTransitionException(ApplicationStatus from, ApplicationStatus to) {
        super("Cannot transition application from " + from + " to " + to);
    }
}
