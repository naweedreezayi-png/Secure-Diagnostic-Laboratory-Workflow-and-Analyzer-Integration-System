package com.kabul.labworkflow.exception;

public class IllegalWorkflowTransitionException extends RuntimeException {
    public IllegalWorkflowTransitionException(String message) {
        super(message);
    }
}
