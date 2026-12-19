package io.github.letengzz.forge.platform.api;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Uniform response envelope. Records keep the contract immutable and serialization-friendly.
 */
public record ApiResponse<T>(int code, String message, @Nullable T data, Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(ErrorCode.SUCCESS.code(), ErrorCode.SUCCESS.name(), data, Instant.now());
    }

    public static ApiResponse<Void> ok() {
        return ok(null);
    }

    public static <T> ApiResponse<T> failure(ErrorCode errorCode, String message) {
        return new ApiResponse<>(errorCode.code(), message, null, Instant.now());
    }
}
