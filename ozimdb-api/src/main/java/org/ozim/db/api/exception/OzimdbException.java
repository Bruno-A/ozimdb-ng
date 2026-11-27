package org.ozim.db.api.exception;

/** Base unchecked exception for core OZimDB failures. */
public class OzimdbException extends RuntimeException {
    private final ErrorCode code;
    private final String operation;

    protected OzimdbException(ErrorCode code, String operation, String message, Throwable cause) {
        super(message, cause);
        if (code == null || operation == null || operation.isBlank()) {
            throw new IllegalArgumentException("Error code and operation are required");
        }
        this.code = code;
        this.operation = operation;
    }

    protected OzimdbException(ErrorCode code, String operation, String message) {
        this(code, operation, message, null);
    }

    public ErrorCode code() {
        return code;
    }

    public String operation() {
        return operation;
    }
}
