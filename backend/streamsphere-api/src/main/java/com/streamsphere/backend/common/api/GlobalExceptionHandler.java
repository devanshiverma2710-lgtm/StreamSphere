package com.streamsphere.backend.common.api;

import com.streamsphere.backend.auth.application.AccountDisabledException;
import com.streamsphere.backend.auth.application.AccountLockedException;
import com.streamsphere.backend.auth.application.DuplicateEmailException;
import com.streamsphere.backend.auth.application.GoogleOAuthFlowException;
import com.streamsphere.backend.auth.application.InvalidCredentialsException;
import com.streamsphere.backend.auth.application.InvalidRefreshTokenException;
import com.streamsphere.backend.video.application.StorageException;
import com.streamsphere.backend.video.application.VideoUploadException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse(
                        HttpStatus.BAD_REQUEST.value(),
                        "VALIDATION_ERROR",
                        "Request validation failed",
                        fieldErrors
                ));
    }

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateEmail(DuplicateEmailException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiErrorResponse(
                        HttpStatus.CONFLICT.value(),
                        "EMAIL_ALREADY_EXISTS",
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidCredentials(InvalidCredentialsException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse(
                        HttpStatus.UNAUTHORIZED.value(),
                        "INVALID_CREDENTIALS",
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidRefreshToken(InvalidRefreshTokenException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse(
                        HttpStatus.UNAUTHORIZED.value(),
                        "INVALID_REFRESH_TOKEN",
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(AccountLockedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccountLocked(AccountLockedException ex) {
        return ResponseEntity.status(HttpStatus.LOCKED)
                .body(new ApiErrorResponse(
                        HttpStatus.LOCKED.value(),
                        "ACCOUNT_LOCKED",
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(AccountDisabledException.class)
    public ResponseEntity<ApiErrorResponse> handleAccountDisabled(AccountDisabledException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiErrorResponse(
                        HttpStatus.FORBIDDEN.value(),
                        "ACCOUNT_DISABLED",
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(GoogleOAuthFlowException.class)
    public ResponseEntity<ApiErrorResponse> handleGoogleOAuthFlow(GoogleOAuthFlowException ex) {
        HttpStatus status = switch (ex.getErrorCode()) {
            case "provider_already_linked", "identity_already_linked", "account_exists" -> HttpStatus.CONFLICT;
            case "account_disabled" -> HttpStatus.FORBIDDEN;
            case "oauth_not_configured" -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        status.value(),
                        ex.getErrorCode().toUpperCase(),
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(VideoUploadException.class)
    public ResponseEntity<ApiErrorResponse> handleVideoUpload(VideoUploadException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(new ApiErrorResponse(
                        ex.getStatus().value(),
                        ex.getErrorCode(),
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(StorageException.class)
    public ResponseEntity<ApiErrorResponse> handleStorage(StorageException ex) {
        HttpStatus status = switch (ex.getErrorCode()) {
            case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
            case OBJECT_NOT_FOUND, UPLOAD_NOT_FOUND -> HttpStatus.CONFLICT;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case NOT_CONFIGURED, ACCESS_DENIED, SERVICE_ERROR -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        String code = switch (ex.getErrorCode()) {
            case OBJECT_NOT_FOUND -> "UPLOAD_OBJECT_NOT_FOUND";
            case UPLOAD_NOT_FOUND -> "UPLOAD_SESSION_NOT_FOUND";
            case NOT_CONFIGURED -> "STORAGE_NOT_CONFIGURED";
            case TIMEOUT -> "STORAGE_TIMEOUT";
            case ACCESS_DENIED -> "STORAGE_ACCESS_DENIED";
            case SERVICE_ERROR -> "STORAGE_ERROR";
            case INVALID_INPUT -> "INVALID_STORAGE_INPUT";
        };
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        status.value(),
                        code,
                        ex.getMessage()
                ));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiErrorResponse(
                        HttpStatus.FORBIDDEN.value(),
                        "FORBIDDEN",
                        "You do not have permission to perform this action"
                ));
    }
}
