package com.kabul.labworkflow.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Translates domain exceptions into clean JSON error responses instead of
 * leaking stack traces - part of hardening the REST surface for the
 * course's security attack/rework phase (SRS 5.3).
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    // Extending ResponseEntityExceptionHandler keeps Spring's correct handling
    // of malformed JSON (400), failed @Valid validation (400), wrong HTTP
    // method (405), unsupported media type (415), unknown path (404), etc. -
    // all with generic bodies that never echo input or internals. Only truly
    // unexpected errors reach the catch-all at the bottom of this class.

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({IllegalWorkflowTransitionException.class, CustodyChainViolationException.class,
            DuplicateTestCodeException.class, TestCodeInUseException.class,
            QcNotPassedException.class, NotVerifiedException.class})
    public ResponseEntity<Object> handleBadRequest(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body(ex.getMessage()));
    }

    @ExceptionHandler(UnknownSpecimenOrOrderException.class)
    public ResponseEntity<Object> handleNotFound(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body(ex.getMessage()));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Object> handleInvalidRequest(RuntimeException ex) {
        // Covers validation-style failures raised as plain Java exceptions
        // rather than a dedicated domain type (e.g. an unknown test code, or
        // a correction attempted on a result that isn't released yet) - so
        // callers get a clean 400 instead of a raw 500 with a stack trace.
        String message = ex.getMessage() == null ? "Invalid request." : ex.getMessage();
        if (message.length() > 200) {
            message = message.substring(0, 200); // never echo unbounded text back
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(message));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex) {
        // Deliberately generic message: do not reveal which role/permission was
        // required, to avoid aiding enumeration during the attack phase.
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body("Access denied."));
    }

    /**
     * Failed {@code @Valid} request validation: tell the user WHICH field broke
     * WHICH rule (our own constraint messages), but never echo the submitted
     * value back.
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .limit(5)
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body("Validation failed - " + details));
    }

    /**
     * Last line of defense: ANY exception not handled above (a bug, a
     * database hiccup, an unexpected library failure triggered by hostile
     * input) produces a generic 500. The real cause is logged server-side
     * only - no stack trace, class name, SQL or file path ever reaches the
     * client, and the application keeps serving other requests normally.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex) {
        log.error("Unhandled exception while processing request", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(body("An unexpected error occurred."));
    }

    private Map<String, Object> body(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("message", message);
        return body;
    }
}
