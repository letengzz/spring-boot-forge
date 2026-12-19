package io.github.letengzz.forge.platform.api;

/**
 * Stable application error codes, independent of HTTP transport.
 */
public enum ErrorCode {
    SUCCESS(0),
    INVALID_ARGUMENT(400),
    NOT_FOUND(404),
    INTERNAL_ERROR(500);

    private final int code;

    ErrorCode(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
