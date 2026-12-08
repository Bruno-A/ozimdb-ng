package org.ozim.db.internal.schema.codec;

/**
 * A definitive failure of the scalar schema and value codec.
 *
 * <p>The engine converts this failure into the public exception surface. The
 * codec holds no state, so a failure never poisons anything; decoding is
 * all-or-nothing and publishes no partial value.</p>
 */
public final class SchemaValueCodecException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final SchemaValueCodecFailure failure;
    private final SchemaValueCodecDetail detail;

    /**
     * Creates a failure without a byte location.
     *
     * @param failure the closed failure constant
     * @param message the human diagnostic
     * @param cause the underlying failure, or {@code null}
     * @throws IllegalArgumentException when {@code failure} is null
     */
    public SchemaValueCodecException(SchemaValueCodecFailure failure, String message, Throwable cause) {
        this(failure, message, null, cause);
    }

    /**
     * Creates a failure with a byte location.
     *
     * @param failure the closed failure constant
     * @param message the human diagnostic
     * @param detail the precise location, or {@code null}
     * @param cause the underlying failure, or {@code null}
     * @throws IllegalArgumentException when {@code failure} is null
     */
    public SchemaValueCodecException(
            SchemaValueCodecFailure failure, String message, SchemaValueCodecDetail detail, Throwable cause) {
        super(message, cause);
        if (failure == null) {
            throw new IllegalArgumentException("Codec failure cannot be null");
        }
        this.failure = failure;
        this.detail = detail;
    }

    /**
     * Returns the closed failure constant.
     *
     * @return the failure
     */
    public SchemaValueCodecFailure failure() {
        return failure;
    }

    /**
     * Returns the precise byte location.
     *
     * @return the detail, or {@code null} when the failure has no location
     */
    public SchemaValueCodecDetail detail() {
        return detail;
    }
}
