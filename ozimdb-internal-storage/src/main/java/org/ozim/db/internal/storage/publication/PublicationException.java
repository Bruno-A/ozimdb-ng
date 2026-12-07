package org.ozim.db.internal.storage.publication;

/**
 * A checkpoint or Manifest failure.
 *
 * <p>Not compatibility API. The engine translates the failure into the public
 * error taxonomy and keeps the detail as structured context.</p>
 */
public final class PublicationException extends RuntimeException {

    private final PublicationFailure failure;
    private final PublicationDetail detail;

    /**
     * Creates a failure without a location.
     *
     * @param failure the failure class
     * @param message the human message
     * @throws IllegalArgumentException when an argument is null
     */
    public PublicationException(PublicationFailure failure, String message) {
        this(failure, message, null, null);
    }

    /**
     * Creates a failure with a location.
     *
     * @param failure the failure class
     * @param message the human message
     * @param detail the failure location
     * @throws IllegalArgumentException when the failure or message is null
     */
    public PublicationException(PublicationFailure failure, String message, PublicationDetail detail) {
        this(failure, message, detail, null);
    }

    /**
     * Creates a failure with a location and a cause.
     *
     * @param failure the failure class
     * @param message the human message
     * @param detail the failure location
     * @param cause the original cause
     * @throws IllegalArgumentException when the failure or message is null
     */
    public PublicationException(
            PublicationFailure failure, String message, PublicationDetail detail, Throwable cause) {
        super(message, cause);
        if (failure == null || message == null) {
            throw new IllegalArgumentException("A failure class and message are required");
        }
        this.failure = failure;
        this.detail = detail;
    }

    /**
     * Returns the failure class.
     *
     * @return the failure class
     */
    public PublicationFailure failure() {
        return failure;
    }

    /**
     * Returns the failure location, or {@code null} when none was determined.
     *
     * @return the failure location
     */
    public PublicationDetail detail() {
        return detail;
    }
}
