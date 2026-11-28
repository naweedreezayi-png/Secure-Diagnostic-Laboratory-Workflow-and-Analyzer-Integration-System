package com.kabul.labworkflow.exception;

public class QcNotPassedException extends RuntimeException {
    public QcNotPassedException(String message) {
        super(message);
    }
}
