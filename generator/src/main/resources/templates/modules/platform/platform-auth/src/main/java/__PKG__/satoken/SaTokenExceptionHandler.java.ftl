package [=basePackage].satoken;

import [=basePackage].platform.api.ApiResponse;
import [=basePackage].platform.api.ErrorCode;
import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps Sa-Token authorization failures to the shared {@code ApiResponse}
 * envelope while preserving HTTP semantics (401 unauthenticated, 403 denied).
 * Ordered ahead of the generic handler so these exceptions never become 500.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class SaTokenExceptionHandler {

    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotLogin(NotLoginException exception) {
        return failure(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "Unauthorized");
    }

    @ExceptionHandler({NotPermissionException.class, NotRoleException.class})
    public ResponseEntity<ApiResponse<Void>> handleDenied(Exception exception) {
        return failure(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN, "Forbidden");
    }

    private static ResponseEntity<ApiResponse<Void>> failure(
            HttpStatus status, ErrorCode errorCode, String message) {
        return ResponseEntity.status(status).body(ApiResponse.failure(errorCode, message));
    }
}
