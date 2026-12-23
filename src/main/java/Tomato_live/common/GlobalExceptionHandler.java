package Tomato_live.common;

import jakarta.validation.ConstraintViolationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;

import org.springframework.security.access.AccessDeniedException;

import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    GlobalExceptionHandler.class
            );

    // DTO validation errors

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(
            MethodArgumentNotValidException exception
    ) {
        String message = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error ->
                        error.getField() + ": "
                                + error.getDefaultMessage()
                )
                .collect(Collectors.joining(", "));

        if (message.isBlank()) {
            message = "Request validation failed";
        }

        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "INVALID_INPUT",
                message
        );
    }

    // Business logic exceptions

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleStatusException(
            ResponseStatusException exception
    ) {
        HttpStatus status =
                HttpStatus.resolve(
                        exception.getStatusCode().value()
                );

        String code = status != null
                ? status.name()
                : "REQUEST_FAILED";

        String message = exception.getReason() != null
                ? exception.getReason()
                : "Request failed";

        return ResponseEntity
                .status(exception.getStatusCode())
                .headers(exception.getHeaders())
                .body(ErrorResponse.of(code, message));
    }

    // Invalid JSON body

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleInvalidJson(
            HttpMessageNotReadableException exception
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "INVALID_JSON",
                "Invalid or malformed request body"
        );
    }

    // Missing headers and request parameters

    @ExceptionHandler({
            MissingRequestHeaderException.class,
            MissingServletRequestParameterException.class
    })
    public ResponseEntity<ErrorResponse> handleMissingInput(
            Exception exception
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "MISSING_INPUT",
                "Required header or parameter is missing"
        );
    }

    // Invalid path variable or request parameter

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "INVALID_INPUT",
                "Invalid value for " + exception.getName()
        );
    }

    // Jakarta constraint validation

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(
            ConstraintViolationException exception
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "INVALID_INPUT",
                "Request validation failed"
        );
    }

    // Spring MVC method validation

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleMethodValidation(
            HandlerMethodValidationException exception
    ) {
        String code = exception.getStatusCode().is5xxServerError()
                ? "INTERNAL_SERVER_ERROR"
                : "INVALID_INPUT";

        String message = exception.getStatusCode().is5xxServerError()
                ? "Response validation failed"
                : "Request validation failed";

        return ResponseEntity
                .status(exception.getStatusCode())
                .body(ErrorResponse.of(code, message));
    }

    // Database constraints

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDatabaseConflict(
            DataIntegrityViolationException exception
    ) {
        return buildResponse(
                HttpStatus.CONFLICT,
                "DATA_CONFLICT",
                "Operation conflicts with existing data"
        );
    }

    // Authorization errors

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException exception
    ) {
        return buildResponse(
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "Access denied"
        );
    }

    // Fallback exception handler

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(
            Exception exception
    ) {
        // Preserve HTTP errors supplied by Spring MVC.
        if (exception instanceof
                org.springframework.web.ErrorResponse frameworkError) {

            HttpStatus status =
                    HttpStatus.resolve(
                            frameworkError.getStatusCode().value()
                    );

            return ResponseEntity
                    .status(frameworkError.getStatusCode())
                    .headers(frameworkError.getHeaders())
                    .body(
                            ErrorResponse.of(
                                    status != null
                                            ? status.name()
                                            : "REQUEST_FAILED",
                                    "Request could not be processed"
                            )
                    );
        }

        // Do not expose stack traces or database details.
        log.error(
                "Unexpected application error",
                exception
        );

        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_SERVER_ERROR",
                "Something went wrong"
        );
    }

    // Common error response builder

    private ResponseEntity<ErrorResponse> buildResponse(
            HttpStatus status,
            String code,
            String message
    ) {
        return ResponseEntity
                .status(status)
                .body(ErrorResponse.of(code, message));
    }
}