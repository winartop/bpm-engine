package com.bpmengine.exception;

import com.bpmengine.entity.Application;

import java.util.UUID;

public class ApplicationNotFoundException extends RuntimeException {

    public ApplicationNotFoundException(UUID applicationId) {
        super("Application " + applicationId + " not found");
    }
}
